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
    public static final String CODE_SCHEMA_INVALID = BackendAuthorization.CODE_SCHEMA_INVALID;

    private static final Pattern READER_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{4,64}$");

    public enum Status {
        ACTIVATED,
        KEY_NOT_FOUND,
        KEY_DISABLED,
        KEY_ALREADY_USED,
        PROJECT_INACTIVE,
        PROJECT_NAME_MISMATCH,
        READER_NAME_NOT_CONFIGURED,
        SCHEMA_VALIDATION_FAILED,
        INVALID_ENDPOINT,
        INVALID_KEY_FORMAT,
        ACTIVATION_CONTRACT_BLOCKED,
        NETWORK_ERROR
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
            this.status = status;
            this.httpCode = httpCode;
            this.errorCode = errorCode;
            this.ioError = ioError;
            this.backendProjectId = backendProjectId != null ? backendProjectId : "";
            this.backendProjectName = backendProjectName != null ? backendProjectName : "";
            this.readerId = readerId != null ? readerId : "";
            this.readerName = readerName != null ? readerName : "";
            this.readerKeyId = readerKeyId != null ? readerKeyId : "";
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
        }

        public boolean isActivated() {
            return status == Status.ACTIVATED;
        }

        static Result ok() {
            return new Result(Status.ACTIVATED, 200, "", null,
                    "", "", "", "", "", "ACTIVE", "USED", "", 0,
                    "", "", "", SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY,
                    "", "", "", false, System.currentTimeMillis());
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
                    activationStatus, keyStatus, databaseProvider, schemaVersion,
                    authToken, effectiveHttpsUrl, canonicalInput,
                    connectionType, keyFingerprint, keyPrefix, activationNonce, recovered, consumedAt
            );
        }

        static Result fail(Status status, int httpCode, String errorCode, IOException ioError) {
            return failWithProjectName(status, httpCode, errorCode, "", ioError);
        }

        static Result failWithProjectName(
                Status status, int httpCode, String errorCode, String canonicalProjectName, IOException ioError) {
            return new Result(status, httpCode, errorCode != null ? errorCode : "", ioError,
                    "", canonicalProjectName != null ? canonicalProjectName : "", "", "", "", "INACTIVE", "UNKNOWN", "", 0,
                    "", "", "", SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY,
                    "", "", "", false, 0L);
        }
    }

    public static boolean isValidReaderKey(String key) {
        if (key == null) return false;
        return READER_KEY_PATTERN.matcher(key.trim()).matches();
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
        if (!isValidReaderKey(key)) {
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

        if (cfg.isSupabase() && !BackendAuthorization.canConsumeSupabaseReaderKey(effectiveAuthToken)) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
        }
        if (!cfg.isSupabase() && !BackendAuthorization.canActivateReader(backendProjectId, effectiveAuthToken)) {
            return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 0, CODE_ACTIVATION_BLOCKED, null);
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

        if (cfg.isSupabase()) {
            PreflightOutcome preflight = preflightSupabaseKey(ctx, cfg, key, fingerprint, effectiveAuthToken, devId, expectedProjectName);
            if (preflight.failure != null) {
                return preflight.failure;
            }
            if (!preflight.projectId.isEmpty()) {
                Result schemaErr = inspectAndInitSchemaBeforeConsume(ctx, cfg, preflight.projectId, effectiveAuthToken, fingerprint);
                if (schemaErr != null) {
                    return schemaErr;
                }
            }
            return activateViaSupabaseRpc(ctx, cfg, key, fingerprint, effectiveAuthToken, devId, nonce, expectedProjectName);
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

    private static final class PreflightOutcome {
        final Result failure;
        final String projectId;

        PreflightOutcome(Result failure, String projectId) {
            this.failure = failure;
            this.projectId = projectId != null ? projectId : "";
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
                return new PreflightOutcome(null, "");
            }
            JSONObject obj = new JSONObject(trimmed);
            if (obj.optBoolean("ok", true)) {
                return new PreflightOutcome(null, optNullableString(obj, "project_id"));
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
            // Backward compatibility: pre-0007 servers or minimal mocks that do not expose preflight RPC return 404.
            if (he.code == 404) {
                return new PreflightOutcome(null, "");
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
            return new PreflightOutcome(null, "");
        }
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
            String fingerprint) {
        try {
            JSONObject body = new JSONObject()
                    .put("p_project_id", projectId)
                    .put("p_database_provider", cfg.type.wireName);
            String rawResp = Api.postSupabaseRpc(cfg.httpsBaseUrl, "inspect_and_init_nexora_schema", body, authToken, "");
            String trimmed = rawResp != null ? rawResp.trim() : "";
            if (!trimmed.startsWith("{")) {
                return null;
            }
            JSONObject obj = new JSONObject(trimmed);
            if (obj.optBoolean("ok", true)) {
                return null;
            }
            if (ctx != null) {
                Projects.clearPendingActivationNonce(ctx, cfg.httpsBaseUrl, fingerprint);
            }
            String diag = Sync.summarizeSchemaDiagnostics(obj);
            return Result.fail(
                    Status.SCHEMA_VALIDATION_FAILED,
                    422,
                    CODE_SCHEMA_INVALID,
                    new IOException(diag.isEmpty() ? CODE_SCHEMA_INVALID : diag)
            );
        } catch (HttpError he) {
            if (he.code == 404) {
                return null;
            }
            if (he.code == 401 || he.code == 403) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, he.code, CODE_ACTIVATION_BLOCKED, he);
            }
            return Result.fail(Status.NETWORK_ERROR, he.code, "HTTP_" + he.code, he);
        } catch (IOException ioe) {
            return Result.fail(Status.NETWORK_ERROR, 0, "NETWORK_ERROR",
                    new IOException(SupabasePoolerConfig.scrubSecrets(ioe.getMessage())));
        } catch (Exception e) {
            return Result.fail(Status.SCHEMA_VALIDATION_FAILED, 422, CODE_SCHEMA_INVALID, null);
        }
    }

    private static Result activateViaSupabaseRpc(
            Context ctx,
            SupabasePoolerConfig cfg,
            String key,
            String fingerprint,
            String authToken,
            String deviceId,
            String nonce,
            String expectedProjectName) {
        try {
            JSONObject body = new JSONObject()
                    .put("p_reader_key", key.toUpperCase(Locale.US))
                    .put("p_device_id", deviceId)
                    .put("p_recovery_proof", nonce);
            if (expectedProjectName != null && !expectedProjectName.trim().isEmpty()) {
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
            String resolvedProjectId = optNullableString(row, "project_id");
            if (resolvedProjectId.isEmpty()) {
                return Result.fail(Status.ACTIVATION_CONTRACT_BLOCKED, 200, CODE_ACTIVATION_BLOCKED, null);
            }

            String projectName = optNullableString(row, "project_name");
            String readerId = optNullableString(row, "reader_id");
            // Explicitly NEVER fabricate readerName if null or omitted by external key generator
            String readerName = optNullableString(row, "reader_name");
            String readerKeyId = optNullableString(row, "reader_key_id");
            String activationStatus = optNullableString(row, "activation_status");
            if (activationStatus.isEmpty()) activationStatus = "ACTIVE";
            String keyStatus = optNullableString(row, "key_status");
            if (keyStatus.isEmpty()) keyStatus = optNullableString(row, "status");
            String dbProvider = optNullableString(row, "database_provider");
            if (dbProvider.isEmpty()) dbProvider = cfg.type.wireName;
            int schemaVer = row.optInt("schema_version", 6);

            if (ctx != null) {
                Projects.recordConsumedReaderKey(ctx, fingerprint);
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
