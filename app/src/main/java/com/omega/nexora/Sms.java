package com.omega.nexora;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Iterator;
import java.util.Locale;

/**
 * Local payment transaction record (SMS or MANUAL) with strict single-project ownership,
 * deterministic idempotency key, offline-first sync lifecycle state, and verified raw-body cleanup tracking.
 */
public class Sms {

    public enum OwnershipState {
        ASSIGNED,
        UNASSIGNED,
        AMBIGUOUS,
        LEGACY_UNVERIFIED
    }

    public enum SyncLifecycle {
        RECEIVED,
        PENDING,
        SYNCING,
        SYNCED,
        RETRY_REQUIRED,
        FAILED,
        BLOCKED,
        UNASSIGNED,
        AMBIGUOUS,
        DELETED_PROJECT;

        public static SyncLifecycle fromName(String raw, SyncLifecycle fallback) {
            if (raw != null && !raw.trim().isEmpty()) {
                try {
                    return SyncLifecycle.valueOf(raw.trim().toUpperCase(Locale.US));
                } catch (IllegalArgumentException ignored) { }
            }
            return fallback;
        }
    }

    public static final int SYNC_PENDING = 0;
    public static final int SYNC_UPLOADED = 1;
    public static final int SYNC_USED = 2;
    public static final int SYNC_AUTH_BLOCKED = 3;

    public static final String SOURCE_SMS = "SMS";
    public static final String SOURCE_MANUAL = "MANUAL";

    public final String id;
    public final String address;
    public String body;             // Raw SMS payload; scrubbed strictly by verified 8-point cleanup
    public final long time;         // Capture timestamp (received_at)
    public final String method;     // bkash | nagad | rocket
    public final String trx;        // Transaction ID
    public double amount;
    public String from;             // Sender number (optional)
    public int slot;                // 0 unknown, 1 = SIM 1, 2 = SIM 2

    public OwnershipState ownershipState;
    public String ownerProjectId;   // non-empty ONLY when ownershipState == ASSIGNED
    public int syncState;           // SYNC_PENDING, SYNC_UPLOADED, SYNC_USED, SYNC_AUTH_BLOCKED
    public int candidateCount;      // matching project count for AMBIGUOUS diagnostics

    // Offline-first durable queue & idempotency metadata
    public String idempotencyKey;
    public SyncLifecycle lifecycle;
    public String scopeCategory;
    public int retryCount;
    public long lastAttemptAt;
    public String lastSyncError;
    public String serverAckRef;

    // Structured Payment Schema + Verified Cleanup State
    public String transactionType = SmsParser.TX_PAYMENT_RECEIVED;
    public String direction = "CREDIT";
    public String currency = "BDT";
    public String receiverNumber = "";
    public String accountNumber = "";
    public double balance = -1.0;
    public long transactionAt = 0L; // Parsed SMS timestamp if present (0 if unavailable; never confused with time)
    public String originalTimezone = "";
    public String sourceType = SOURCE_SMS; // SMS | MANUAL
    public boolean rawBodyCleaned = false;
    public long rawCleanedAt = 0L;
    public boolean durableConfirmed = false;

    public Sms(String id, String address, String body, long time, String method,
               String trx, double amount, String from, int slot) {
        this(id, address, body, time, method, trx, amount, from, slot,
                OwnershipState.UNASSIGNED, "", SYNC_PENDING, 0);
    }

    public Sms(String id, String address, String body, long time, String method,
               String trx, double amount, String from, int slot,
               OwnershipState ownershipState, String ownerProjectId, int syncState, int candidateCount) {
        this.id = id != null ? id : "";
        this.address = address != null ? address : "";
        this.body = body != null ? body : "";
        this.time = time;
        this.method = method != null ? method : "";
        this.trx = trx != null ? trx : "";
        this.amount = amount;
        this.from = from != null ? from : "";
        this.slot = slot;
        this.ownershipState = ownershipState != null ? ownershipState : OwnershipState.UNASSIGNED;
        if (this.ownershipState == OwnershipState.ASSIGNED
                && ownerProjectId != null && !ownerProjectId.trim().isEmpty()) {
            this.ownerProjectId = ownerProjectId.trim();
        } else {
            if (this.ownershipState == OwnershipState.ASSIGNED) {
                this.ownershipState = OwnershipState.LEGACY_UNVERIFIED;
            }
            this.ownerProjectId = "";
        }
        this.syncState = syncState;
        this.candidateCount = Math.max(0, candidateCount);
        this.scopeCategory = isPayment() ? SmsRedactor.CAT_PAYMENT_CREDIT : SmsRedactor.CAT_GENERAL_ELIGIBLE;
        this.idempotencyKey = computeIdempotencyKey(this.ownerProjectId, this.method, this.trx, this.time, this.amount, this.address, this.body);
        this.lifecycle = deriveLifecycle(this.ownershipState, this.syncState, this.scopeCategory);
        this.retryCount = 0;
        this.lastAttemptAt = 0L;
        this.lastSyncError = "";
        this.serverAckRef = "";
        this.durableConfirmed = (this.syncState == SYNC_UPLOADED || this.syncState == SYNC_USED);
    }

    public static SyncLifecycle deriveLifecycle(OwnershipState state, int syncState, String scopeCategory) {
        if (SmsRedactor.isSensitiveCategory(scopeCategory)) return SyncLifecycle.BLOCKED;
        if (state == OwnershipState.UNASSIGNED) return SyncLifecycle.UNASSIGNED;
        if (state == OwnershipState.AMBIGUOUS || state == OwnershipState.LEGACY_UNVERIFIED) {
            return SyncLifecycle.AMBIGUOUS;
        }
        if (syncState == SYNC_UPLOADED || syncState == SYNC_USED) return SyncLifecycle.SYNCED;
        if (syncState == SYNC_AUTH_BLOCKED) return SyncLifecycle.BLOCKED;
        return SyncLifecycle.PENDING;
    }

    public static String computeIdempotencyKey(
            String ownerProjectId, String method, String trx, long time, double amount, String address, String body) {
        String material;
        if (trx != null && !trx.trim().isEmpty()) {
            material = String.format(Locale.US, "%s|%s|%s|%.2f|%d",
                    ownerProjectId != null ? ownerProjectId : "",
                    method != null ? method.toLowerCase(Locale.US) : "",
                    trx.trim(),
                    amount,
                    time);
        } else {
            material = String.format(Locale.US, "%s|%s|%d|%s",
                    ownerProjectId != null ? ownerProjectId : "",
                    address != null ? address : "",
                    time,
                    sha256Short(body != null ? body : ""));
        }
        return sha256Hex(material);
    }

    private static String sha256Short(String val) {
        String hex = sha256Hex(val);
        return hex.length() > 16 ? hex.substring(0, 16) : hex;
    }

    private static String sha256Hex(String val) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest((val != null ? val : "").getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(val != null ? val.hashCode() : 0);
        }
    }

    public boolean isPayment() { return !trx.isEmpty(); }

    public boolean isManual() { return SOURCE_MANUAL.equalsIgnoreCase(sourceType); }

    public boolean isAssignedTo(String projectId) {
        return ownershipState == OwnershipState.ASSIGNED
                && projectId != null
                && !projectId.isEmpty()
                && projectId.equals(ownerProjectId);
    }

    public boolean canEnterUploadQueue() {
        return isPayment()
                && ownershipState == OwnershipState.ASSIGNED
                && !ownerProjectId.isEmpty()
                && !SmsRedactor.isSensitiveCategory(scopeCategory)
                && lifecycle != SyncLifecycle.DELETED_PROJECT
                && lifecycle != SyncLifecycle.BLOCKED
                && lifecycle != SyncLifecycle.FAILED
                && (syncState == SYNC_PENDING || lifecycle == SyncLifecycle.RETRY_REQUIRED);
    }

    public boolean isUsed() {
        return ownershipState == OwnershipState.ASSIGNED && syncState == SYNC_USED;
    }

    public boolean isUploaded() {
        return ownershipState == OwnershipState.ASSIGNED
                && (syncState == SYNC_UPLOADED || syncState == SYNC_USED || lifecycle == SyncLifecycle.SYNCED);
    }

    public void markUploadedForOwner(String projectId) {
        markUploadedForOwner(projectId, "");
    }

    public void markUploadedForOwner(String projectId, String ackRef) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project upload state mutation denied");
        }
        this.syncState = SYNC_UPLOADED;
        this.lifecycle = SyncLifecycle.SYNCED;
        this.lastAttemptAt = System.currentTimeMillis();
        this.lastSyncError = "";
        this.durableConfirmed = true;
        if (ackRef != null && !ackRef.isEmpty()) {
            this.serverAckRef = ackRef;
        }
    }

    public void markUsedForOwner(String projectId) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project acknowledgement denied");
        }
        this.syncState = SYNC_USED;
        this.lifecycle = SyncLifecycle.SYNCED;
        this.durableConfirmed = true;
    }

    public void markSyncingForOwner(String projectId) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project syncing state mutation denied");
        }
        if (this.syncState == SYNC_PENDING && this.lifecycle != SyncLifecycle.DELETED_PROJECT) {
            this.lifecycle = SyncLifecycle.SYNCING;
            this.lastAttemptAt = System.currentTimeMillis();
        }
    }

    public void markRetryRequiredForOwner(String projectId, String err) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project retry mutation denied");
        }
        this.retryCount++;
        this.lastAttemptAt = System.currentTimeMillis();
        this.lastSyncError = err != null ? err : "";
        if (this.syncState == SYNC_PENDING && this.lifecycle != SyncLifecycle.DELETED_PROJECT) {
            this.lifecycle = SyncLifecycle.RETRY_REQUIRED;
        }
    }

    public void markFailedForOwner(String projectId, String err) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project failure mutation denied");
        }
        this.retryCount++;
        this.lastAttemptAt = System.currentTimeMillis();
        this.lastSyncError = err != null ? err : "FAILED";
        if (this.syncState == SYNC_PENDING && this.lifecycle != SyncLifecycle.DELETED_PROJECT) {
            this.lifecycle = SyncLifecycle.FAILED;
        }
    }

    public void markAuthBlockedForOwner(String projectId) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project status mutation denied");
        }
        if (this.syncState == SYNC_PENDING) {
            this.syncState = SYNC_AUTH_BLOCKED;
            this.lifecycle = SyncLifecycle.BLOCKED;
        }
    }

    public void markProjectDeletedForOwner(String projectId) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project deletion mutation denied");
        }
        this.syncState = SYNC_AUTH_BLOCKED;
        this.lifecycle = SyncLifecycle.DELETED_PROJECT;
        this.lastSyncError = BackendAuthorization.CODE_PROJECT_DELETED;
    }

    public void requeueForRetry() {
        if (ownershipState == OwnershipState.ASSIGNED && lifecycle != SyncLifecycle.DELETED_PROJECT && !isUploaded()) {
            this.syncState = SYNC_PENDING;
            this.lifecycle = SyncLifecycle.PENDING;
            this.lastSyncError = "";
        }
    }

    /** Scrubs local raw SMS payload ONLY after verified 8-point cleanup confirmation. */
    void clearRawBodyAfterVerifiedAck(String projectId, long cleanedAtMs) {
        if (!isAssignedTo(projectId)) {
            throw new SecurityException("Cross-project cleanup denied");
        }
        this.body = "";
        this.rawBodyCleaned = true;
        this.rawCleanedAt = cleanedAtMs;
    }

    public JSONObject toJson() {
        try {
            return new JSONObject()
                    .put("id", id)
                    .put("address", address)
                    .put("body", body != null ? body : "")
                    .put("time", time)
                    .put("method", method)
                    .put("trx", trx)
                    .put("amount", amount)
                    .put("from", from != null ? from : "")
                    .put("slot", slot)
                    .put("ownershipState", ownershipState.name())
                    .put("ownerProjectId", ownerProjectId)
                    .put("syncState", syncState)
                    .put("candidateCount", candidateCount)
                    .put("idempotencyKey", idempotencyKey != null ? idempotencyKey : "")
                    .put("lifecycle", lifecycle != null ? lifecycle.name() : SyncLifecycle.PENDING.name())
                    .put("scopeCategory", scopeCategory != null ? scopeCategory : SmsRedactor.CAT_PAYMENT_CREDIT)
                    .put("retryCount", retryCount)
                    .put("lastAttemptAt", lastAttemptAt)
                    .put("lastSyncError", lastSyncError != null ? lastSyncError : "")
                    .put("serverAckRef", serverAckRef != null ? serverAckRef : "")
                    .put("transactionType", transactionType != null ? transactionType : SmsParser.TX_PAYMENT_RECEIVED)
                    .put("direction", direction != null ? direction : "CREDIT")
                    .put("currency", currency != null ? currency : "BDT")
                    .put("receiverNumber", receiverNumber != null ? receiverNumber : "")
                    .put("accountNumber", accountNumber != null ? accountNumber : "")
                    .put("balance", balance)
                    .put("transactionAt", transactionAt)
                    .put("originalTimezone", originalTimezone != null ? originalTimezone : "")
                    .put("sourceType", sourceType != null ? sourceType : SOURCE_SMS)
                    .put("rawBodyCleaned", rawBodyCleaned)
                    .put("rawCleanedAt", rawCleanedAt)
                    .put("durableConfirmed", durableConfirmed);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    public static Sms fromJson(JSONObject o) throws JSONException {
        String id = o.getString("id");
        String address = o.optString("address");
        String body = o.optString("body");
        long time = o.optLong("time");
        String method = o.optString("method");
        String trx = o.optString("trx");
        double amount = o.optDouble("amount", 0.0);
        String from = o.optString("from");
        int slot = o.optInt("slot");

        if (o.has("ownershipState")) {
            OwnershipState state;
            try {
                state = OwnershipState.valueOf(o.optString("ownershipState", "LEGACY_UNVERIFIED"));
            } catch (IllegalArgumentException e) {
                state = OwnershipState.LEGACY_UNVERIFIED;
            }
            String owner = o.optString("ownerProjectId", "");
            int syncState = o.optInt("syncState", SYNC_PENDING);
            int cand = o.optInt("candidateCount", 0);
            if (state == OwnershipState.ASSIGNED && owner.trim().isEmpty()) {
                state = OwnershipState.LEGACY_UNVERIFIED;
                owner = "";
                syncState = SYNC_PENDING;
            } else if (state != OwnershipState.ASSIGNED) {
                owner = "";
                if (syncState == SYNC_UPLOADED || syncState == SYNC_USED) {
                    syncState = SYNC_PENDING;
                }
            }
            Sms res = new Sms(id, address, body, time, method, trx, amount, from, slot, state, owner, syncState, cand);
            String savedIdemp = o.optString("idempotencyKey", "");
            if (!savedIdemp.isEmpty()) res.idempotencyKey = savedIdemp;
            String cat = o.optString("scopeCategory", "");
            if (!cat.isEmpty()) res.scopeCategory = cat;
            res.lifecycle = SyncLifecycle.fromName(
                    o.optString("lifecycle", ""),
                    deriveLifecycle(res.ownershipState, res.syncState, res.scopeCategory)
            );
            res.retryCount = Math.max(0, o.optInt("retryCount", 0));
            res.lastAttemptAt = Math.max(0L, o.optLong("lastAttemptAt", 0L));
            res.lastSyncError = o.optString("lastSyncError", "");
            res.serverAckRef = o.optString("serverAckRef", "");
            res.transactionType = o.optString("transactionType", SmsParser.TX_PAYMENT_RECEIVED);
            res.direction = o.optString("direction", "CREDIT");
            res.currency = o.optString("currency", "BDT");
            res.receiverNumber = o.optString("receiverNumber", "");
            res.accountNumber = o.optString("accountNumber", "");
            res.balance = o.optDouble("balance", -1.0);
            res.transactionAt = Math.max(0L, o.optLong("transactionAt", 0L));
            res.originalTimezone = o.optString("originalTimezone", "");
            res.sourceType = o.optString("sourceType", SOURCE_SMS);
            res.rawBodyCleaned = o.optBoolean("rawBodyCleaned", false);
            res.rawCleanedAt = Math.max(0L, o.optLong("rawCleanedAt", 0L));
            res.durableConfirmed = o.optBoolean("durableConfirmed",
                    res.syncState == SYNC_UPLOADED || res.syncState == SYNC_USED);
            return res;
        }

        // Legacy migration from multi-target JSON ("targets": { pid -> st })
        JSONObject t = o.optJSONObject("targets");
        if (trx == null || trx.isEmpty() || t == null || t.length() == 0) {
            return new Sms(id, address, body, time, method, trx, amount, from, slot,
                    OwnershipState.UNASSIGNED, "", SYNC_PENDING, 0);
        }
        if (t.length() > 1) {
            return new Sms(id, address, body, time, method, trx, amount, from, slot,
                    OwnershipState.LEGACY_UNVERIFIED, "", SYNC_PENDING, t.length());
        }

        Iterator<String> it = t.keys();
        String solePid = it.hasNext() ? it.next() : "";
        int legacyState = t.optInt(solePid, 0);
        if (solePid.trim().isEmpty() || legacyState == 3 || legacyState == 0) {
            return new Sms(id, address, body, time, method, trx, amount, from, slot,
                    OwnershipState.LEGACY_UNVERIFIED, "", SYNC_PENDING, 1);
        }
        int mappedSync = (legacyState == 2) ? SYNC_USED : SYNC_UPLOADED;
        return new Sms(id, address, body, time, method, trx, amount, from, slot,
                OwnershipState.ASSIGNED, solePid, mappedSync, 1);
    }
}
