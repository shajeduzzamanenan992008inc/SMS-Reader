package com.omega.nexora;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Project-scoped Reader Key verification and strict one-time consumption lifecycle.
 *
 * Contract:
 * - Reader Key is validated & atomically consumed (`UNUSED -> USED`) ONLY during initial
 *   Project creation/activation.
 * - Preserves canonical server identity (`project_id`, `project_name`, `reader_id`,
 *   nullable `reader_name`, `reader_key_id`, `activation_status`, `key_status`,
 *   `database_provider`, `schema_version`). NEVER fabricates `reader_name` when omitted.
 * - Supports Supabase Pooler / REST, Firebase RTDB, and custom HTTPS gateways;
 *   direct DB URIs lacking an HTTPS gateway fail closed with `ACTIVATION_CONTRACT_BLOCKED`.
 */
public final class ReaderActivation {
    private ReaderActivation() {}

    public static final String CODE_ACTIVATION_BLOCKED = BackendAuthorization.CODE_ACTIVATION_BLOCKED;
    public static final String CODE_INVALID_KEY_FORMAT = "INVALID_READER_KEY_FORMAT";
    public static final String CODE_KEY_ALREADY_USED = "READER_KEY_ALREADY_USED";
    public static final String CODE_KEY_REVOKED = "READER_KEY_REVOKED";
    public static final String CODE_PROJECT_INACTIVE = "PROJECT_INACTIVE_OR_DELETED";
    public static final String CODE_PROJECT_NAME_MISMATCH = "PROJECT_NAME_MISMATCH";
    public static final String CODE_READER_NAME_NOT_CONFIGURED = "READER_NAME_NOT_CONFIGURED";
    public static final String CODE_KEY_EXPIRED = "KEY_EXPIRED";
    public static final String CODE_ACTIVE_INSTALLATION_EXISTS = "ACTIVE_INSTALLATION_EXISTS";
    public static final String CODE_PERMISSION_DENIED = BackendAuthorization.CODE_PERMISSION_DENIED;
    public static final String CODE_PROJECT_ARCHIVED = "PROJECT_ARCHIVED";
    public static final String CODE_PROJECT_EXPIRED = "PROJECT_EXPIRED";
    public static final String CODE_RATE_LIMITED = BackendAuthorization.CODE_RATE_LIMITED;
    public static final String CODE_SCHEMA_INVALID = BackendAuthorization.CODE_SCHEMA_INVALID;

    private static final Pattern READER_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{4,100}$");
    private static final Pattern UNIVERSAL_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{4,200}$");
    static final int MIN_SCHEMA_VERSION = 6;
    static final int PREFLIGHT_SCHEMA_VERSION = 7;

    /** Same normalization as SQL normalize_nexora_identity_text: lower + collapsed whitespace. */
    static String normalizeProjectName(String value) {
        if (value == null) return "";
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.US);
    }

    static boolean projectNamesMatch(String a, String b) {
        String na = normalizeProjectName(a);
        String nb = normalizeProjectName(b);
        return !na.isEmpty() && na.equals(nb);
    }

    public enum Status {
        ACTIVATED,
        KEY_NOT_FOUND,
        KEY_DISABLED,
        KEY_ALREADY_USED,
        KEY_EXPIRED,
        PROJECT_INACTIVE,
        PROJECT_ARCHIVED,
        PROJECT_EXPIRED,
        PROJECT_NAME_MISMATCH,
        READER_NAME_NOT_CONFIGURED,
        ACTIVE_INSTALLATION_EXISTS,
        PERMISSION_DENIED,
        DEVICE_REVOKED,
        DEVICE_LIMIT_REACHED,
        DEVICE_ID_REQUIRED,
        RATE_LIMITED,
        USAGE_LIMIT_REACHED,
        DATABASE_URL_MISMATCH,
        SERVER_CONFIGURATION_ERROR,
        SCHEMA_VALIDATION_FAILED,
        INVALID_ENDPOINT,
        INVALID_KEY_FORMAT,
        ACTIVATION_CONTRACT_BLOCKED,
        NETWORK_ERROR,
        DUPLICATE_PROJECT,
        PERSISTENCE_FAILED,
        INVALID_RESPONSE,
        INVALID_PROJECT_NAME
    }

    public static final class Result {
        public final Status status;
        public final int httpCode;
        public final String errorCode;
        public final IOException ioError;
        public final String backendProjectId;
        public final String backendProjectName;
        public final String readerId;
        public final String readerName; // Empty when omitted by key-gen backend; NEVER fabricated
        public final String readerKeyId;
        public final String installationId;
        public final String deviceCredential;
        public final String keyPlatformUrl;
        public final String keyTypeId;
        public final String keyTypeName;
        public final String keyPermissions;
        public final String keyExpiresAt;
        public final String activationStatus;
        public final String keyStatus;
        public final String databaseProvider;
        public final int schemaVersion;
        public final String authToken;
        public final String effectiveHttpsUrl;
        public final String canonicalInput;
        public final SupabasePoolerConfig.ConnectionType connectionType;
        public final String keyFingerprint;
        public final String keyPrefix;
        public final String activationNonce;
        public final boolean recovered;
        public final long consumedAt;
        public final int retryAfterSeconds;

        private Result(
                Status status,
                int httpCode,
                String errorCode,
                IOException ioError,
                String backendProjectId,
                String backendProjectName,
                String readerId,
                String readerName,
                String readerKeyId,
                String installationId,
                String deviceCredential,
                String keyPlatformUrl,
                String keyTypeId,
                String keyTypeName,
                String keyPermissions,
                String keyExpiresAt,
                String activationStatus,
                String keyStatus,
                String databaseProvider,
                int schemaVersion,
                String authToken,
                String effectiveHttpsUrl,
                String canonicalInput,
                SupabasePoolerConfig.ConnectionType connectionType,
                String keyFingerprint,
                String keyPrefix,
                String activationNonce,
                boolean recovered,
                long consumedAt,
                int retryAfterSeconds) {
            this.status = status;
            this.httpCode = httpCode;
            this.errorCode = errorCode;
            this.ioError = ioError;
            this.backendProjectId = backendProjectId != null ? backendProjectId : "";
            this.backendProjectName = backendProjectName != null ? backendProjectName : "";
            this.readerId = readerId != null ? readerId : "";
            this.readerName = readerName != null ? readerName : "";
            this.readerKeyId = readerKeyId != null ? readerKeyId : "";
            this.installationId = installationId != null ? installationId : "";
            this.deviceCredential = deviceCredential != null ? deviceCredential : "";
            this.keyPlatformUrl = keyPlatformUrl != null ? keyPlatformUrl : "";
            this.keyTypeId = keyTypeId != null ? keyTypeId : "";
            this.keyTypeName = keyTypeName != null ? keyTypeName : "";
            this.keyPermissions = keyPermissions != null ? keyPermissions : "";
            this.keyExpiresAt = keyExpiresAt != null ? keyExpiresAt : "";
            this.activationStatus = activationStatus != null ? activationStatus : "ACTIVE";
            this.keyStatus = keyStatus != null ? keyStatus : "USED";
            this.databaseProvider = databaseProvider != null ? databaseProvider : "";
            this.schemaVersion = schemaVersion;
            this.authToken = authToken != null ? authToken : "";
            this.effectiveHttpsUrl = effectiveHttpsUrl != null ? effectiveHttpsUrl : "";
            this.canonicalInput = canonicalInput != null ? canonicalInput : "";
            this.connectionType = connectionType != null
                    ? connectionType : SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY;
            this.keyFingerprint = keyFingerprint != null ? keyFingerprint : "";
            this.keyPrefix = keyPrefix != null ? keyPrefix : "";
            this.activationNonce = activationNonce != null ? activationNonce : "";
            this.recovered = recovered;
            this.consumedAt = consumedAt;
            this.retryAfterSeconds = Math.max(0, retryAfterSeconds);
        }

        public boolean isActivated() {
            return status == Status.ACTIVATED;
        }

        static Result ok() {
            return new Result(Status.ACTIVATED, 200, "", null,
                    "", "", "", "", "", "", "", "", "", "", "", "",
                    "ACTIVE", "USED", "", 0,
                    "", "", "", SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY,
                    "", "", "", false, System.currentTimeMillis(), 0);
        }

        static Result okOneTime(
                String backendProjectId,
                String backendProjectName,
                String readerId,
                String readerName,
                String readerKeyId,
                String activationStatus,
                String keyStatus,
                String databaseProvider,
                int schemaVersion,
                String authToken,
                String effectiveHttpsUrl,
                String canonicalInput,
                SupabasePoolerConfig.ConnectionType connectionType,
                String keyFingerprint,
                String keyPrefix,
                String activationNonce,
                boolean recovered,
                long consumedAt) {
            return new Result(
                    Status.ACTIVATED, 200, "", null,
                    backendProjectId, backendProjectName, readerId, readerName, readerKeyId,
                    "", "", "", "", "", "", "",
                    activationStatus, keyStatus, databaseProvider, schemaVersion,
                    authToken, effectiveHttpsUrl, canonicalInput,
                    connectionType, keyFingerprint, keyPrefix, activationNonce, recovered, consumedAt, 0
            );
        }

        static Result okPlatform(
                String backendProjectId,
                String backendProjectName,
                String readerId,
                String readerName,
                String readerKeyId,
                String installationId,
                String deviceCredential,
                String keyPlatformUrl,
                String keyTypeId,
                String keyTypeName,
                String keyPermissions,
                String keyExpiresAt,
                String activationStatus,
                String keyStatus,
                String databaseProvider,
                String authToken,
                String effectiveHttpsUrl,
                String canonicalInput,
                SupabasePoolerConfig.ConnectionType connectionType,
                String keyFingerprint,
                String keyPrefix,
                String activationNonce,
                long consumedAt) {
            return new Result(
                    Status.ACTIVATED, 200, "", null,
                    backendProjectId, backendProjectName, readerId, readerName, readerKeyId,
                    installationId, deviceCredential, keyPlatformUrl,
                    keyTypeId, keyTypeName, keyPermissions, keyExpiresAt,
                    activationStatus, keyStatus, databaseProvider, 0,
                    authToken, effectiveHttpsUrl, canonicalInput,
                    connectionType, keyFingerprint, keyPrefix, activationNonce, false, consumedAt, 0
            );
        }

        static Result fail(Status status, int httpCode, String errorCode, IOException ioError) {
            return failWithProjectName(status, httpCode, errorCode, "", ioError, 0);
        }

        static Result failWithRetry(Status status, int httpCode, String errorCode, IOException ioError, int retryAfterSeconds) {
            return failWithProjectName(status, httpCode, errorCode, "", ioError, retryAfterSeconds);
        }

        static Result failWithProjectName(
                Status status, int httpCode, String errorCode, String canonicalProjectName, IOException ioError) {
            return failWithProjectName(status, httpCode, errorCode, canonicalProjectName, ioError, 0);
        }

        static Result failWithProjectName(
                Status status, int httpCode, String errorCode, String canonicalProjectName,
                IOException ioError, int retryAfterSeconds) {
            return new Result(status, httpCode, errorCode != null ? errorCode : "", ioError,
                    "", canonicalProjectName != null ? canonicalProjectName : "", "", "", "",
                    "", "", "", "", "", "", "",
                    "INACTIVE", "UNKNOWN", "", 0,
                    "", "", "", SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY,
                    "", "", "", false, 0L, retryAfterSeconds);
        }
    }

    public static boolean isValidReaderKey(String key) {
        if (key == null) return false;
        return READER_KEY_PATTERN.matcher(key.trim()).matches();
    }

    public static boolean isValidUniversalKey(String key) {
        if (key == null) return false;
        return UNIVERSAL_KEY_PATTERN.matcher(key.trim()).matches();
    }

    public static String safePrefix(String key) {
        if (key == null) return "";
        String t = key.trim();
        return t.length() <= 6 ? t : t.substring(0, 6);
    }

    static String optNullableString(JSONObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || obj.isNull(key)) return "";
        String val = obj.optString(key, "").trim();
        return "null".equalsIgnoreCase(val) ? "" : val;
    }

    /**
     * Firebase RTDB verification against `/projects/{backendProjectId}/readers/{readerKey}`.
     * Fails closed with ACTIVATION_CONTRACT_BLOCKED before any network request when auth is absent.
     */
    public static Result verify(String dbUrl, String rawKey, String backendProjectId, String authToken) {
        final String validatedUrl;
        try {
            validatedUrl = Api.validateEndpoint(dbUrl);
        } catch (IOException e) {
            return Result.fail(Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT", e);
        }

        String key = rawKey != null ? rawKey.trim() : "";
        if (!isValidReaderKey(key)) {
            return Result.fail(Status.INVALID_KEY_FORMAT, 0, CODE_INVALID_KEY_FORMAT, null);
        }

        if (!BackendAuthorization.canActivateReader(backendProjectId, authToken)) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
        }

        String pid = backendProjectId.trim();
        String token = authToken.trim();
        String path = "projects/" + pid + "/readers/" + key;
        try {
            String raw = Api.get(validatedUrl, path, token);
            if ("null".equals(raw)) {
                return Result.fail(Status.KEY_NOT_FOUND, 200, "KEY_NOT_FOUND", null);
            }
            JSONObject obj = new JSONObject(raw);
            String st = obj.optString("status", "");
            if ("USED".equalsIgnoreCase(st) || obj.optBoolean("used", false)) {
                return Result.fail(Status.KEY_ALREADY_USED, 200, CODE_KEY_ALREADY_USED, null);
            }
            if ("REVOKED".equalsIgnoreCase(st)) {
                return Result.fail(Status.KEY_DISABLED, 200, CODE_KEY_REVOKED, null);
            }
            if (!obj.optBoolean("active", false)) {
                return Result.fail(Status.KEY_DISABLED, 200, "KEY_DISABLED", null);
            }
            return Result.ok();
        } catch (HttpError he) {
            if (he.code == 401 || he.code == 403) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, he.code, CODE_ACTIVATION_BLOCKED, he);
            }
            if (he.code == 409) {
                return Result.fail(Status.KEY_ALREADY_USED, 409, CODE_KEY_ALREADY_USED, he);
            }
            return Result.fail(Status.NETWORK_ERROR, he.code, "HTTP_" + he.code, he);
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR", ioe);
        } catch (Exception e) {
            return Result.fail(Status.NETWORK_ERROR, 0, "VERIFICATION_FAILED", null);
        }
    }

    /**
     * One-time project creation & activation across Firebase RTDB, Supabase Pooler/REST, or HTTPS gateways.
     * Supports idempotent recovery when supplied a matching `recoveryNonce` for an interrupted call,
     * and blocks local & remote reuse once a key has been consumed.
     */
    public static Result activateOneTimeProject(
            Context ctx,
            String rawConnInput,
            String rawKey,
            String backendProjectId,
            String authToken,
            String deviceId,
            String recoveryNonce) {
        return activateOneTimeProject(
                ctx, rawConnInput, rawKey, backendProjectId, authToken, deviceId, recoveryNonce, null);
    }

    public static Result activateOneTimeProject(
            Context ctx,
            String rawConnInput,
            String rawKey,
            String backendProjectId,
            String authToken,
            String deviceId,
            String recoveryNonce,
            String expectedProjectName) {
        final SupabasePoolerConfig cfg;
        try {
            cfg = SupabasePoolerConfig.parse(rawConnInput, Api.isAllowLoopbackForTesting());
        } catch (IllegalArgumentException e) {
            return Result.fail(Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT",
                    new IOException(SupabasePoolerConfig.scrubSecrets(e.getMessage())));
        }
        return activateWithConfig(
                ctx, cfg, rawKey, backendProjectId, authToken, deviceId, recoveryNonce, expectedProjectName);
    }

    static Result activateWithConfig(
            Context ctx,
            SupabasePoolerConfig cfg,
            String rawKey,
            String backendProjectId,
            String authToken,
            String deviceId,
            String recoveryNonce) {
        return activateWithConfig(
                ctx, cfg, rawKey, backendProjectId, authToken, deviceId, recoveryNonce, null);
    }

    static Result activateWithConfig(
            Context ctx,
            SupabasePoolerConfig cfg,
            String rawKey,
            String backendProjectId,
            String authToken,
            String deviceId,
            String recoveryNonce,
            String expectedProjectName) {
        if (ctx != null) {
            Api.initAuthContext(ctx);
        }
        if (cfg == null) {
            return Result.fail(Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT", null);
        }

        if (cfg.requiresHttpsGateway || cfg.httpsBaseUrl.isEmpty()) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
        }

        String key = rawKey != null ? rawKey.trim() : "";
        boolean validFormat = cfg.isNexoraPlatform() ? isValidUniversalKey(key) : isValidReaderKey(key);
        if (!validFormat) {
            return Result.fail(Status.INVALID_KEY_FORMAT, 0, CODE_INVALID_KEY_FORMAT, null);
        }

        String effectiveAuthToken = authToken != null ? authToken.trim() : "";
        if (effectiveAuthToken.isEmpty() && cfg.isSupabase() && ctx != null) {
            effectiveAuthToken = SupabaseAuthManager.getEffectiveBearerToken(ctx, cfg.httpsBaseUrl);
        }

        String fingerprint = Projects.fingerprintReaderKey(key);
        boolean explicitRecovery = recoveryNonce != null && recoveryNonce.trim().length() >= 8;
        String storedPendingNonce = (ctx != null && !explicitRecovery)
                ? Projects.peekPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint)
                : "";
        boolean hasPendingRecovery = !storedPendingNonce.isEmpty();

        if (ctx != null && !explicitRecovery && !hasPendingRecovery
                && Projects.isReaderKeyLocallyConsumed(ctx, fingerprint)) {
            return Result.fail(Status.KEY_ALREADY_USED, 409, CODE_KEY_ALREADY_USED, null);
        }

        final String nonce;
        if (explicitRecovery) {
            nonce = recoveryNonce.trim();
        } else if (hasPendingRecovery) {
            nonce = storedPendingNonce;
        } else if (ctx != null) {
            nonce = Projects.getOrCreatePendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
        } else {
            nonce = UUID.randomUUID().toString();
        }

        String devId = (deviceId != null && !deviceId.trim().isEmpty())
                ? deviceId.trim()
                : ("dev-" + UUID.randomUUID().toString().substring(0, 12));

        if (cfg.isNexoraPlatform()) {
            return activateViaNexoraPlatform(ctx, cfg, key, fingerprint, effectiveAuthToken, devId, nonce, expectedProjectName);
        }
        if (cfg.isSupabase() && !BackendAuthorization.canConsumeSupabaseReaderKey(effectiveAuthToken)) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
        }
        if (!cfg.isSupabase() && !BackendAuthorization.canActivateReader(backendProjectId, effectiveAuthToken)) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
        }

        if (cfg.isSupabase()) {
            PreflightOutcome preflight = preflightSupabaseKey(ctx, cfg, key, fingerprint, effectiveAuthToken, devId, expectedProjectName);
            if (preflight.failure != null) {
                return preflight.failure;
            }
            if (!preflight.projectId.isEmpty()) {
                Result schemaErr = inspectAndInitSchemaBeforeConsume(
                        ctx, cfg, preflight.projectId, effectiveAuthToken, fingerprint, expectedProjectName);
                if (schemaErr != null) {
                    return schemaErr;
                }
            }
            return activateViaSupabaseRpc(ctx, cfg, key, fingerprint, effectiveAuthToken, devId, nonce, expectedProjectName, preflight.supported);
        }

        Result fb = verify(cfg.httpsBaseUrl, key, backendProjectId, effectiveAuthToken);
        if (!fb.isActivated()) {
            if (ctx != null && (fb.status == Status.KEY_ALREADY_USED
                    || fb.status == Status.KEY_DISABLED
                    || fb.status == Status.KEY_NOT_FOUND
                    || fb.status == Status.ACTIVATION_CONTRACT_BLOCKED)) {
                Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
            }
            return fb;
        }
        if (ctx != null) {
            Projects.recordConsumedReaderKey(ctx, fingerprint);
            Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
        }
        return Result.okOneTime(
                backendProjectId.trim(),
                "",
                "",
                "",
                "",
                "ACTIVE",
                "USED",
                cfg.type.wireName,
                0,
                effectiveAuthToken,
                cfg.httpsBaseUrl,
                cfg.canonicalInput,
                cfg.type,
                fingerprint,
                safePrefix(key),
                nonce,
                false,
                System.currentTimeMillis()
        );
    }

    /**
     * Activates a project directly against the NexOra Universal Key-Gen Platform API
     * (`POST {base}/api/v1/reader/activate`), obtaining `project_id`, `project_name`,
     * `installation_id`, and a single-issue encrypted `device_credential`.
     */
    private static Result activateViaNexoraPlatform(
            Context ctx,
            SupabasePoolerConfig cfg,
            String key,
            String fingerprint,
            String explicitAuthToken,
            String deviceId,
            String existingNonce,
            String expectedProjectName) {
        String nonce = (existingNonce != null && !existingNonce.trim().isEmpty())
                ? existingNonce.trim()
                : (ctx != null ? Projects.getOrCreatePendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint)
                : UUID.randomUUID().toString());
        String devId = (deviceId != null && !deviceId.trim().isEmpty())
                ? deviceId.trim()
                : ("dev-" + UUID.randomUUID().toString().substring(0, 12));

        String effectiveSupabaseUrl = cfg.targetSupabaseUrl;
        String resolvedSupaToken = explicitAuthToken != null ? explicitAuthToken.trim() : "";
        String resolvedProvider = cfg.type.wireName;

        if (!effectiveSupabaseUrl.isEmpty()) {
            try {
                SupabasePoolerConfig supaCfg = SupabasePoolerConfig.parse(
                        effectiveSupabaseUrl, Api.isAllowLoopbackForTesting());
                resolvedProvider = supaCfg.type.wireName;
                if (resolvedSupaToken.isEmpty() && supaCfg.isSupabase() && ctx != null) {
                    resolvedSupaToken = SupabaseAuthManager.getEffectiveBearerToken(ctx, supaCfg.httpsBaseUrl);
                }
            } catch (Exception ignored) { }
        } else if (ctx != null) {
            SupabaseAuthManager.Session s = SupabaseAuthManager.loadSession(ctx);
            if (s.isSignedIn() && !s.supabaseUrl.isEmpty()) {
                effectiveSupabaseUrl = s.supabaseUrl;
                resolvedProvider = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
                if (resolvedSupaToken.isEmpty()) {
                    resolvedSupaToken = s.accessToken;
                }
            }
        }
        String sentDatabaseUrl = !effectiveSupabaseUrl.isEmpty() ? effectiveSupabaseUrl : cfg.httpsBaseUrl;

        if (key.length() > 100) {
            return authenticateUniversalKeyForProjectActivation(
                    ctx, cfg, key, fingerprint, expectedProjectName, devId,
                    effectiveSupabaseUrl, resolvedSupaToken, resolvedProvider, nonce, null);
        }

        try {
            JSONObject resp = Api.activatePlatformReader(
                    cfg.httpsBaseUrl,
                    expectedProjectName != null ? expectedProjectName.trim() : "",
                    sentDatabaseUrl,
                    key,
                    devId
            );
            String st = optNullableString(resp, "status");
            String projectId = optNullableString(resp, "project_id");
            String projectName = optNullableString(resp, "project_name");
            String installationId = optNullableString(resp, "installation_id");
            String deviceCred = optNullableString(resp, "device_credential");
            if (projectId.isEmpty() || projectName.isEmpty() || deviceCred.isEmpty()
                    || (!st.isEmpty() && !"activated".equalsIgnoreCase(st) && !"ok".equalsIgnoreCase(st))) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 200, CODE_ACTIVATION_BLOCKED, null);
            }
            if (expectedProjectName != null && !expectedProjectName.trim().isEmpty()
                    && !projectNamesMatch(projectName, expectedProjectName)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.failWithProjectName(
                        Status.PROJECT_NAME_MISMATCH, 403, CODE_PROJECT_NAME_MISMATCH, projectName, null);
            }

            // Never infer key capabilities from key prefixes or fabricate missing metadata.
            // Older Key-Gen /reader/activate responses omit key metadata; keep it empty in that case.
            // The activate endpoint itself authorizes device access, so permission enforcement
            // applies only when the server returns an explicit permission list.
            String keyTypeId = optNullableString(resp, "key_type");
            if (keyTypeId.isEmpty()) keyTypeId = optNullableString(resp, "key_type_id");
            String keyTypeName = optNullableString(resp, "key_type_name");
            String keyPermissions = joinPermissions(resp.optJSONArray("permissions"));
            if (!keyPermissions.isEmpty() && !hasPermissionToken(keyPermissions, "device_access")) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.PERMISSION_DENIED, 403, CODE_PERMISSION_DENIED, null);
            }

            String serverKeyStatus = optNullableString(resp, "key_status");
            boolean isOneTime = isAuthoritativeOneTimeResult(resp, keyTypeId, serverKeyStatus);
            String resolvedKeyStatus = !serverKeyStatus.isEmpty()
                    ? serverKeyStatus.toUpperCase(Locale.US)
                    : (isOneTime ? "USED" : "ACTIVE");

            String readerId = optNullableString(resp, "reader_id");
            if (readerId.isEmpty()) readerId = installationId;
            String readerName = optNullableString(resp, "reader_name"); // NEVER fabricated
            String readerKeyId = optNullableString(resp, "reader_key_id");
            if (readerKeyId.isEmpty()) readerKeyId = optNullableString(resp, "key_id");
            String keyExpiresAt = optNullableString(resp, "expires_at");

            if (ctx != null) {
                if (isOneTime) {
                    Projects.recordConsumedReaderKey(ctx, fingerprint);
                }
                Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
            }
            String storedEndpoint = !effectiveSupabaseUrl.isEmpty() ? effectiveSupabaseUrl : cfg.httpsBaseUrl;
            return Result.okPlatform(
                    projectId,
                    projectName,
                    readerId,
                    readerName,
                    readerKeyId,
                    installationId,
                    deviceCred,
                    cfg.httpsBaseUrl,
                    keyTypeId,
                    keyTypeName,
                    keyPermissions,
                    keyExpiresAt,
                    "ACTIVE",
                    resolvedKeyStatus,
                    resolvedProvider,
                    resolvedSupaToken,
                    storedEndpoint,
                    cfg.canonicalInput,
                    cfg.type,
                    fingerprint,
                    safePrefix(key),
                    nonce,
                    System.currentTimeMillis()
            );
        } catch (HttpError he) {
            String errUpper = he.serverErrorCode != null
                    ? he.serverErrorCode.trim().toUpperCase(Locale.US) : "";
            if (he.code == 400 && "KEY_INVALID_STATE".equals(errUpper)) {
                return authenticateUniversalKeyForProjectActivation(
                        ctx, cfg, key, fingerprint, expectedProjectName, devId,
                        effectiveSupabaseUrl, resolvedSupaToken, resolvedProvider, nonce, he);
            }
            Result mapped = mapPlatformHttpError(he);
            if (ctx != null) {
                if (mapped.status == Status.KEY_ALREADY_USED) {
                    Projects.recordConsumedReaderKey(ctx, fingerprint);
                    Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                } else if (he.code >= 400 && he.code < 500 && he.code != 429) {
                    Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                }
            }
            return mapped;
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                    new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage())));
        } catch (Exception e) {
            return Result.fail(Status.NETWORK_ERROR, 0, "ACTIVATION_FAILED", null);
        }
    }

    /**
     * Authoritative one-time check using server-provided metadata only (never key prefixes).
     * Non-one-time / regenerable / multi-device keys stay ACTIVE and are not locked locally.
     */
    static boolean isAuthoritativeOneTimeResult(
            JSONObject obj, String resolvedKeyTypeId, String resolvedKeyStatus) {
        if (obj != null) {
            if (obj.has("one_time") && !obj.isNull("one_time")) {
                return obj.optBoolean("one_time");
            }
            JSONObject lifecycle = obj.optJSONObject("lifecycle");
            if (lifecycle != null) {
                if (lifecycle.has("can_regenerate") && lifecycle.optBoolean("can_regenerate", false)) {
                    return false;
                }
                if (lifecycle.has("one_time") && !lifecycle.isNull("one_time")) {
                    return lifecycle.optBoolean("one_time");
                }
            }
            JSONObject devicePolicy = obj.optJSONObject("device_policy");
            if (devicePolicy != null && devicePolicy.optInt("max_devices", 1) > 1) {
                return false;
            }
        }
        if ("ACTIVE".equalsIgnoreCase(resolvedKeyStatus) || "REUSABLE".equalsIgnoreCase(resolvedKeyStatus)) {
            return false;
        }
        if ("device".equalsIgnoreCase(resolvedKeyTypeId)) {
            return false;
        }
        return true;
    }

    private static Result authenticateUniversalKeyForProjectActivation(
            Context ctx,
            SupabasePoolerConfig cfg,
            String key,
            String fingerprint,
            String expectedProjectName,
            String devId,
            String effectiveSupabaseUrl,
            String resolvedSupaToken,
            String resolvedProvider,
            String nonce,
            HttpError activateHttpError) {
        try {
            String model = android.os.Build.MODEL != null ? android.os.Build.MODEL : "Android";
            JSONObject resp = Api.authenticateUniversalKey(
                    cfg.httpsBaseUrl, key, "device_access", "", devId, "NexOra-Reader", model, "android");
            if (!resp.optBoolean("authenticated", false)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 401, "INVALID_KEY", null);
            }
            JSONObject projObj = resp.optJSONObject("project");
            JSONObject keyObj = resp.optJSONObject("key");
            JSONObject devObj = resp.optJSONObject("device");
            if (projObj == null || keyObj == null) {
                return Result.fail(Status.NETWORK_ERROR, 200, "INVALID_AUTH_RESPONSE", null);
            }
            String projId = optNullableString(projObj, "id");
            String projName = optNullableString(projObj, "name");
            if (projId.isEmpty() || projName.isEmpty()) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 200, CODE_ACTIVATION_BLOCKED, null);
            }
            if (expectedProjectName != null && !expectedProjectName.trim().isEmpty()
                    && !projectNamesMatch(projName, expectedProjectName)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.failWithProjectName(
                        Status.PROJECT_NAME_MISMATCH, 403, CODE_PROJECT_NAME_MISMATCH, projName, null);
            }
            String keyId = optNullableString(keyObj, "id");
            String keyHint = optNullableString(keyObj, "hint");
            String keyTypeId = optNullableString(keyObj, "type");
            String keyTypeName = optNullableString(keyObj, "type_name");
            String keyPerms = joinPermissions(keyObj.optJSONArray("permissions"));
            String expiresAt = optNullableString(keyObj, "expires_at");
            String boundDeviceId = devObj != null ? optNullableString(devObj, "id") : "";

            if (keyTypeId.isEmpty()) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 200, "MISSING_KEY_TYPE", null);
            }
            if (!hasPermissionToken(keyPerms, "device_access")) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.PERMISSION_DENIED, 403, CODE_PERMISSION_DENIED, null);
            }
            if (ctx != null) {
                Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
            }
            String storedEndpoint = !effectiveSupabaseUrl.isEmpty() ? effectiveSupabaseUrl : cfg.httpsBaseUrl;
            return Result.okPlatform(
                    projId,
                    projName,
                    boundDeviceId,
                    "",
                    keyId,
                    boundDeviceId,
                    "",
                    cfg.httpsBaseUrl,
                    keyTypeId,
                    keyTypeName,
                    keyPerms,
                    expiresAt,
                    "ACTIVE",
                    "ACTIVE",
                    resolvedProvider,
                    resolvedSupaToken,
                    storedEndpoint,
                    cfg.canonicalInput,
                    cfg.type,
                    fingerprint,
                    !keyHint.isEmpty() ? keyHint : safePrefix(key),
                    nonce,
                    System.currentTimeMillis()
            );
        } catch (HttpError univHe) {
            if (univHe.code == 404 && activateHttpError != null) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return mapPlatformHttpError(activateHttpError);
            }
            Result mapped = mapPlatformHttpError(univHe);
            if (ctx != null && univHe.code >= 400 && univHe.code < 500 && univHe.code != 429) {
                Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
            }
            return mapped;
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                    new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage())));
        } catch (Exception e) {
            return Result.fail(Status.NETWORK_ERROR, 0, "ACTIVATION_FAILED", null);
        }
    }

    /**
     * Authenticates any of the 20+ built-in or custom Universal Keys against
     * `POST {base}/api/v1/access/authenticate`. Never infers capabilities from key prefixes;
     * enforces server-returned `key.type`, `key.type_name`, `key.permissions`, and device binding.
     */
    public static Result authenticateUniversalKey(
            Context ctx,
            String rawPlatformUrl,
            String rawKey,
            String requiredPermission,
            String optionalProjectId,
            String deviceId,
            String deviceName,
            String deviceModel) {
        if (ctx != null) {
            Api.initAuthContext(ctx);
        }
        final SupabasePoolerConfig cfg;
        try {
            cfg = SupabasePoolerConfig.parse(rawPlatformUrl, Api.isAllowLoopbackForTesting());
        } catch (IllegalArgumentException e) {
            return Result.fail(Status.INVALID_ENDPOINT, 0, "INVALID_ENDPOINT",
                    new IOException(SupabasePoolerConfig.scrubSecrets(e.getMessage())));
        }
        if (cfg.requiresHttpsGateway || cfg.httpsBaseUrl.isEmpty()) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
        }
        String key = rawKey != null ? rawKey.trim() : "";
        if (!UNIVERSAL_KEY_PATTERN.matcher(key).matches()) {
            return Result.fail(Status.INVALID_KEY_FORMAT, 0, CODE_INVALID_KEY_FORMAT, null);
        }
        String fingerprint = Projects.fingerprintReaderKey(key);
        try {
            JSONObject resp = Api.authenticateUniversalKey(
                    cfg.httpsBaseUrl, key, requiredPermission, optionalProjectId,
                    deviceId, deviceName, deviceModel, "android"
            );
            if (!resp.optBoolean("authenticated", false)) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 401, "INVALID_KEY", null);
            }
            JSONObject projObj = resp.optJSONObject("project");
            JSONObject keyObj = resp.optJSONObject("key");
            JSONObject devObj = resp.optJSONObject("device");
            if (projObj == null || keyObj == null) {
                return Result.fail(Status.NETWORK_ERROR, 200, "INVALID_AUTH_RESPONSE", null);
            }
            String projId = optNullableString(projObj, "id");
            String projName = optNullableString(projObj, "name");
            String keyId = optNullableString(keyObj, "id");
            String keyHint = optNullableString(keyObj, "hint");
            String keyTypeId = optNullableString(keyObj, "type");
            String keyTypeName = optNullableString(keyObj, "type_name");
            String keyPerms = joinPermissions(keyObj.optJSONArray("permissions"));
            String expiresAt = optNullableString(keyObj, "expires_at");
            String boundDeviceId = devObj != null ? optNullableString(devObj, "id") : "";

            if (keyTypeId.isEmpty()) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 200, "MISSING_KEY_TYPE", null);
            }
            if (requiredPermission != null && !requiredPermission.trim().isEmpty()
                    && !hasPermissionToken(keyPerms, requiredPermission.trim())) {
                return Result.fail(Status.PERMISSION_DENIED, 403, CODE_PERMISSION_DENIED, null);
            }

            return Result.okPlatform(
                    projId,
                    projName,
                    boundDeviceId,
                    "",
                    keyId,
                    boundDeviceId,
                    "",
                    cfg.httpsBaseUrl,
                    keyTypeId,
                    keyTypeName,
                    keyPerms,
                    expiresAt,
                    "ACTIVE",
                    "ACTIVE",
                    cfg.type.wireName,
                    "",
                    cfg.httpsBaseUrl,
                    cfg.canonicalInput,
                    cfg.type,
                    fingerprint,
                    !keyHint.isEmpty() ? keyHint : safePrefix(key),
                    "",
                    System.currentTimeMillis()
            );
        } catch (HttpError he) {
            return mapPlatformHttpError(he);
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                    new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage())));
        } catch (Exception e) {
            return Result.fail(Status.NETWORK_ERROR, 0, "AUTHENTICATION_FAILED", null);
        }
    }

    static Result mapPlatformHttpError(HttpError he) {
        String code = (he.serverErrorCode != null && !he.serverErrorCode.isEmpty())
                ? he.serverErrorCode : ("HTTP_" + he.code);
        String upper = code.toUpperCase(Locale.US);
        if ("INVALID_DATABASE_URL".equals(upper)) {
            return Result.fail(Status.INVALID_ENDPOINT, he.code, upper, he);
        }
        if ("DATABASE_URL_MISMATCH".equals(upper)) {
            return Result.fail(Status.DATABASE_URL_MISMATCH, he.code, upper, he);
        }
        if ("DEVICE_ID_REQUIRED".equals(upper)) {
            return Result.fail(Status.DEVICE_ID_REQUIRED, he.code, upper, he);
        }
        if ("KEY_NOT_FOUND".equals(upper)) {
            return Result.fail(Status.KEY_NOT_FOUND, he.code, upper, he);
        }
        if ("KEY_PROJECT_MISMATCH".equals(upper) || "PROJECT_MISMATCH".equals(upper)
                || "PROJECT_NAME_MISMATCH".equals(upper)) {
            return Result.fail(Status.PROJECT_NAME_MISMATCH, he.code, upper, he);
        }
        if ("READER_NAME_NOT_CONFIGURED".equals(upper)) {
            return Result.fail(Status.READER_NAME_NOT_CONFIGURED, he.code, upper, he);
        }
        if ("ACTIVE_INSTALLATION_EXISTS".equals(upper)) {
            return Result.fail(Status.ACTIVE_INSTALLATION_EXISTS, he.code, upper, he);
        }
        if ("KEY_ALREADY_USED".equals(upper) || "READER_KEY_ALREADY_USED".equals(upper)
                || (he.code == 409 && upper.contains("USED"))) {
            return Result.fail(Status.KEY_ALREADY_USED, he.code, upper, he);
        }
        if ("KEY_EXPIRED".equals(upper)) {
            return Result.fail(Status.KEY_EXPIRED, he.code, upper, he);
        }
        if ("KEY_REVOKED".equals(upper) || "KEY_DEACTIVATED".equals(upper)
                || "KEY_TYPE_INACTIVE".equals(upper) || "KEY_INACTIVE".equals(upper)
                || "KEY_INVALID_STATE".equals(upper)) {
            return Result.fail(Status.KEY_DISABLED, he.code, upper, he);
        }
        if ("PROJECT_ARCHIVED".equals(upper)) {
            return Result.fail(Status.PROJECT_ARCHIVED, he.code, upper, he);
        }
        if ("PROJECT_EXPIRED".equals(upper)) {
            return Result.fail(Status.PROJECT_EXPIRED, he.code, upper, he);
        }
        if ("PROJECT_NOT_FOUND".equals(upper) || "PROJECT_INACTIVE".equals(upper)) {
            return Result.fail(Status.PROJECT_INACTIVE, he.code, upper, he);
        }
        if ("PERMISSION_DENIED".equals(upper) || "ENDPOINT_PERMISSION_DENIED".equals(upper)) {
            return Result.fail(Status.PERMISSION_DENIED, he.code, upper, he);
        }
        if ("DEVICE_REVOKED".equals(upper)) {
            return Result.fail(Status.DEVICE_REVOKED, he.code, upper, he);
        }
        if ("DEVICE_LIMIT_REACHED".equals(upper)) {
            return Result.fail(Status.DEVICE_LIMIT_REACHED, he.code, upper, he);
        }
        if ("USAGE_LIMIT_REACHED".equals(upper)) {
            return Result.failWithRetry(Status.USAGE_LIMIT_REACHED, he.code, upper, he, he.retryAfterSeconds);
        }
        if ("RATE_LIMITED".equals(upper) || "KEY_RATE_LIMITED".equals(upper) || he.code == 429) {
            return Result.failWithRetry(Status.RATE_LIMITED, he.code, upper, he, he.retryAfterSeconds);
        }
        if ("SERVER_CONFIGURATION_ERROR".equals(upper) || he.code == 503) {
            return Result.fail(Status.SERVER_CONFIGURATION_ERROR, he.code, upper, he);
        }
        if ("INVALID_KEY".equals(upper) || "UNAUTHORIZED".equals(upper) || he.code == 401) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, he.code, upper, he);
        }
        if ("VALIDATION_ERROR".equals(upper) && he.detail != null) {
            if (he.detail.contains("\"supabase_url\"") || he.detail.contains("\"database_url\"")) {
                return Result.fail(Status.INVALID_ENDPOINT, he.code, upper, he);
            }
            if (he.detail.contains("\"project_name\"")) {
                return Result.fail(Status.PROJECT_NAME_MISMATCH, he.code, upper, he);
            }
            return Result.fail(Status.INVALID_KEY_FORMAT, he.code, upper, he);
        }
        if (he.code == 422) {
            return Result.fail(Status.INVALID_KEY_FORMAT, he.code, upper, he);
        }
        return Result.fail(Status.NETWORK_ERROR, he.code, upper, he);
    }

    static String joinPermissions(JSONArray arr) {
        if (arr == null || arr.length() == 0) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            String item = arr.optString(i, "").trim();
            if (item.isEmpty()) continue;
            if (sb.length() > 0) sb.append(",");
            sb.append(item);
        }
        return sb.toString();
    }

    static boolean hasPermissionToken(String csv, String expected) {
        if (csv == null || csv.trim().isEmpty() || expected == null || expected.trim().isEmpty()) return false;
        String target = expected.trim().toLowerCase(Locale.US);
        for (String token : csv.split(",")) {
            if (target.equals(token.trim().toLowerCase(Locale.US))) return true;
        }
        return false;
    }

    private static final class PreflightOutcome {
        final Result failure;
        final String projectId;
        final boolean supported;

        PreflightOutcome(Result failure, String projectId) {
            this(failure, projectId, true);
        }

        PreflightOutcome(Result failure, String projectId, boolean supported) {
            this.failure = failure;
            this.projectId = projectId != null ? projectId : "";
            this.supported = supported;
        }
    }

    /**
     * Read-only preflight RPC (`preflight_nexora_reader_key`) before consuming any one-time key.
     * Captures canonical `project_id` so schema inspection & safe init can run prior to consumption.
     */
    private static PreflightOutcome preflightSupabaseKey(
            Context ctx,
            SupabasePoolerConfig cfg,
            String key,
            String fingerprint,
            String authToken,
            String deviceId,
            String expectedProjectName) {
        try {
            JSONObject body = new JSONObject()
                    .put("p_reader_key", key.toUpperCase(Locale.US))
                    .put("p_device_id", deviceId);
            if (expectedProjectName != null && !expectedProjectName.trim().isEmpty()) {
                body.put("p_expected_project_name", expectedProjectName.trim());
            }
            String rawResp = Api.postSupabaseRpc(cfg.httpsBaseUrl, "preflight_nexora_reader_key", body, authToken, "");
            String trimmed = rawResp != null ? rawResp.trim() : "";
            if (!trimmed.startsWith("{")) {
                return invalidPreflight();
            }
            JSONObject obj = new JSONObject(trimmed);
            // Explicit capability check: an "ok" boolean is mandatory; {} or malformed responses
            // must never be treated as preflight success or as a legacy server.
            if (!obj.has("ok") || !(obj.get("ok") instanceof Boolean)) {
                return invalidPreflight();
            }
            if (obj.optBoolean("ok", false)) {
                String pid = optNullableString(obj, "project_id");
                String pname = optNullableString(obj, "project_name");
                String rname = optNullableString(obj, "reader_name");
                boolean hasSchemaVer = obj.has("schema_version") && !obj.isNull("schema_version");
                int schemaVer = obj.optInt("schema_version", -1);
                if (pid.isEmpty() || pname.isEmpty()) {
                    return invalidPreflight();
                }
                if (rname.isEmpty()) {
                    if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                    return new PreflightOutcome(
                            Result.failWithProjectName(Status.READER_NAME_NOT_CONFIGURED, 400,
                                    CODE_READER_NAME_NOT_CONFIGURED, pname, null),
                            "");
                }
                if (!hasSchemaVer || schemaVer < PREFLIGHT_SCHEMA_VERSION) {
                    return new PreflightOutcome(
                            Result.fail(Status.SCHEMA_VALIDATION_FAILED, 422, CODE_SCHEMA_INVALID,
                                    new IOException(CODE_SCHEMA_INVALID)),
                            "");
                }
                if (expectedProjectName != null && !expectedProjectName.trim().isEmpty()
                        && !projectNamesMatch(pname, expectedProjectName)) {
                    if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                    return new PreflightOutcome(
                            Result.failWithProjectName(Status.PROJECT_NAME_MISMATCH, 403,
                                    CODE_PROJECT_NAME_MISMATCH, pname, null),
                            "");
                }
                return new PreflightOutcome(null, pid);
            }
            String errCode = optNullableString(obj, "error_code");
            String canonicalName = optNullableString(obj, "project_name");
            if (CODE_PROJECT_NAME_MISMATCH.equals(errCode)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return new PreflightOutcome(
                        Result.failWithProjectName(Status.PROJECT_NAME_MISMATCH, 400, CODE_PROJECT_NAME_MISMATCH, canonicalName, null),
                        "");
            }
            if (CODE_READER_NAME_NOT_CONFIGURED.equals(errCode)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return new PreflightOutcome(
                        Result.failWithProjectName(Status.READER_NAME_NOT_CONFIGURED, 400, CODE_READER_NAME_NOT_CONFIGURED, canonicalName, null),
                        "");
            }
            if (CODE_KEY_ALREADY_USED.equals(errCode)) {
                if (ctx != null) {
                    Projects.recordConsumedReaderKey(ctx, fingerprint);
                    Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                }
                return new PreflightOutcome(Result.fail(Status.KEY_ALREADY_USED, 409, CODE_KEY_ALREADY_USED, null), "");
            }
            if (CODE_KEY_REVOKED.equals(errCode)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return new PreflightOutcome(Result.fail(Status.KEY_DISABLED, 403, CODE_KEY_REVOKED, null), "");
            }
            if (CODE_PROJECT_INACTIVE.equals(errCode)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return new PreflightOutcome(Result.fail(Status.PROJECT_INACTIVE, 403, CODE_PROJECT_INACTIVE, null), "");
            }
            if ("READER_KEY_NOT_FOUND".equals(errCode)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return new PreflightOutcome(Result.fail(Status.KEY_NOT_FOUND, 404, "KEY_NOT_FOUND", null), "");
            }
            if ("PERMISSION_DENIED".equals(errCode)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return new PreflightOutcome(Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 403, CODE_ACTIVATION_BLOCKED, null), "");
            }
            return new PreflightOutcome(
                    Result.fail(Status.NETWORK_ERROR, 400, !errCode.isEmpty() ? errCode : "PREFLIGHT_FAILED", null),
                    "");
        } catch (HttpError he) {
            // Backward compatibility: a real pre-0007 server does not define the preflight RPC
            // and PostgREST answers 404. This is the only case allowed to use the legacy 3-arg
            // consume path; malformed 200 responses fail closed above.
            if (he.code == 404) {
                return new PreflightOutcome(null, "", false);
            }
            if (he.code == 401 || he.code == 403) {
                return new PreflightOutcome(Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, he.code, CODE_ACTIVATION_BLOCKED, he), "");
            }
            return new PreflightOutcome(Result.fail(Status.NETWORK_ERROR, he.code, "HTTP_" + he.code, he), "");
        } catch (IOException ioe) {
            return new PreflightOutcome(
                    Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                            new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage()))),
                    "");
        } catch (Exception e) {
            return invalidPreflight();
        }
    }

    private static PreflightOutcome invalidPreflight() {
        return new PreflightOutcome(
                Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 200, "INVALID_PREFLIGHT_RESPONSE",
                        new IOException("INVALID_PREFLIGHT_RESPONSE")),
                "");
    }

    /**
     * Inspects and safely auto-initializes missing remote structures via `inspect_and_init_nexora_schema`
     * BEFORE consuming the one-time Reader Key (`consume_nexora_reader_key`).
     */
    private static Result inspectAndInitSchemaBeforeConsume(
            Context ctx,
            SupabasePoolerConfig cfg,
            String projectId,
            String authToken,
            String fingerprint,
            String expectedProjectName) {
        try {
            JSONObject body = new JSONObject()
                    .put("p_project_id", projectId)
                    .put("p_database_provider", cfg.type.wireName);
            String rawResp = Api.postSupabaseRpc(cfg.httpsBaseUrl, "inspect_and_init_nexora_schema", body, authToken, "");
            String trimmed = rawResp != null ? rawResp.trim() : "";
            if (!trimmed.startsWith("{")) {
                return schemaContractFailure(ctx, cfg, fingerprint, CODE_SCHEMA_INVALID);
            }
            JSONObject obj = new JSONObject(trimmed);
            if (!obj.has("ok") || !(obj.get("ok") instanceof Boolean)) {
                return schemaContractFailure(ctx, cfg, fingerprint, CODE_SCHEMA_INVALID);
            }
            if (obj.optBoolean("ok", false)) {
                boolean hasSchemaVer = obj.has("schema_version") && !obj.isNull("schema_version");
                int schemaVer = obj.optInt("schema_version", -1);
                JSONObject identity = obj.optJSONObject("identity");
                String idPid = identity != null ? optNullableString(identity, "project_id") : "";
                String idPname = identity != null ? optNullableString(identity, "project_name") : "";
                if (!hasSchemaVer || schemaVer < PREFLIGHT_SCHEMA_VERSION
                        || identity == null || idPid.isEmpty() || idPname.isEmpty()
                        || !idPid.equals(projectId)) {
                    return schemaContractFailure(ctx, cfg, fingerprint, CODE_SCHEMA_INVALID);
                }
                if (expectedProjectName != null && !expectedProjectName.trim().isEmpty()
                        && !projectNamesMatch(idPname, expectedProjectName)) {
                    if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                    return Result.failWithProjectName(
                            Status.PROJECT_NAME_MISMATCH, 422, CODE_PROJECT_NAME_MISMATCH, idPname, null);
                }
                return null;
            }
            String diag = Sync.summarizeSchemaDiagnostics(obj);
            return schemaContractFailure(ctx, cfg, fingerprint,
                    diag.isEmpty() ? CODE_SCHEMA_INVALID : CODE_SCHEMA_INVALID + ": " + diag);
        } catch (HttpError he) {
            if (he.code == 401 || he.code == 403) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, he.code, CODE_ACTIVATION_BLOCKED, he);
            }
            if (he.code == 404) {
                // The preflight RPC succeeded on this deployment, so the inspection RPC must
                // exist too; a 404 here means a broken/incomplete server capability set.
                return schemaContractFailure(ctx, cfg, fingerprint, CODE_SCHEMA_INVALID);
            }
            return Result.fail(Status.NETWORK_ERROR, he.code, "HTTP_" + he.code, he);
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                    new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage())));
        } catch (Exception e) {
            return schemaContractFailure(ctx, cfg, fingerprint, CODE_SCHEMA_INVALID);
        }
    }

    private static Result schemaContractFailure(Context ctx, SupabasePoolerConfig cfg, String fingerprint, String detail) {
        if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
        return Result.fail(Status.SCHEMA_VALIDATION_FAILED, 422, CODE_SCHEMA_INVALID,
                new IOException(detail));
    }

    private static Result activateViaSupabaseRpc(
            Context ctx,
            SupabasePoolerConfig cfg,
            String key,
            String fingerprint,
            String authToken,
            String deviceId,
            String nonce,
            String expectedProjectName,
            boolean preflightSupported) {
        try {
            JSONObject body = new JSONObject()
                    .put("p_reader_key", key.toUpperCase(Locale.US))
                    .put("p_device_id", deviceId)
                    .put("p_recovery_proof", nonce);
            // Only migration 0007+ (verified by a successful preflight RPC) accepts this 4th argument.
            // Pre-0007 deployments expose the 3-argument consume_nexora_reader_key RPC only.
            if (preflightSupported && expectedProjectName != null && !expectedProjectName.trim().isEmpty()) {
                body.put("p_expected_project_name", expectedProjectName.trim());
            }
            String rawResp = Api.postSupabaseRpc(cfg.httpsBaseUrl, "consume_nexora_reader_key", body, authToken, "");
            JSONObject row;
            String trimmed = rawResp != null ? rawResp.trim() : "";
            if (trimmed.startsWith("[")) {
                JSONArray arr = new JSONArray(trimmed);
                if (arr.length() == 0) {
                    if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                    return Result.fail(Status.KEY_NOT_FOUND, 404, "KEY_NOT_FOUND", null);
                }
                row = arr.getJSONObject(0);
            } else if (trimmed.startsWith("{")) {
                row = new JSONObject(trimmed);
            } else {
                return Result.fail(Status.NETWORK_ERROR, 200, "INVALID_RPC_RESPONSE", null);
            }

            if (!row.optBoolean("activated", false)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.KEY_DISABLED, 200, row.optString("status", "KEY_DISABLED"), null);
            }
            // The server has consumed (or recovered) the one-time key from here on. Record the
            // local consumed marker immediately, but keep the pending recovery nonce until the
            // response proves a complete canonical activation so a retry can recover the same key.
            if (ctx != null) Projects.recordConsumedReaderKey(ctx, fingerprint);

            String resolvedProjectId = optNullableString(row, "project_id");
            String projectName = optNullableString(row, "project_name");
            String readerId = optNullableString(row, "reader_id");
            // Explicitly NEVER fabricate readerName if null or omitted by external key generator
            String readerName = optNullableString(row, "reader_name");
            String readerKeyId = optNullableString(row, "reader_key_id");
            String activationStatus = optNullableString(row, "activation_status");
            String keyStatus = optNullableString(row, "key_status");
            String dbProvider = optNullableString(row, "database_provider");
            if (dbProvider.isEmpty()) dbProvider = cfg.type.wireName;
            boolean hasSchemaVer = row.has("schema_version") && !row.isNull("schema_version");
            int schemaVer = row.optInt("schema_version", -1);

            if (resolvedProjectId.isEmpty() || projectName.isEmpty()
                    || activationStatus.isEmpty() || keyStatus.isEmpty()) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 200, "INVALID_CONSUME_RESPONSE",
                        new IOException("INVALID_CONSUME_RESPONSE"));
            }
            if (expectedProjectName != null && !expectedProjectName.trim().isEmpty()
                    && !projectNamesMatch(projectName, expectedProjectName)) {
                // Deterministic identity mismatch: the key is already consumed server-side.
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.failWithProjectName(
                        Status.PROJECT_NAME_MISMATCH, 403, CODE_PROJECT_NAME_MISMATCH, projectName, null);
            }
            // Fail closed when the required capability/schema proof is missing. Never assume
            // schema_version 0 (or 6 on a 0007 deployment) is valid.
            int minSchema = preflightSupported ? PREFLIGHT_SCHEMA_VERSION : MIN_SCHEMA_VERSION;
            if (!hasSchemaVer || schemaVer < minSchema) {
                return Result.fail(Status.SCHEMA_VALIDATION_FAILED, 422, CODE_SCHEMA_INVALID,
                        new IOException(CODE_SCHEMA_INVALID));
            }
            if (preflightSupported && readerName.isEmpty()) {
                return Result.fail(Status.READER_NAME_NOT_CONFIGURED, 400, CODE_READER_NAME_NOT_CONFIGURED, null);
            }
            if (ctx != null) {
                Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
            }
            return Result.okOneTime(
                    resolvedProjectId,
                    projectName,
                    readerId,
                    readerName,
                    readerKeyId,
                    activationStatus,
                    keyStatus,
                    dbProvider,
                    schemaVer,
                    authToken,
                    cfg.httpsBaseUrl,
                    cfg.canonicalInput,
                    cfg.type,
                    fingerprint,
                    row.optString("key_prefix", safePrefix(key)),
                    nonce,
                    row.optBoolean("recovered", false),
                    System.currentTimeMillis()
            );
        } catch (HttpError he) {
            String detail = he.detail != null ? he.detail : "";
            if (detail.contains(CODE_PROJECT_NAME_MISMATCH)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.PROJECT_NAME_MISMATCH, he.code, CODE_PROJECT_NAME_MISMATCH, he);
            }
            if (detail.contains(CODE_READER_NAME_NOT_CONFIGURED)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.READER_NAME_NOT_CONFIGURED, he.code, CODE_READER_NAME_NOT_CONFIGURED, he);
            }
            if (detail.contains(CODE_KEY_ALREADY_USED) || he.code == 409) {
                if (ctx != null) {
                    Projects.recordConsumedReaderKey(ctx, fingerprint);
                    Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                }
                return Result.fail(Status.KEY_ALREADY_USED, he.code, CODE_KEY_ALREADY_USED, he);
            }
            if (detail.contains(CODE_KEY_REVOKED)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.KEY_DISABLED, he.code, CODE_KEY_REVOKED, he);
            }
            if (detail.contains(CODE_PROJECT_INACTIVE)) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.PROJECT_INACTIVE, he.code, CODE_PROJECT_INACTIVE, he);
            }
            if (detail.contains("READER_KEY_NOT_FOUND") || he.code == 404) {
                if (ctx != null) Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
                return Result.fail(Status.KEY_NOT_FOUND, he.code, "KEY_NOT_FOUND", he);
            }
            if (he.code == 401 || he.code == 403) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, he.code, CODE_ACTIVATION_BLOCKED, he);
            }
            return Result.fail(Status.NETWORK_ERROR, he.code, "HTTP_" + he.code, he);
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                    new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage())));
        } catch (Exception e) {
            return Result.fail(Status.NETWORK_ERROR, 0, "ACTIVATION_FAILED", null);
        }
    }
}
