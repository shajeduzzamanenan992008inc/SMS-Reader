package com.omega.nexora;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Encrypted-at-rest local offline-first payment history & sync queue backed by:
 * 1) AndroidX Room (`NexoraDatabase`, unbounded capacity, indexed queries, cleanup audit & tombstones)
 *    with per-row AES-256-GCM authenticated encryption on sensitive fields; and
 * 2) Authenticated `sms_store.enc` vault seal for strict tamper detection and atomic crash recovery.
 */
public final class Store {
    private Store() {}

    public interface Mut { void apply(Sms s); }

    public static final class Stats {
        public final int totalStored;
        public final int pendingQueue;
        public final int syncingCount;
        public final int synced;
        public final int failedOrBlocked;
        public final int failedCount;
        public final int ambiguousCount;
        public final int unassignedCount;
        public final int bkashCount;
        public final int nagadCount;
        public final int rocketCount;
        public final int manualCount;
        public final int cleanedCount;
        public final long storageBytes;
        public final boolean integrityOk;
        public final boolean roomBacked;

        public Stats(int totalStored, int pendingQueue, int synced, int failedOrBlocked,
                     boolean integrityOk, boolean roomBacked) {
            this(totalStored, pendingQueue, 0, synced, failedOrBlocked, failedOrBlocked,
                    0, 0, 0, 0, 0, 0, 0, 0L, integrityOk, roomBacked);
        }

        public Stats(
                int totalStored,
                int pendingQueue,
                int syncingCount,
                int synced,
                int failedOrBlocked,
                int failedCount,
                int ambiguousCount,
                int unassignedCount,
                int bkashCount,
                int nagadCount,
                int rocketCount,
                int manualCount,
                int cleanedCount,
                long storageBytes,
                boolean integrityOk,
                boolean roomBacked) {
            this.totalStored = totalStored;
            this.pendingQueue = pendingQueue;
            this.syncingCount = syncingCount;
            this.synced = synced;
            this.failedOrBlocked = failedOrBlocked;
            this.failedCount = failedCount;
            this.ambiguousCount = ambiguousCount;
            this.unassignedCount = unassignedCount;
            this.bkashCount = bkashCount;
            this.nagadCount = nagadCount;
            this.rocketCount = rocketCount;
            this.manualCount = manualCount;
            this.cleanedCount = cleanedCount;
            this.storageBytes = storageBytes;
            this.integrityOk = integrityOk;
            this.roomBacked = roomBacked;
        }
    }

    private static final String LEGACY_FILE = "sms_store.json";
    private static final String ENC_FILE = "sms_store.enc";
    private static final String KEY_ALIAS = "nexora_sms_store_aes_v1";
    private static final byte[] STORE_AAD = "nexora:sms_store:v2".getBytes(StandardCharsets.UTF_8);
    private static final byte[] ROOM_ROW_AAD = "nexora:room_sms_row:v1".getBytes(StandardCharsets.UTF_8);

    private static CryptoEngine cryptoEngine = new AndroidKeyStoreCipher(KEY_ALIAS);
    private static List<Sms> list = null;
    private static boolean integrityFailed = false;
    private static boolean pendingTestDbReset = false;

    static void setCryptoEngineForTesting(CryptoEngine engine) {
        cryptoEngine = engine != null ? engine : new AndroidKeyStoreCipher(KEY_ALIAS);
        list = null;
        integrityFailed = false;
        pendingTestDbReset = true;
    }

    static synchronized void resetCacheForTesting() {
        list = null;
        integrityFailed = false;
    }

    public static synchronized boolean isIntegrityFailed() {
        return integrityFailed;
    }

    private static synchronized List<Sms> load(Context c) {
        if (pendingTestDbReset) {
            pendingTestDbReset = false;
            NexoraDatabase.closeAndResetForTesting(c, true);
        }
        if (list != null) return list;

        File filesDir = c.getFilesDir();
        File enc = new File(filesDir, ENC_FILE);
        File encTmp = new File(filesDir, ENC_FILE + ".tmp");
        File legacy = new File(filesDir, LEGACY_FILE);
        File legacyTmp = new File(filesDir, LEGACY_FILE + ".tmp");

        if (enc.exists()) {
            try {
                List<Sms> decrypted = readEncrypted(enc);
                integrityFailed = false;
                if (legacy.exists()) legacy.delete();
                if (legacyTmp.exists()) legacyTmp.delete();
                syncToRoom(c, decrypted);
                list = decrypted;
                return list;
            } catch (Exception e) {
                integrityFailed = true;
                list = new ArrayList<>();
                return list;
            }
        }

        if (encTmp.exists() && !legacy.exists()) {
            try {
                List<Sms> recovered = readEncrypted(encTmp);
                if (encTmp.renameTo(enc)) {
                    integrityFailed = false;
                    syncToRoom(c, recovered);
                    list = recovered;
                    return list;
                }
            } catch (Exception e) {
                integrityFailed = true;
                list = new ArrayList<>();
                return list;
            }
        }

        if (legacy.exists()) {
            try {
                List<Sms> migrated = readAndValidateLegacy(legacy);
                writeEncryptedAndVerify(enc, migrated);
                syncToRoom(c, migrated);
                legacy.delete();
                if (legacyTmp.exists()) legacyTmp.delete();
                integrityFailed = false;
                list = migrated;
                return list;
            } catch (Exception e) {
                integrityFailed = true;
                list = new ArrayList<>();
                return list;
            }
        }

        try {
            List<Sms> roomRecords = readFromRoom(c);
            if (!roomRecords.isEmpty()) {
                writeEncryptedAndVerify(enc, roomRecords);
            }
            integrityFailed = false;
            list = roomRecords;
            return list;
        } catch (Exception e) {
            integrityFailed = true;
            list = new ArrayList<>();
            return list;
        }
    }

    private static List<Sms> readAndValidateLegacy(File legacy) throws Exception {
        byte[] raw = readAllBytes(legacy);
        JSONArray a = new JSONArray(new String(raw, StandardCharsets.UTF_8));
        List<Sms> out = new ArrayList<>(a.length());
        for (int i = 0; i < a.length(); i++) {
            out.add(Sms.fromJson(a.getJSONObject(i)));
        }
        return out;
    }

    private static List<Sms> readEncrypted(File file) throws IOException, GeneralSecurityException {
        byte[] envelope = readAllBytes(file);
        byte[] plain = cryptoEngine.decrypt(envelope, STORE_AAD);
        try {
            JSONArray a = new JSONArray(new String(plain, StandardCharsets.UTF_8));
            List<Sms> out = new ArrayList<>(a.length());
            for (int i = 0; i < a.length(); i++) {
                out.add(Sms.fromJson(a.getJSONObject(i)));
            }
            return out;
        } catch (Exception e) {
            throw new GeneralSecurityException("Corrupted encrypted store JSON", e);
        }
    }

    private static void writeEncryptedAndVerify(File dst, List<Sms> records) throws IOException, GeneralSecurityException {
        JSONArray a = new JSONArray();
        for (Sms s : records) a.put(s.toJson());
        byte[] plain = a.toString().getBytes(StandardCharsets.UTF_8);
        byte[] enc = cryptoEngine.encrypt(plain, STORE_AAD);

        File tmp = new File(dst.getParentFile(), ENC_FILE + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(enc);
            os.getFD().sync();
        }
        if (!tmp.renameTo(dst)) {
            if (dst.exists() && !dst.delete()) {
                throw new IOException("Unable to replace encrypted store");
            }
            if (!tmp.renameTo(dst)) {
                throw new IOException("Atomic encrypted store rename failed");
            }
        }

        List<Sms> readBack = readEncrypted(dst);
        if (readBack.size() != records.size()) {
            throw new GeneralSecurityException("Encrypted store read-back count mismatch");
        }
        for (int i = 0; i < records.size(); i++) {
            if (!records.get(i).id.equals(readBack.get(i).id)) {
                throw new GeneralSecurityException("Encrypted store read-back ID mismatch");
            }
        }
    }

    private static List<Sms> readFromRoom(Context c) throws GeneralSecurityException {
        SmsDao dao = NexoraDatabase.getInstance(c).smsDao();
        List<SmsEntity> entities = dao.getAllOrdered();
        List<Sms> out = new ArrayList<>(entities.size());
        for (SmsEntity e : entities) {
            byte[] cipherBytes = Base64.decode(e.encryptedEnvelope, Base64.NO_WRAP);
            byte[] plain = cryptoEngine.decrypt(cipherBytes, ROOM_ROW_AAD);
            try {
                JSONObject priv = new JSONObject(new String(plain, StandardCharsets.UTF_8));
                Sms.OwnershipState own;
                try {
                    own = Sms.OwnershipState.valueOf(e.ownershipState);
                } catch (IllegalArgumentException ex) {
                    own = Sms.OwnershipState.LEGACY_UNVERIFIED;
                }
                Sms s = new Sms(
                        e.id,
                        priv.optString("address", ""),
                        priv.optString("body", ""),
                        e.timeMs,
                        e.method,
                        e.trx,
                        e.amount,
                        priv.optString("from", ""),
                        e.slot,
                        own,
                        e.ownerProjectId,
                        e.syncState,
                        e.candidateCount
                );
                s.idempotencyKey = e.idempotencyKey;
                s.scopeCategory = e.scopeCategory;
                s.lifecycle = Sms.SyncLifecycle.fromName(e.lifecycleState, Sms.deriveLifecycle(own, e.syncState, e.scopeCategory));
                s.retryCount = e.retryCount;
                s.lastAttemptAt = e.lastAttemptAt;
                s.lastSyncError = e.lastSyncError;
                s.serverAckRef = e.serverAckRef;
                s.transactionType = e.transactionType;
                s.direction = e.direction;
                s.currency = e.currency;
                s.sourceType = e.sourceType;
                s.transactionAt = e.transactionAt;
                s.rawBodyCleaned = e.rawBodyCleaned != 0;
                s.rawCleanedAt = e.rawCleanedAt;
                s.durableConfirmed = e.durableConfirmed != 0;
                s.receiverNumber = priv.optString("receiverNumber", "");
                s.accountNumber = priv.optString("accountNumber", "");
                s.balance = priv.optDouble("balance", -1.0);
                s.originalTimezone = priv.optString("originalTimezone", "");
                out.add(s);
            } catch (Exception ex) {
                throw new GeneralSecurityException("Corrupted encrypted Room row payload", ex);
            }
        }
        return out;
    }

    private static SmsEntity toEntity(Sms s, long now) throws GeneralSecurityException {
        try {
            JSONObject priv = new JSONObject()
                    .put("address", s.address)
                    .put("body", s.body != null ? s.body : "")
                    .put("from", s.from != null ? s.from : "")
                    .put("receiverNumber", s.receiverNumber != null ? s.receiverNumber : "")
                    .put("accountNumber", s.accountNumber != null ? s.accountNumber : "")
                    .put("balance", s.balance)
                    .put("originalTimezone", s.originalTimezone != null ? s.originalTimezone : "");
            byte[] cipherBytes = cryptoEngine.encrypt(priv.toString().getBytes(StandardCharsets.UTF_8), ROOM_ROW_AAD);

            SmsEntity e = new SmsEntity();
            e.id = s.id;
            e.idempotencyKey = (s.idempotencyKey != null && !s.idempotencyKey.isEmpty())
                    ? s.idempotencyKey
                    : Sms.computeIdempotencyKey(s.ownerProjectId, s.method, s.trx, s.time, s.amount, s.address, s.body);
            e.trx = s.trx != null ? s.trx : "";
            e.method = s.method != null ? s.method : "";
            e.amount = s.amount;
            e.timeMs = s.time;
            e.slot = s.slot;
            e.ownershipState = s.ownershipState.name();
            e.ownerProjectId = s.ownerProjectId != null ? s.ownerProjectId : "";
            e.syncState = s.syncState;
            e.candidateCount = s.candidateCount;
            e.lifecycleState = s.lifecycle != null ? s.lifecycle.name() : Sms.SyncLifecycle.PENDING.name();
            e.scopeCategory = s.scopeCategory != null ? s.scopeCategory : SmsRedactor.CAT_PAYMENT_CREDIT;
            e.retryCount = s.retryCount;
            e.lastAttemptAt = s.lastAttemptAt;
            e.lastSyncError = s.lastSyncError != null ? s.lastSyncError : "";
            e.serverAckRef = s.serverAckRef != null ? s.serverAckRef : "";
            e.transactionType = s.transactionType != null ? s.transactionType : SmsParser.TX_PAYMENT_RECEIVED;
            e.direction = s.direction != null ? s.direction : "CREDIT";
            e.currency = s.currency != null ? s.currency : "BDT";
            e.sourceType = s.sourceType != null ? s.sourceType : Sms.SOURCE_SMS;
            e.transactionAt = s.transactionAt;
            e.rawBodyCleaned = s.rawBodyCleaned ? 1 : 0;
            e.rawCleanedAt = s.rawCleanedAt;
            e.durableConfirmed = s.durableConfirmed ? 1 : 0;
            e.encryptedEnvelope = Base64.encodeToString(cipherBytes, Base64.NO_WRAP);
            e.createdAt = s.time > 0 ? s.time : now;
            e.updatedAt = now;
            return e;
        } catch (GeneralSecurityException gse) {
            throw gse;
        } catch (Exception ex) {
            throw new GeneralSecurityException("Room row encryption failed", ex);
        }
    }

    private static void syncToRoom(Context c, List<Sms> records) {
        try {
            SmsDao dao = NexoraDatabase.getInstance(c).smsDao();
            List<SmsEntity> existing = dao.getAllOrdered();
            Map<String, SmsEntity> byId = new HashMap<>(existing.size());
            for (SmsEntity ex : existing) byId.put(ex.id, ex);

            long now = System.currentTimeMillis();
            List<SmsEntity> toUpsert = new ArrayList<>();
            Map<String, Boolean> keepIds = new HashMap<>(records.size());
            for (Sms s : records) {
                keepIds.put(s.id, Boolean.TRUE);
                SmsEntity ex = byId.get(s.id);
                if (ex == null
                        || ex.syncState != s.syncState
                        || !ex.lifecycleState.equals(s.lifecycle != null ? s.lifecycle.name() : "")
                        || ex.retryCount != s.retryCount
                        || !ex.ownerProjectId.equals(s.ownerProjectId)
                        || (ex.rawBodyCleaned != 0) != s.rawBodyCleaned
                        || (ex.durableConfirmed != 0) != s.durableConfirmed
                        || Math.abs(ex.amount - s.amount) > 0.0001
                        || !ex.transactionType.equals(s.transactionType != null ? s.transactionType : "")) {
                    toUpsert.add(toEntity(s, now));
                }
            }
            if (!toUpsert.isEmpty()) {
                dao.upsertAll(toUpsert);
            }
            for (SmsEntity ex : existing) {
                if (!keepIds.containsKey(ex.id)) {
                    dao.deleteById(ex.id);
                }
            }
        } catch (Exception ignored) { }
    }

    private static void save(Context c) {
        if (integrityFailed) return;
        File dst = new File(c.getFilesDir(), ENC_FILE);
        try {
            writeEncryptedAndVerify(dst, list);
            syncToRoom(c, list);
        } catch (Exception e) {
            integrityFailed = true;
        }
    }

    private static byte[] readAllBytes(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    public static synchronized List<Sms> all(Context c) { return new ArrayList<>(load(c)); }

    /** Real telemetry counters directly backed by encrypted offline database / store. */
    public static synchronized Stats stats(Context c) {
        List<Sms> records = load(c);
        if (integrityFailed) {
            return new Stats(0, 0, 0, 0, false, true);
        }
        int total = records.size();
        int pending = 0;
        int syncing = 0;
        int synced = 0;
        int failedOrBlocked = 0;
        int failedCount = 0;
        int ambiguousCount = 0;
        int unassignedCount = 0;
        int bkash = 0;
        int nagad = 0;
        int rocket = 0;
        int manual = 0;
        int cleaned = 0;

        for (Sms s : records) {
            if ("bkash".equals(s.method)) bkash++;
            else if ("nagad".equals(s.method)) nagad++;
            else if ("rocket".equals(s.method)) rocket++;
            if (s.isManual()) manual++;
            if (s.rawBodyCleaned) cleaned++;

            if (s.ownershipState == Sms.OwnershipState.AMBIGUOUS
                    || s.ownershipState == Sms.OwnershipState.LEGACY_UNVERIFIED
                    || s.lifecycle == Sms.SyncLifecycle.AMBIGUOUS) {
                ambiguousCount++;
                failedOrBlocked++;
            } else if (s.ownershipState == Sms.OwnershipState.UNASSIGNED
                    || s.lifecycle == Sms.SyncLifecycle.UNASSIGNED) {
                unassignedCount++;
            } else if (s.lifecycle == Sms.SyncLifecycle.DELETED_PROJECT
                    || s.lifecycle == Sms.SyncLifecycle.BLOCKED
                    || s.lifecycle == Sms.SyncLifecycle.FAILED
                    || s.syncState == Sms.SYNC_AUTH_BLOCKED) {
                failedCount++;
                failedOrBlocked++;
            } else if (s.isUploaded() || s.lifecycle == Sms.SyncLifecycle.SYNCED) {
                synced++;
            } else if (s.lifecycle == Sms.SyncLifecycle.SYNCING) {
                syncing++;
                pending++;
            } else if (s.canEnterUploadQueue()
                    || s.lifecycle == Sms.SyncLifecycle.PENDING
                    || s.lifecycle == Sms.SyncLifecycle.RECEIVED
                    || s.lifecycle == Sms.SyncLifecycle.RETRY_REQUIRED) {
                pending++;
            }
        }

        long bytes = 0L;
        try {
            File enc = new File(c.getFilesDir(), ENC_FILE);
            if (enc.exists()) bytes += enc.length();
            File db = c.getApplicationContext().getDatabasePath("nexora_offline.db");
            if (db != null && db.exists()) bytes += db.length();
        } catch (Exception ignored) { }

        return new Stats(
                total, pending, syncing, synced, failedOrBlocked, failedCount,
                ambiguousCount, unassignedCount, bkash, nagad, rocket, manual,
                cleaned, bytes, true, true
        );
    }

    public static synchronized boolean add(Context c, Sms s) {
        List<Sms> l = load(c);
        if (integrityFailed || s == null) return false;
        String key = (s.idempotencyKey != null && !s.idempotencyKey.isEmpty())
                ? s.idempotencyKey
                : Sms.computeIdempotencyKey(s.ownerProjectId, s.method, s.trx, s.time, s.amount, s.address, s.body);
        s.idempotencyKey = key;

        if (!s.trx.isEmpty()) {
            for (Sms x : l) if (x.trx.equalsIgnoreCase(s.trx)) return false;
        } else {
            for (Sms x : l) {
                if (x.idempotencyKey.equals(key)) return false;
                if (x.trx.isEmpty() && x.address.equals(s.address) && x.body.equals(s.body)
                        && Math.abs(x.time - s.time) < 120000L) return false;
            }
        }
        l.add(0, s);
        save(c);
        return !integrityFailed;
    }

    public static synchronized void update(Context c, String id, Mut m) {
        List<Sms> l = load(c);
        if (integrityFailed) return;
        for (Sms s : l) {
            if (s.id.equals(id)) { m.apply(s); save(c); return; }
        }
    }

    /** Project-scoped update: fails closed with SecurityException if caller project does not own the SMS. */
    public static synchronized void updateForOwner(Context c, String id, String projectId, Mut m) {
        List<Sms> l = load(c);
        if (integrityFailed) return;
        for (Sms s : l) {
            if (s.id.equals(id)) {
                if (!s.isAssignedTo(projectId)) {
                    throw new SecurityException("Cross-project SMS mutation denied");
                }
                m.apply(s);
                save(c);
                return;
            }
        }
    }

    public static synchronized void updateBatchForOwner(
            Context c, List<String> ids, String projectId, Mut m) {
        if (ids == null || ids.isEmpty() || m == null) return;
        List<Sms> l = load(c);
        if (integrityFailed) return;
        Set<String> idSet = new HashSet<>(ids);
        boolean modified = false;
        for (Sms s : l) {
            if (idSet.contains(s.id)) {
                if (!s.isAssignedTo(projectId)) {
                    throw new SecurityException("Cross-project SMS batch mutation denied");
                }
                m.apply(s);
                modified = true;
            }
        }
        if (modified) {
            save(c);
        }
    }

    /**
     * Applies 8-point verified cleanup across specified synced IDs for one project.
     * Clears ONLY local raw SMS payload (`body`), keeping structured history & Room audit log.
     */
    public static synchronized int applyVerifiedLocalCleanup(
            Context c, String projectId, List<String> smsIds, String triggerMode) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return 0;
        List<Sms> l = load(c);
        if (integrityFailed) return 0;
        Set<String> filter = (smsIds != null && !smsIds.isEmpty()) ? new HashSet<>(smsIds) : null;
        int cleaned = 0;
        for (Sms s : l) {
            if (filter != null && !filter.contains(s.id)) continue;
            if (LocalCleanupManager.cleanVerifiedRecord(c, s, projectId, triggerMode)) {
                cleaned++;
            }
        }
        if (cleaned > 0) {
            save(c);
        }
        return cleaned;
    }

    /** Safe manual cleanup: scrubs ONLY raw SMS bodies already verified & synced across all projects. */
    public static synchronized int runManualSafeCleanup(Context c) {
        if (c == null) return 0;
        List<Sms> l = load(c);
        if (integrityFailed) return 0;
        int cleaned = 0;
        for (Sms s : l) {
            if (s.ownershipState == Sms.OwnershipState.ASSIGNED
                    && s.ownerProjectId != null && !s.ownerProjectId.isEmpty()
                    && LocalCleanupManager.cleanVerifiedRecord(
                            c, s, s.ownerProjectId, LocalCleanupManager.TRIGGER_MANUAL_SAFE_CLEANUP)) {
                cleaned++;
            }
        }
        if (cleaned > 0) {
            save(c);
        }
        return cleaned;
    }

    public static synchronized int retryFailedRecords(Context c, String optionalProjectId) {
        List<Sms> l = load(c);
        if (integrityFailed) return 0;
        int count = 0;
        for (Sms s : l) {
            if (optionalProjectId != null && !optionalProjectId.isEmpty() && !s.isAssignedTo(optionalProjectId)) {
                continue;
            }
            if (s.ownershipState == Sms.OwnershipState.ASSIGNED
                    && !Projects.isDeleted(c, s.ownerProjectId)
                    && (s.lifecycle == Sms.SyncLifecycle.FAILED
                        || s.lifecycle == Sms.SyncLifecycle.RETRY_REQUIRED
                        || s.lifecycle == Sms.SyncLifecycle.BLOCKED)) {
                s.requeueForRetry();
                count++;
            }
        }
        if (count > 0) {
            save(c);
        }
        return count;
    }

    public static synchronized int quarantineDeletedProject(Context c, String projectId) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return 0;
        String pid = projectId.trim();
        long now = System.currentTimeMillis();
        try {
            ProjectTombstoneEntity tomb = new ProjectTombstoneEntity();
            tomb.projectId = pid;
            tomb.deletedAt = now;
            tomb.reason = BackendAuthorization.CODE_PROJECT_DELETED;
            NexoraDatabase.getInstance(c).smsDao().upsertTombstone(tomb);
        } catch (Exception ignored) { }

        List<Sms> l = load(c);
        if (integrityFailed) return 0;
        int changed = 0;
        for (Sms s : l) {
            boolean nonTerminal = s.syncState == Sms.SYNC_PENDING
                    || s.lifecycle == Sms.SyncLifecycle.RECEIVED
                    || s.lifecycle == Sms.SyncLifecycle.PENDING
                    || s.lifecycle == Sms.SyncLifecycle.SYNCING
                    || s.lifecycle == Sms.SyncLifecycle.RETRY_REQUIRED;
            if (s.isAssignedTo(pid) && nonTerminal) {
                s.markProjectDeletedForOwner(pid);
                changed++;
            }
        }
        if (changed > 0) {
            save(c);
        }
        return changed;
    }

    public static boolean hasRoomTombstone(Context c, String projectId) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return false;
        try {
            return NexoraDatabase.getInstance(c).smsDao().findTombstone(projectId.trim()) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Project-scoped delete: fails closed with SecurityException if caller project does not own the SMS. */
    public static synchronized boolean deleteForOwner(Context c, String id, String projectId) {
        List<Sms> l = load(c);
        if (integrityFailed) return false;
        for (int i = 0; i < l.size(); i++) {
            Sms s = l.get(i);
            if (s.id.equals(id)) {
                if (!s.isAssignedTo(projectId)) {
                    throw new SecurityException("Cross-project SMS deletion denied");
                }
                l.remove(i);
                save(c);
                return true;
            }
        }
        return false;
    }

    /** Deletes a single local record regardless of ownership (used by Dashboard local delete). */
    public static synchronized boolean deleteLocalRecord(Context c, String id) {
        List<Sms> l = load(c);
        if (integrityFailed || id == null || id.isEmpty()) return false;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(id)) {
                l.remove(i);
                save(c);
                return true;
            }
        }
        return false;
    }

    public static synchronized int deleteLocalBatch(Context c, Set<String> ids) {
        if (ids == null || ids.isEmpty()) return 0;
        List<Sms> l = load(c);
        if (integrityFailed) return 0;
        int removed = 0;
        for (int i = l.size() - 1; i >= 0; i--) {
            if (ids.contains(l.get(i).id)) {
                l.remove(i);
                removed++;
            }
        }
        if (removed > 0) {
            save(c);
        }
        return removed;
    }

    public static synchronized void clear(Context c) {
        load(c);
        if (integrityFailed) return;
        list.clear();
        try {
            NexoraDatabase.getInstance(c).smsDao().deleteAllSms();
        } catch (Exception ignored) { }
        save(c);
    }
}
