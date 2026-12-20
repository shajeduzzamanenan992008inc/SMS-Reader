package com.omega.nexora;

import android.content.Context;

import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Firebase-first Project Add workflow (v1.2 reference parity).
 *
 * Validation contract (same as the reference implementation):
 *   GET {firebaseDatabaseUrl}/readers/{readerKey}.json
 *
 * A project is created only when:
 * - the Firebase Database URL is a valid HTTPS endpoint,
 * - the Reader Key has a valid format and belongs to the supplied database,
 * - the reader record exists as a JSON object,
 * - `active` is strictly boolean true,
 * - the key is not used, revoked or expired (when those fields are present),
 * - no duplicate project exists, and
 * - encrypted local persistence is written and verified.
 *
 * Production Firebase Realtime Database security rules are never weakened.
 * A 401/403 response from the server is mapped to PERMISSION_DENIED and fails closed.
 */
public final class FirebaseProjectAdd {
    private FirebaseProjectAdd() {}

    public static final String CODE_DUPLICATE_REQUEST = "PROJECT_ADD_IN_PROGRESS";
    public static final String CODE_FIREBASE_PERMISSION_DENIED = "FIREBASE_PERMISSION_DENIED";
    public static final String CODE_INVALID_RESPONSE = "INVALID_RESPONSE";
    public static final String CODE_PERSISTENCE_FAILED = "PERSISTENCE_FAILED";

    /** Guards against duplicate project creation from repeated taps, retries or callbacks. */
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();

    public static final class AddOutcome {
        public final ReaderActivation.Result result;
        public final Project project;

        AddOutcome(ReaderActivation.Result result, Project project) {
            this.result = result;
            this.project = project;
        }
    }

    /**
     * True when the parsed endpoint uses the Firebase RTDB contract.
     * The loopback case exists only while tests enable Api.setAllowLoopbackForTesting(true).
     */
    public static boolean isFirebaseEndpoint(SupabasePoolerConfig cfg) {
        if (cfg == null) return false;
        if (cfg.isFirebase()) return true;
        return Api.isAllowLoopbackForTesting()
                && cfg.type == SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY
                && cfg.httpsBaseUrl != null
                && cfg.httpsBaseUrl.startsWith("http://127.0.0.1:");
    }

    public static String normalizeReaderKey(String rawKey) {
        return rawKey != null ? rawKey.trim().toUpperCase(Locale.ROOT) : "";
    }

    private static String normalizeEndpoint(String raw) {
        String u = raw != null ? raw.trim() : "";
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.endsWith(".json")) u = u.substring(0, u.length() - 5);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u.toLowerCase(Locale.ROOT);
    }

    private static boolean sameEndpoint(Project p, SupabasePoolerConfig cfg) {
        if (p == null) return false;
        String target = normalizeEndpoint(cfg.httpsBaseUrl);
        if (target.isEmpty()) return false;
        return target.equals(normalizeEndpoint(p.dbUrl))
                || target.equals(normalizeEndpoint(p.resolvedHttpsEndpoint()));
    }

    private static boolean isDuplicateProject(
            Context ctx, SupabasePoolerConfig cfg, String key, String fingerprint, String ignoreProjectId) {
        for (Project p : Projects.all(ctx)) {
            if (ignoreProjectId != null && ignoreProjectId.equals(p.id)) continue;
            if (!sameEndpoint(p, cfg)) continue;
            String existingKey = p.key != null ? p.key.trim().toUpperCase(Locale.ROOT) : "";
            boolean sameKey = !key.isEmpty() && key.equals(existingKey);
            boolean sameFp = !fingerprint.isEmpty()
                    && (fingerprint.equals(p.keyFingerprint)
                    || fingerprint.equals(Projects.fingerprintReaderKey(existingKey)));
            if (sameKey || sameFp) return true;
        }
        return false;
    }

    private static String inFlightToken(SupabasePoolerConfig cfg, String fingerprint) {
        return SupabasePoolerConfig.sha256Hex(
                normalizeEndpoint(cfg.httpsBaseUrl) + "|" + fingerprint);
    }

    private static String generateUniqueLocalId(Context ctx) {
        long base = System.currentTimeMillis();
        String id = String.valueOf(base);
        int suffix = 1;
        while (Projects.findById(ctx, id) != null) {
            id = base + "_" + suffix++;
        }
        return id;
    }

    /** Validates only the Firebase Reader Key against `readers/{readerKey}`. */
    public static ReaderActivation.Result validateReaderKey(String dbUrl, String rawKey) {
        final SupabasePoolerConfig cfg;
        try {
            cfg = SupabasePoolerConfig.parse(dbUrl, Api.isAllowLoopbackForTesting());
        } catch (IllegalArgumentException e) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT",
                    new IOException(SupabasePoolerConfig.scrubSecrets(e.getMessage())));
        }
        if (!isFirebaseEndpoint(cfg)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT", null);
        }
        String key = normalizeReaderKey(rawKey);
        if (key.isEmpty() || !ReaderActivation.isValidReaderKey(key)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_KEY_FORMAT, 0,
                    ReaderActivation.CODE_INVALID_KEY_FORMAT, null);
        }
        try {
            String raw = Api.getFirebaseReaderRecord(cfg.httpsBaseUrl, key);
            return validateReaderRecord(raw, cfg, key);
        } catch (HttpError he) {
            if (he.code == 401 || he.code == 403) {
                return ReaderActivation.Result.fail(
                        ReaderActivation.Status.PERMISSION_DENIED, he.code,
                        CODE_FIREBASE_PERMISSION_DENIED, null);
            }
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.NETWORK_ERROR, he.code, "HTTP_" + he.code, he);
        } catch (IOException ioe) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                    new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage())));
        } catch (Exception e) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_RESPONSE, 200, CODE_INVALID_RESPONSE, null);
        }
    }

    private static ReaderActivation.Result validateReaderRecord(
            String raw, SupabasePoolerConfig cfg, String key) {
        String trimmed = raw != null ? raw.trim() : "";
        if (trimmed.isEmpty()) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_RESPONSE, 200, CODE_INVALID_RESPONSE, null);
        }
        if ("null".equals(trimmed)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.KEY_NOT_FOUND, 200, "KEY_NOT_FOUND", null);
        }
        if (!trimmed.startsWith("{")) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_RESPONSE, 200, CODE_INVALID_RESPONSE, null);
        }
        final JSONObject obj;
        try {
            obj = new JSONObject(trimmed);
        } catch (Exception e) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_RESPONSE, 200, CODE_INVALID_RESPONSE, null);
        }

        String status = ReaderActivation.optNullableString(obj, "status");
        if ("USED".equalsIgnoreCase(status)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.KEY_ALREADY_USED, 200,
                    ReaderActivation.CODE_KEY_ALREADY_USED, null);
        }
        if ("REVOKED".equalsIgnoreCase(status)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.KEY_DISABLED, 200,
                    ReaderActivation.CODE_KEY_REVOKED, null);
        }
        if ("EXPIRED".equalsIgnoreCase(status)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.KEY_EXPIRED, 200,
                    ReaderActivation.CODE_KEY_EXPIRED, null);
        }

        ReaderActivation.Result usedFailure = strictTrueFlag(obj, "used",
                ReaderActivation.Status.KEY_ALREADY_USED, ReaderActivation.CODE_KEY_ALREADY_USED);
        if (usedFailure != null) return usedFailure;
        ReaderActivation.Result revokedFailure = strictTrueFlag(obj, "revoked",
                ReaderActivation.Status.KEY_DISABLED, ReaderActivation.CODE_KEY_REVOKED);
        if (revokedFailure != null) return revokedFailure;
        ReaderActivation.Result expiredFailure = strictTrueFlag(obj, "expired",
                ReaderActivation.Status.KEY_EXPIRED, ReaderActivation.CODE_KEY_EXPIRED);
        if (expiredFailure != null) return expiredFailure;

        if (!obj.has("active") || !(obj.opt("active") instanceof Boolean)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_RESPONSE, 200, CODE_INVALID_RESPONSE, null);
        }
        if (!obj.optBoolean("active", false)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.KEY_DISABLED, 200, "KEY_DISABLED", null);
        }

        String fingerprint = Projects.fingerprintReaderKey(key);
        return ReaderActivation.Result.okOneTime(
                "", "", "", "", "",
                "ACTIVE", "ACTIVE", cfg.type.wireName, 0,
                "", cfg.httpsBaseUrl, cfg.canonicalInput, cfg.type,
                fingerprint, ReaderActivation.safePrefix(key), "",
                false, System.currentTimeMillis());
    }

    /**
     * Returns a failure result when a defined boolean flag is true or has an unexpected type.
     * Absent or false flags return null so validation continues.
     */
    private static ReaderActivation.Result strictTrueFlag(
            JSONObject obj, String field, ReaderActivation.Status statusOnTrue, String errorCode) {
        if (!obj.has(field) || obj.isNull(field)) return null;
        Object value = obj.opt(field);
        if (!(value instanceof Boolean)) {
            return ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_RESPONSE, 200, CODE_INVALID_RESPONSE, null);
        }
        if ((Boolean) value) {
            return ReaderActivation.Result.fail(statusOnTrue, 200, errorCode, null);
        }
        return null;
    }

    /**
     * Validates the Reader Key first, then persists the project exactly once through the
     * existing encrypted Projects vault. Never reports success before both steps succeed.
     */
    public static AddOutcome addProject(Context ctx, String name, String dbUrl, String rawKey) {
        final String cleanName = name != null ? name.trim() : "";
        if (cleanName.isEmpty()) {
            return new AddOutcome(ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_PROJECT_NAME, 0, "INVALID_PROJECT_NAME", null), null);
        }
        final SupabasePoolerConfig cfg;
        try {
            cfg = SupabasePoolerConfig.parse(dbUrl, Api.isAllowLoopbackForTesting());
        } catch (IllegalArgumentException e) {
            return new AddOutcome(ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT",
                    new IOException(SupabasePoolerConfig.scrubSecrets(e.getMessage()))), null);
        }
        if (!isFirebaseEndpoint(cfg)) {
            return new AddOutcome(ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT", null), null);
        }
        final String key = normalizeReaderKey(rawKey);
        if (key.isEmpty() || !ReaderActivation.isValidReaderKey(key)) {
            return new AddOutcome(ReaderActivation.Result.fail(
                    ReaderActivation.Status.INVALID_KEY_FORMAT, 0,
                    ReaderActivation.CODE_INVALID_KEY_FORMAT, null), null);
        }
        final String fingerprint = Projects.fingerprintReaderKey(key);
        if (isDuplicateProject(ctx, cfg, key, fingerprint, null)) {
            return new AddOutcome(ReaderActivation.Result.fail(
                    ReaderActivation.Status.DUPLICATE_PROJECT, 0, "DUPLICATE_PROJECT", null), null);
        }
        final String token = inFlightToken(cfg, fingerprint);
        if (!IN_FLIGHT.add(token)) {
            return new AddOutcome(ReaderActivation.Result.fail(
                    ReaderActivation.Status.DUPLICATE_PROJECT, 0, CODE_DUPLICATE_REQUEST, null), null);
        }
        try {
            ReaderActivation.Result res = validateReaderKey(dbUrl, key);
            if (!res.isActivated()) {
                return new AddOutcome(res, null);
            }
            if (isDuplicateProject(ctx, cfg, key, fingerprint, null)) {
                return new AddOutcome(ReaderActivation.Result.fail(
                        ReaderActivation.Status.DUPLICATE_PROJECT, 0, "DUPLICATE_PROJECT", null), null);
            }
            long now = System.currentTimeMillis();
            Project created = new Project(
                    generateUniqueLocalId(ctx), cleanName, cfg.canonicalInput, key, 0, "");
            created.active = true;
            created.connectionType = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
            created.databaseProvider = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
            created.effectiveHttpsUrl = cfg.httpsBaseUrl;
            created.keyFingerprint = fingerprint;
            created.keyPrefix = ReaderActivation.safePrefix(key);
            created.activationStatus = "ACTIVE";
            created.keyStatus = "ACTIVE";
            created.schemaCheckStatus = "UNVERIFIED";
            created.lastValidatedAt = now;
            created.activatedAt = now;
            created.createdAt = now;
            created.updatedAt = now;
            if (!created.hasProjectScopedAuth()) {
                created.lastError = BackendAuthorization.CODE_BLOCKED;
                created.syncStateLabel = "AUTH_BLOCKED";
            }
            if (!Projects.addVerified(ctx, created)) {
                return new AddOutcome(ReaderActivation.Result.fail(
                        ReaderActivation.Status.PERSISTENCE_FAILED, 0, CODE_PERSISTENCE_FAILED, null), null);
            }
            return new AddOutcome(res, created);
        } finally {
            IN_FLIGHT.remove(token);
        }
    }
}
