package com.omega.nexora;

import android.content.Context;
import android.content.SharedPreferences;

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
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Persists non-sensitive project metadata in SharedPreferences and encrypts sensitive
 * credentials (dbUrl, effectiveHttpsUrl, key, authToken, backendProjectId, keyFingerprint,
 * activationNonce) separately in Android Keystore AES-256-GCM storage.
 *
 * Also tracks deleted project tombstones and locally consumed one-time reader key fingerprints
 * so project deletion never re-enables a consumed key and queued items stay permanently quarantined.
 */
public final class Projects {
    private Projects() {}

    public interface Mut { void apply(Project p); }

    public interface DeletionObserver {
        void onProjectDeleted(Context c, String projectId);
    }

    private static final String LEGACY_PREF_KEY = "projects";
    private static final String META_PREF_KEY = "projects_meta_v2";
    private static final String TOMBSTONE_PREF_KEY = "deleted_project_tombstones_v1";
    private static final String CONSUMED_KEYS_PREF_KEY = "consumed_reader_key_hashes_v1";
    private static final String PENDING_NONCES_PREF_KEY = "pending_activation_nonces_v1";
    private static final String CREDS_FILE = "project_creds.enc";
    private static final String KEY_ALIAS = "nexora_project_creds_aes_v1";
    private static final byte[] CREDS_AAD = "nexora:project_creds:v1".getBytes(StandardCharsets.UTF_8);

    private static CryptoEngine cryptoEngine = new AndroidKeyStoreCipher(KEY_ALIAS);
    private static List<Project> cache = null;
    private static volatile DeletionObserver deletionObserver = null;

    static void setDeletionObserver(DeletionObserver observer) {
        deletionObserver = observer;
    }

    private static final class CredentialBundle {
        final String dbUrl;
        final String key;
        final String effectiveHttpsUrl;
        final String backendProjectId;
        final String authToken;
        final String deviceCredential;
        final String keyPlatformUrl;
        final String keyFingerprint;
        final String activationNonce;
        final String connectionType;

        CredentialBundle(
                String dbUrl,
                String key,
                String effectiveHttpsUrl,
                String backendProjectId,
                String authToken,
                String deviceCredential,
                String keyPlatformUrl,
                String keyFingerprint,
                String activationNonce,
                String connectionType) {
            this.dbUrl = dbUrl != null ? dbUrl : "";
            this.key = key != null ? key : "";
            this.effectiveHttpsUrl = effectiveHttpsUrl != null ? effectiveHttpsUrl : "";
            this.backendProjectId = backendProjectId != null ? backendProjectId : "";
            this.authToken = authToken != null ? authToken : "";
            this.deviceCredential = deviceCredential != null ? deviceCredential : "";
            this.keyPlatformUrl = keyPlatformUrl != null ? keyPlatformUrl : "";
            this.keyFingerprint = keyFingerprint != null ? keyFingerprint : "";
            this.activationNonce = activationNonce != null ? activationNonce : "";
            this.connectionType = connectionType != null ? connectionType : "";
        }

        boolean hasRequiredEndpointAndCredential() {
            boolean hasEndpoint = !dbUrl.trim().isEmpty()
                    || !effectiveHttpsUrl.trim().isEmpty()
                    || !keyPlatformUrl.trim().isEmpty();
            boolean hasCred = !key.trim().isEmpty()
                    || !deviceCredential.trim().isEmpty()
                    || (!authToken.trim().isEmpty() && !keyFingerprint.trim().isEmpty());
            return hasEndpoint && hasCred;
        }
    }

    static void setCryptoEngineForTesting(CryptoEngine engine) {
        cryptoEngine = engine != null ? engine : new AndroidKeyStoreCipher(KEY_ALIAS);
        cache = null;
    }

    static synchronized void resetCacheForTesting() {
        cache = null;
    }

    private static synchronized List<Project> load(Context c) {
        if (cache != null) return cache;
        SharedPreferences sp = Prefs.sp(c);
        File credsFile = new File(c.getFilesDir(), CREDS_FILE);

        // One-time migration from legacy plaintext "projects" SharedPreferences JSON
        if (sp.contains(LEGACY_PREF_KEY)) {
            List<Project> migrated = migrateLegacy(c, sp, credsFile);
            if (migrated != null) {
                cache = migrated;
                return cache;
            }
        }

        List<Project> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString(META_PREF_KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                out.add(Project.fromMetadataJson(a.getJSONObject(i)));
            }
        } catch (Exception ignored) { }

        if (!out.isEmpty()) {
            applyEncryptedCredentials(credsFile, out);
        }
        cache = out;
        return out;
    }

    private static List<Project> migrateLegacy(Context c, SharedPreferences sp, File credsFile) {
        String rawLegacy = sp.getString(LEGACY_PREF_KEY, "");
        if (rawLegacy == null || rawLegacy.trim().isEmpty()) {
            sp.edit().remove(LEGACY_PREF_KEY).apply();
            return null;
        }
        List<Project> parsed = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(rawLegacy);
            for (int i = 0; i < a.length(); i++) {
                parsed.add(Project.fromLegacyJson(a.getJSONObject(i)));
            }
        } catch (Exception e) {
            return null;
        }

        if (parsed.isEmpty()) {
            sp.edit().remove(LEGACY_PREF_KEY).apply();
            return parsed;
        }

        try {
            writeAndVerifyCredentials(credsFile, parsed);
            saveMetadataOnly(sp, parsed);
            sp.edit().remove(LEGACY_PREF_KEY).commit();
            return parsed;
        } catch (Exception e) {
            markAllReauth(parsed);
            return parsed;
        }
    }

    private static void applyEncryptedCredentials(File credsFile, List<Project> projects) {
        if (!credsFile.exists()) {
            File tmp = new File(credsFile.getParentFile(), CREDS_FILE + ".tmp");
            if (tmp.exists()) {
                try {
                    Map<String, CredentialBundle> recovered = readCredentials(tmp);
                    if (!recovered.isEmpty() && tmp.renameTo(credsFile)) {
                        bindCredentials(projects, recovered);
                        return;
                    }
                } catch (Exception ignored) { }
            }
            markAllReauth(projects);
            return;
        }

        try {
            Map<String, CredentialBundle> creds = readCredentials(credsFile);
            bindCredentials(projects, creds);
        } catch (Exception e) {
            markAllReauth(projects);
        }
    }

    private static void bindCredentials(List<Project> projects, Map<String, CredentialBundle> creds) {
        for (Project p : projects) {
            CredentialBundle b = creds.get(p.id);
            if (b == null || !b.hasRequiredEndpointAndCredential()) {
                clearSensitiveFields(p);
                p.requiresReauth = true;
                if (p.lastError == null || p.lastError.trim().isEmpty()) {
                    p.lastError = BackendAuthorization.CODE_REAUTH_REQUIRED;
                }
            } else {
                p.dbUrl = b.dbUrl;
                p.key = b.key;
                p.effectiveHttpsUrl = b.effectiveHttpsUrl;
                p.backendProjectId = b.backendProjectId;
                p.authToken = b.authToken;
                p.deviceCredential = b.deviceCredential;
                p.keyPlatformUrl = b.keyPlatformUrl;
                p.keyFingerprint = b.keyFingerprint;
                p.activationNonce = b.activationNonce;
                if (!b.connectionType.isEmpty()) {
                    p.connectionType = b.connectionType;
                }
                p.requiresReauth = false;
                if (BackendAuthorization.CODE_REAUTH_REQUIRED.equals(p.lastError)) {
                    p.lastError = "";
                }
            }
        }
    }

    private static void clearSensitiveFields(Project p) {
        p.dbUrl = "";
        p.key = "";
        p.effectiveHttpsUrl = "";
        p.backendProjectId = "";
        p.authToken = "";
        p.deviceCredential = "";
        p.keyPlatformUrl = "";
        p.keyFingerprint = "";
        p.activationNonce = "";
    }

    private static void markAllReauth(List<Project> projects) {
        for (Project p : projects) {
            clearSensitiveFields(p);
            p.requiresReauth = true;
            p.lastError = BackendAuthorization.CODE_REAUTH_REQUIRED;
        }
    }

    private static Map<String, CredentialBundle> readCredentials(File file) throws IOException, GeneralSecurityException {
        byte[] encrypted = readAllBytes(file);
        byte[] plain = cryptoEngine.decrypt(encrypted, CREDS_AAD);
        try {
            JSONObject root = new JSONObject(new String(plain, StandardCharsets.UTF_8));
            Map<String, CredentialBundle> map = new HashMap<>();
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String pid = keys.next();
                JSONObject entry = root.getJSONObject(pid);
                map.put(pid, new CredentialBundle(
                        entry.optString("dbUrl", ""),
                        entry.optString("key", ""),
                        entry.optString("effectiveHttpsUrl", ""),
                        entry.optString("backendProjectId", ""),
                        entry.optString("authToken", ""),
                        entry.optString("deviceCredential", ""),
                        entry.optString("keyPlatformUrl", ""),
                        entry.optString("keyFingerprint", ""),
                        entry.optString("activationNonce", ""),
                        entry.optString("connectionType", "")
                ));
            }
            return map;
        } catch (Exception e) {
            throw new GeneralSecurityException("Corrupted credential payload", e);
        }
    }

    private static void writeAndVerifyCredentials(File dst, List<Project> projects) throws IOException, GeneralSecurityException {
        JSONObject root = new JSONObject();
        try {
            for (Project p : projects) {
                if (!p.requiresReauth && p.hasValidCredentials()) {
                    root.put(p.id, new JSONObject()
                            .put("dbUrl", p.dbUrl != null ? p.dbUrl : "")
                            .put("key", p.key != null ? p.key : "")
                            .put("effectiveHttpsUrl", p.effectiveHttpsUrl != null ? p.effectiveHttpsUrl : "")
                            .put("backendProjectId", p.backendProjectId != null ? p.backendProjectId : "")
                            .put("authToken", p.authToken != null ? p.authToken : "")
                            .put("deviceCredential", p.deviceCredential != null ? p.deviceCredential : "")
                            .put("keyPlatformUrl", p.keyPlatformUrl != null ? p.keyPlatformUrl : "")
                            .put("keyFingerprint", p.keyFingerprint != null ? p.keyFingerprint : "")
                            .put("activationNonce", p.activationNonce != null ? p.activationNonce : "")
                            .put("connectionType", p.connectionType != null ? p.connectionType : ""));
                }
            }
        } catch (Exception e) {
            throw new IOException("Failed to serialize credentials", e);
        }
        byte[] plain = root.toString().getBytes(StandardCharsets.UTF_8);
        byte[] enc = cryptoEngine.encrypt(plain, CREDS_AAD);

        File tmp = new File(dst.getParentFile(), CREDS_FILE + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(enc);
            os.getFD().sync();
        }
        if (!tmp.renameTo(dst)) {
            if (dst.exists() && !dst.delete()) {
                throw new IOException("Unable to replace credential file");
            }
            if (!tmp.renameTo(dst)) {
                throw new IOException("Atomic credential rename failed");
            }
        }

        // Read back and verify authenticated decryption
        Map<String, CredentialBundle> verified = readCredentials(dst);
        for (Project p : projects) {
            if (!p.requiresReauth && p.hasValidCredentials()) {
                CredentialBundle b = verified.get(p.id);
                String expectedDb = p.dbUrl != null ? p.dbUrl : "";
                String expectedKey = p.key != null ? p.key : "";
                String expectedToken = p.authToken != null ? p.authToken : "";
                String expectedCred = p.deviceCredential != null ? p.deviceCredential : "";
                String expectedPid = p.backendProjectId != null ? p.backendProjectId : "";
                if (b == null
                        || !expectedDb.equals(b.dbUrl)
                        || !expectedKey.equals(b.key)
                        || !expectedToken.equals(b.authToken)
                        || !expectedCred.equals(b.deviceCredential)
                        || !expectedPid.equals(b.backendProjectId)) {
                    throw new GeneralSecurityException("Credential verification mismatch");
                }
            }
        }
    }

    private static void saveMetadataOnly(SharedPreferences sp, List<Project> projects) {
        JSONArray a = new JSONArray();
        for (Project p : projects) a.put(p.toMetadataJson());
        sp.edit().putString(META_PREF_KEY, a.toString()).commit();
    }

    private static void save(Context c) {
        saveMetadataOnly(Prefs.sp(c), cache);
        File credsFile = new File(c.getFilesDir(), CREDS_FILE);
        try {
            writeAndVerifyCredentials(credsFile, cache);
        } catch (Exception e) {
            markAllReauth(cache);
            saveMetadataOnly(Prefs.sp(c), cache);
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

    public static synchronized List<Project> all(Context c) { return new ArrayList<>(load(c)); }

    public static synchronized Project findById(Context c, String id) {
        if (id == null || id.isEmpty()) return null;
        for (Project p : load(c)) {
            if (id.equals(p.id)) return p;
        }
        return null;
    }

    public static synchronized boolean hasAny(Context c) { return !load(c).isEmpty(); }

    public static synchronized void add(Context c, Project p) {
        if (p == null) return;
        unmarkDeleted(c, p.id);
        load(c).add(p);
        save(c);
    }

    /**
     * Adds a project only when encrypted credentials and metadata both persist and
     * verify. On any failure the in-memory list is left unchanged so callers can
     * report a persistence failure instead of a false success.
     */
    public static synchronized boolean addVerified(Context c, Project p) {
        if (c == null || p == null || p.id == null || p.id.trim().isEmpty()) return false;
        List<Project> current = load(c);
        for (Project existing : current) {
            if (existing.id.equals(p.id)) return false;
        }
        List<Project> candidate = new ArrayList<>(current);
        candidate.add(p);
        File credsFile = new File(c.getFilesDir(), CREDS_FILE);
        try {
            writeAndVerifyCredentials(credsFile, candidate);
        } catch (Exception e) {
            try { writeAndVerifyCredentials(credsFile, current); } catch (Exception ignored) { }
            return false;
        }
        if (!saveMetadataOnlyChecked(Prefs.sp(c), candidate)) {
            try { writeAndVerifyCredentials(credsFile, current); } catch (Exception ignored) { }
            saveMetadataOnly(Prefs.sp(c), current);
            return false;
        }
        boolean found = false;
        try {
            JSONArray a = new JSONArray(Prefs.sp(c).getString(META_PREF_KEY, "[]"));
            for (int i = 0; i < a.length(); i++) {
                if (p.id.equals(a.getJSONObject(i).optString("id", ""))) found = true;
            }
            if (a.length() != candidate.size() || !found) {
                try { writeAndVerifyCredentials(credsFile, current); } catch (Exception ignored) { }
                saveMetadataOnly(Prefs.sp(c), current);
                return false;
            }
        } catch (Exception e) {
            try { writeAndVerifyCredentials(credsFile, current); } catch (Exception ignored) { }
            saveMetadataOnly(Prefs.sp(c), current);
            return false;
        }
        unmarkDeleted(c, p.id);
        cache = candidate;
        return true;
    }

    private static boolean saveMetadataOnlyChecked(SharedPreferences sp, List<Project> projects) {
        JSONArray a = new JSONArray();
        for (Project p : projects) a.put(p.toMetadataJson());
        if (!sp.edit().putString(META_PREF_KEY, a.toString()).commit()) return false;
        try {
            JSONArray readBack = new JSONArray(sp.getString(META_PREF_KEY, "[]"));
            return readBack.length() == projects.size();
        } catch (Exception e) {
            return false;
        }
    }

    public static synchronized void remove(Context c, String id) {
        if (id == null || id.isEmpty()) return;
        markDeletedInternal(c, id);
        Iterator<Project> it = load(c).iterator();
        while (it.hasNext()) if (it.next().id.equals(id)) it.remove();
        save(c);
        try { Store.quarantineDeletedProject(c, id); } catch (Exception ignored) { }
        try { SyncScheduler.cancelProjectWork(c, id); } catch (Exception ignored) { }
        DeletionObserver obs = deletionObserver;
        if (obs != null) {
            try { obs.onProjectDeleted(c, id); } catch (Exception ignored) { }
        }
    }

    public static synchronized void update(Context c, String id, Mut m) {
        for (Project p : load(c)) {
            if (p.id.equals(id)) { m.apply(p); save(c); return; }
        }
    }

    public static synchronized void updateCredentials(Context c, String id, String dbUrl, String key) {
        for (Project p : load(c)) {
            if (p.id.equals(id)) {
                p.dbUrl = dbUrl != null ? dbUrl : "";
                p.key = key != null ? key : "";
                // hasValidCredentials() returns false while requiresReauth is true, so clear the
                // flag first before re-evaluating; otherwise a re-auth can never resume sync.
                p.requiresReauth = false;
                p.requiresReauth = !p.hasValidCredentials();
                p.lastError = p.requiresReauth ? BackendAuthorization.CODE_REAUTH_REQUIRED : "";
                if (!p.requiresReauth && BackendAuthorization.CODE_REAUTH_REQUIRED.equals(p.syncStateLabel)) {
                    p.syncStateLabel = "IDLE";
                }
                save(c);
                return;
            }
        }
    }

    /** Fail-closed revocation: clears encrypted deviceCredential and requires explicit re-activation. */
    public static synchronized void revokePlatformSession(Context c, String projectId, String errorCode) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return;
        String cleanErr = (errorCode != null && !errorCode.trim().isEmpty())
                ? errorCode.trim()
                : BackendAuthorization.CODE_INSTALLATION_REVOKED;
        for (Project p : load(c)) {
            if (p.id.equals(projectId)) {
                p.deviceCredential = "";
                p.authToken = "";
                p.key = "";
                p.requiresReauth = true;
                p.lastError = cleanErr;
                p.syncStateLabel = BackendAuthorization.CODE_REAUTH_REQUIRED;
                if ("PROJECT_ARCHIVED".equalsIgnoreCase(cleanErr)) {
                    p.activationStatus = "ARCHIVED";
                } else if ("PROJECT_EXPIRED".equalsIgnoreCase(cleanErr)) {
                    p.activationStatus = "EXPIRED";
                } else if ("PROJECT_INACTIVE".equalsIgnoreCase(cleanErr)) {
                    p.activationStatus = "INACTIVE";
                } else {
                    p.activationStatus = "REVOKED";
                }
                p.keyStatus = cleanErr;
                p.updatedAt = System.currentTimeMillis();
                save(c);
                return;
            }
        }
    }

    /**
     * Fail-closed Supabase re-authentication: an authoritative 401 after token refresh means the
     * session is no longer valid. Clears the stale bearer token and blocks sync until re-auth.
     */
    public static synchronized void requireSupabaseReauth(Context c, String projectId, String errorCode) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return;
        String cleanErr = (errorCode != null && !errorCode.trim().isEmpty())
                ? errorCode.trim()
                : BackendAuthorization.CODE_REAUTH_REQUIRED;
        for (Project p : load(c)) {
            if (p.id.equals(projectId)) {
                p.authToken = "";
                p.requiresReauth = true;
                p.lastError = cleanErr;
                p.syncStateLabel = BackendAuthorization.CODE_REAUTH_REQUIRED;
                p.updatedAt = System.currentTimeMillis();
                save(c);
                return;
            }
        }
    }

    /** Updates encrypted bearer tokens for Supabase projects matching a refreshed Auth endpoint. */
    public static synchronized void refreshSupabaseBearerToken(Context c, String endpointBaseUrl, String newToken) {
        if (c == null || endpointBaseUrl == null || endpointBaseUrl.trim().isEmpty()
                || newToken == null || newToken.trim().isEmpty()) {
            return;
        }
        String normTarget = SupabaseAuthManager.normalizeUrl(endpointBaseUrl);
        String cleanToken = newToken.trim();
        boolean changed = false;
        for (Project p : load(c)) {
            if (p.isSupabaseBackend()) {
                String ep = SupabaseAuthManager.normalizeUrl(p.resolvedHttpsEndpoint());
                if (normTarget.equalsIgnoreCase(ep) && (!cleanToken.equals(p.authToken) || p.requiresReauth)) {
                    p.authToken = cleanToken;
                    // A successful sign-in or token refresh is authoritative re-authentication:
                    // clear the REAUTH_REQUIRED block before checking credential completeness.
                    p.requiresReauth = false;
                    p.requiresReauth = !p.hasValidCredentials();
                    if (!p.requiresReauth) {
                        p.lastError = "";
                        if (BackendAuthorization.CODE_REAUTH_REQUIRED.equals(p.syncStateLabel)) {
                            p.syncStateLabel = "IDLE";
                        }
                    }
                    changed = true;
                }
            }
        }
        if (changed) {
            save(c);
        }
    }

    // --- Deleted Project Tombstone Registry (prevents mid-flight / delayed sync resurrection) ---

    private static synchronized void markDeletedInternal(Context c, String projectId) {
        if (projectId == null || projectId.trim().isEmpty()) return;
        SharedPreferences sp = Prefs.sp(c);
        Set<String> set = new HashSet<>(sp.getStringSet(TOMBSTONE_PREF_KEY, new HashSet<>()));
        set.add(projectId.trim());
        sp.edit().putStringSet(TOMBSTONE_PREF_KEY, set).commit();
    }

    private static synchronized void unmarkDeleted(Context c, String projectId) {
        if (projectId == null || projectId.trim().isEmpty()) return;
        SharedPreferences sp = Prefs.sp(c);
        Set<String> existing = sp.getStringSet(TOMBSTONE_PREF_KEY, null);
        if (existing != null && existing.contains(projectId.trim())) {
            Set<String> copy = new HashSet<>(existing);
            copy.remove(projectId.trim());
            sp.edit().putStringSet(TOMBSTONE_PREF_KEY, copy).commit();
        }
        try {
            NexoraDatabase.getInstance(c).smsDao().deleteTombstone(projectId.trim());
        } catch (Exception ignored) { }
    }

    public static synchronized boolean isDeleted(Context c, String projectId) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return false;
        String pid = projectId.trim();
        Set<String> set = Prefs.sp(c).getStringSet(TOMBSTONE_PREF_KEY, null);
        if (set != null && set.contains(pid)) return true;
        return Store.hasRoomTombstone(c, pid);
    }

    // --- Local Consumed One-Time Reader Key Fingerprint Ledger ---

    public static String fingerprintReaderKey(String rawKey) {
        if (rawKey == null) return "";
        return SupabasePoolerConfig.sha256Hex(rawKey.trim().toUpperCase(Locale.US));
    }

    public static synchronized boolean isReaderKeyLocallyConsumed(Context c, String keyFingerprint) {
        if (c == null || keyFingerprint == null || keyFingerprint.isEmpty()) return false;
        Set<String> set = Prefs.sp(c).getStringSet(CONSUMED_KEYS_PREF_KEY, null);
        return set != null && set.contains(keyFingerprint);
    }

    public static synchronized void recordConsumedReaderKey(Context c, String keyFingerprint) {
        if (c == null || keyFingerprint == null || keyFingerprint.isEmpty()) return;
        SharedPreferences sp = Prefs.sp(c);
        Set<String> set = new HashSet<>(sp.getStringSet(CONSUMED_KEYS_PREF_KEY, new HashSet<>()));
        set.add(keyFingerprint);
        sp.edit().putStringSet(CONSUMED_KEYS_PREF_KEY, set).commit();
    }

    // --- Pending One-Time Activation Nonces (survives lost HTTP responses & restarts) ---

    private static String pendingNonceEntryKey(String endpointOrUrl, String keyFingerprint) {
        String base = (endpointOrUrl != null ? endpointOrUrl.trim().toLowerCase(Locale.US) : "")
                + "|" + (keyFingerprint != null ? keyFingerprint.trim() : "");
        return SupabasePoolerConfig.sha256Hex(base);
    }

    public static synchronized String peekPendingActivationNonce(
            Context c, String endpointOrUrl, String keyFingerprint) {
        if (c == null || keyFingerprint == null || keyFingerprint.isEmpty()) return "";
        try {
            JSONObject obj = new JSONObject(Prefs.sp(c).getString(PENDING_NONCES_PREF_KEY, "{}"));
            return obj.optString(pendingNonceEntryKey(endpointOrUrl, keyFingerprint), "");
        } catch (Exception e) {
            return "";
        }
    }

    public static synchronized String getOrCreatePendingActivationNonce(
            Context c, String endpointOrUrl, String keyFingerprint) {
        String existing = peekPendingActivationNonce(c, endpointOrUrl, keyFingerprint);
        if (!existing.isEmpty()) return existing;
        String created = java.util.UUID.randomUUID().toString();
        if (c != null && keyFingerprint != null && !keyFingerprint.isEmpty()) {
            try {
                SharedPreferences sp = Prefs.sp(c);
                JSONObject obj = new JSONObject(sp.getString(PENDING_NONCES_PREF_KEY, "{}"));
                obj.put(pendingNonceEntryKey(endpointOrUrl, keyFingerprint), created);
                sp.edit().putString(PENDING_NONCES_PREF_KEY, obj.toString()).commit();
            } catch (Exception ignored) { }
        }
        return created;
    }

    public static synchronized void clearPendingActivationNonce(
            Context c, String endpointOrUrl, String keyFingerprint) {
        if (c == null || keyFingerprint == null || keyFingerprint.isEmpty()) return;
        try {
            SharedPreferences sp = Prefs.sp(c);
            String raw = sp.getString(PENDING_NONCES_PREF_KEY, "");
            if (raw.isEmpty()) return;
            JSONObject obj = new JSONObject(raw);
            String k = pendingNonceEntryKey(endpointOrUrl, keyFingerprint);
            if (obj.has(k)) {
                obj.remove(k);
                sp.edit().putString(PENDING_NONCES_PREF_KEY, obj.toString()).commit();
            }
        } catch (Exception ignored) { }
    }
}
