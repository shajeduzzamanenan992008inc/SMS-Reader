package com.omega.nexora;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * REST / RPC client for Firebase Realtime Database and Supabase PostgREST RPC contracts.
 * Enforces HTTPS in production, scrubs any URL credentials in errors,
 * and gates all remote writes behind BackendAuthorization + PaymentPayload validation.
 */
public final class Api {
    private Api() {}

    private static final int MAX_RESPONSE_CHARS = 4 * 1024 * 1024;
    private static volatile boolean allowLoopbackForTesting = false;
    /** Strictly holds getApplicationContext() to avoid leaking Activity instances. */
    @android.annotation.SuppressLint("StaticFieldLeak")
    private static volatile Context authContext = null;

    static void setAllowLoopbackForTesting(boolean allow) {
        allowLoopbackForTesting = allow;
    }

    static boolean isAllowLoopbackForTesting() {
        return allowLoopbackForTesting;
    }

    public static void initAuthContext(Context ctx) {
        if (ctx != null) {
            authContext = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        }
    }

    static String validateEndpoint(String db) throws IOException {
        if (db == null) throw new IOException("Invalid database endpoint");
        String u = db.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.startsWith("https://") && u.length() >= 15 && !u.contains(" ")) {
            return u;
        }
        if (allowLoopbackForTesting
                && (u.startsWith("http://127.0.0.1:") || u.startsWith("http://localhost:"))) {
            return u;
        }
        throw new IOException("Non-HTTPS database endpoint rejected");
    }

    private static HttpURLConnection open(String db, String path, String method, String authToken) throws IOException {
        String base = validateEndpoint(db);
        String cleanPath = path.startsWith("/") ? path.substring(1) : path;
        StringBuilder fullUrl = new StringBuilder(base).append("/").append(cleanPath).append(".json");
        if (authToken != null && !authToken.isEmpty()) {
            fullUrl.append("?auth=").append(URLEncoder.encode(authToken, "UTF-8"));
        }
        HttpURLConnection c = (HttpURLConnection) new URL(fullUrl.toString()).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        return c;
    }

    /** GET a node. Returns raw JSON text ("null" if the node does not exist). */
    public static String get(String db, String path) throws IOException {
        return get(db, path, null);
    }

    public static String get(String db, String path, String authToken) throws IOException {
        HttpURLConnection c = open(db, path, "GET", authToken);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new HttpError(code);
            return readStream(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    /**
     * Firebase-first Project Add lookup matching the v1.2 reference contract:
     * `GET {databaseUrl}/readers/{readerKey}.json`.
     *
     * This method never decides authorization on its own. Firebase Realtime Database
     * security rules remain the only authority: a 401/403 response is thrown as
     * HttpError and mapped to a fail-closed permission error by the caller.
     */
    public static String getFirebaseReaderRecord(String dbUrl, String rawKey) throws IOException {
        String validatedUrl = validateEndpoint(dbUrl);
        String key = rawKey != null ? rawKey.trim() : "";
        if (!ReaderActivation.isValidReaderKey(key)) {
            throw new IOException(ReaderActivation.CODE_INVALID_KEY_FORMAT);
        }
        return get(validatedUrl, "readers/" + key, null);
    }

    /**
     * Legacy root `/readers/{key}` is permanently blocked by Firebase RTDB rules.
     * Always fails closed without performing an unauthenticated network request.
     */
    public static boolean isReaderActive(String db, String key) throws IOException {
        throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
    }

    /** Project-scoped, authenticated reader active check under `/projects/{projectId}/readers/{key}/active`. */
    public static boolean isReaderActive(String db, String backendProjectId, String key, String authToken)
            throws IOException {
        if (!BackendAuthorization.canActivateReader(backendProjectId, authToken)
                || !ReaderActivation.isValidReaderKey(key)) {
            throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
        }
        String path = "projects/" + backendProjectId.trim() + "/readers/" + key.trim() + "/active";
        return "true".equals(get(db, path, authToken.trim()));
    }

    /**
     * Legacy root `/readers/{key}/lastSeen` is permanently blocked by Firebase RTDB rules.
     * Always fails closed without performing an unauthenticated network request.
     */
    public static void sendHeartbeat(String db, String key, String formattedTime) throws IOException {
        throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
    }

    /** Project-scoped, authenticated heartbeat update under `/projects/{projectId}/readers/{key}/lastSeen`. */
    public static void sendHeartbeat(
            String db,
            String backendProjectId,
            String key,
            String formattedTime,
            String authToken) throws IOException {
        if (!BackendAuthorization.canActivateReader(backendProjectId, authToken)
                || !ReaderActivation.isValidReaderKey(key)) {
            throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
        }
        String path = "projects/" + backendProjectId.trim() + "/readers/" + key.trim() + "/lastSeen";
        put(db, path, JSONObject.quote(formattedTime != null ? formattedTime : ""), authToken.trim());
    }

    private static void write(HttpURLConnection c, String json) throws IOException {
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        try (OutputStream os = c.getOutputStream()) {
            os.write(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Write only if the node does not exist yet (atomic, via Firebase ETag "null_etag"). */
    public static void putIfAbsent(String db, String path, String json) throws IOException {
        putIfAbsent(db, path, json, null);
    }

    public static void putIfAbsent(String db, String path, String json, String authToken) throws IOException {
        HttpURLConnection c = open(db, path, "PUT", authToken);
        try {
            c.setRequestProperty("if-match", "null_etag");
            write(c, json);
            int code = c.getResponseCode();
            if (code != 200 && code != 412) throw new HttpError(code);
        } finally {
            c.disconnect();
        }
    }

    public static void put(String db, String path, String json) throws IOException {
        put(db, path, json, null);
    }

    public static void put(String db, String path, String json, String authToken) throws IOException {
        HttpURLConnection c = open(db, path, "PUT", authToken);
        try {
            write(c, json);
            int code = c.getResponseCode();
            if (code != 200) throw new HttpError(code);
        } finally {
            c.disconnect();
        }
    }

    /**
     * Authenticated Supabase PostgREST RPC POST call over HTTPS (or loopback in tests).
     * Never transmits raw database passwords or Postgres credentials; only scoped Bearer token.
     */
    public static String postSupabaseRpc(
            String baseHttpsUrl,
            String rpcName,
            JSONObject body,
            String bearerToken,
            String apiKeyHeader) throws IOException {
        return postSupabaseRpcInternal(baseHttpsUrl, rpcName, body, bearerToken, apiKeyHeader, true);
    }

    private static String postSupabaseRpcInternal(
            String baseHttpsUrl,
            String rpcName,
            JSONObject body,
            String bearerToken,
            String apiKeyHeader,
            boolean allowRefreshRetry) throws IOException {
        String base = validateEndpoint(baseHttpsUrl);
        if (rpcName == null || rpcName.trim().isEmpty() || rpcName.contains("/") || rpcName.contains("..")) {
            throw new IOException("Invalid Supabase RPC name");
        }
        String effectiveBearer = bearerToken != null ? bearerToken.trim() : "";
        Context ctx = authContext;
        if (effectiveBearer.isEmpty() && ctx != null) {
            effectiveBearer = SupabaseAuthManager.getEffectiveBearerToken(ctx, base);
        }
        if (effectiveBearer.isEmpty()) {
            throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
        }
        String resolvedApiKey = apiKeyHeader != null ? apiKeyHeader.trim() : "";
        if (resolvedApiKey.isEmpty() && ctx != null) {
            resolvedApiKey = SupabaseAuthManager.getPublishableKeyForEndpoint(ctx, base);
        }
        String url = base + "/rest/v1/rpc/" + rpcName.trim();
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        c.setRequestProperty("Authorization", "Bearer " + effectiveBearer);
        c.setRequestProperty("Accept", "application/json");
        if (!resolvedApiKey.isEmpty()) {
            c.setRequestProperty("apikey", resolvedApiKey);
        }
        try {
            write(c, body != null ? body.toString() : "{}");
            int code = c.getResponseCode();
            if (code == 401 && allowRefreshRetry && ctx != null) {
                SupabaseAuthManager.Session current = SupabaseAuthManager.loadSession(ctx);
                if (current.isSignedIn() && current.matchesEndpoint(base) && !current.refreshToken.isEmpty()) {
                    try {
                        SupabaseAuthManager.Session refreshed = SupabaseAuthManager.refreshSession(ctx);
                        if (refreshed.isSignedIn()) {
                            return postSupabaseRpcInternal(
                                    baseHttpsUrl, rpcName, body, refreshed.accessToken, resolvedApiKey, false);
                        }
                    } catch (Exception ignored) { }
                }
            }
            if (code < 200 || code >= 300) {
                String err = SupabasePoolerConfig.scrubSecrets(readStream(c.getErrorStream()));
                throw new HttpError(code, err, parseRetryAfter(c));
            }
            return readStream(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    private static int parseRetryAfter(HttpURLConnection c) {
        if (c == null) return 0;
        String raw = c.getHeaderField("Retry-After");
        if (raw == null) return 0;
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static JSONObject requestPlatformJson(
            String platformBaseUrl,
            String path,
            String method,
            JSONObject body,
            String bearerToken) throws IOException {
        String base = validateEndpoint(platformBaseUrl);
        String cleanPath = path.startsWith("/") ? path : ("/" + path);
        String url = base + cleanPath;
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        c.setRequestProperty("Accept", "application/json");
        if (bearerToken != null && !bearerToken.trim().isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + bearerToken.trim());
        }
        try {
            if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)) {
                write(c, body != null ? body.toString() : "{}");
            }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                String err = SupabasePoolerConfig.scrubSecrets(readStream(c.getErrorStream()));
                throw new HttpError(code, err, parseRetryAfter(c));
            }
            String raw = readStream(c.getInputStream());
            String trimmed = raw != null ? raw.trim() : "";
            return trimmed.startsWith("{") ? new JSONObject(trimmed) : new JSONObject();
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Platform response parse error: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        } finally {
            c.disconnect();
        }
    }

    /** Calls POST {platformBaseUrl}/api/v1/reader/activate on NexOra Key-Gen Platform. */
    public static JSONObject activatePlatformReader(
            String platformBaseUrl,
            String projectName,
            String supabaseUrl,
            String readerKey,
            String deviceId) throws IOException {
        if (readerKey == null || readerKey.trim().isEmpty()) {
            throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
        }
        try {
            JSONObject payload = new JSONObject()
                    .put("project_name", projectName != null ? projectName.trim() : "")
                    .put("supabase_url", supabaseUrl != null ? supabaseUrl.trim() : "")
                    .put("reader_key", readerKey.trim());
            if (deviceId != null && !deviceId.trim().isEmpty()) {
                payload.put("device_id", deviceId.trim());
            }
            return requestPlatformJson(platformBaseUrl, "/api/v1/reader/activate", "POST", payload, null);
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Platform activation error: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    /** Calls POST {platformBaseUrl}/api/v1/reader/heartbeat with Bearer device_credential. */
    public static JSONObject sendPlatformHeartbeat(
            String platformBaseUrl,
            String deviceCredential) throws IOException {
        if (deviceCredential == null || deviceCredential.trim().isEmpty()) {
            throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
        }
        return requestPlatformJson(platformBaseUrl, "/api/v1/reader/heartbeat", "POST", new JSONObject(), deviceCredential);
    }

    /** Calls GET {platformBaseUrl}/api/v1/reader/status with Bearer device_credential. */
    public static JSONObject checkPlatformStatus(
            String platformBaseUrl,
            String deviceCredential) throws IOException {
        if (deviceCredential == null || deviceCredential.trim().isEmpty()) {
            throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
        }
        return requestPlatformJson(platformBaseUrl, "/api/v1/reader/status", "GET", null, deviceCredential);
    }

    /**
     * Calls POST {platformBaseUrl}/api/v1/access/authenticate to verify any of the 20+ Universal Key types
     * against server-authoritative permissions and device policies (never prefix-inferred).
     */
    public static JSONObject authenticateUniversalKey(
            String platformBaseUrl,
            String rawKey,
            String permission,
            String optionalProjectId,
            String deviceId,
            String deviceName,
            String deviceModel,
            String platform) throws IOException {
        if (rawKey == null || rawKey.trim().isEmpty()) {
            throw new SecurityException(BackendAuthorization.CODE_ACTIVATION_BLOCKED);
        }
        try {
            JSONObject payload = new JSONObject()
                    .put("key", rawKey.trim())
                    .put("platform", platform != null && !platform.trim().isEmpty() ? platform.trim() : "android");
            if (permission != null && !permission.trim().isEmpty()) {
                payload.put("permission", permission.trim());
            }
            if (optionalProjectId != null && !optionalProjectId.trim().isEmpty()) {
                payload.put("project_id", optionalProjectId.trim());
            }
            if (deviceId != null && !deviceId.trim().isEmpty()) {
                payload.put("device_id", deviceId.trim());
            }
            if (deviceName != null && !deviceName.trim().isEmpty()) {
                payload.put("device_name", deviceName.trim());
            }
            if (deviceModel != null && !deviceModel.trim().isEmpty()) {
                payload.put("device_model", deviceModel.trim());
            }
            return requestPlatformJson(platformBaseUrl, "/api/v1/access/authenticate", "POST", payload, null);
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Universal key auth error: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    /**
     * Project-scoped payment upload strictly gated by BackendAuthorization and PaymentPayload.
     * Never writes to legacy `/sms_inbox/` and never permits unauthorized direct writes.
     */
    public static void putProjectScopedPayment(Project p, Sms s, String integritySeal) throws IOException {
        if (!BackendAuthorization.canUploadSms(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }
        if (s == null || !s.isAssignedTo(p.id)) {
            throw new SecurityException("Cross-project payment upload rejected");
        }
        try {
            JSONObject payload = PaymentPayload.buildProjectScoped(s, p.id, p.backendProjectId, integritySeal);
            PaymentPayload.assertNoForbiddenKeys(payload);
            String endpoint = p.resolvedHttpsEndpoint();
            String path = "projects/" + p.backendProjectId + "/payments/" + s.trx;
            putIfAbsent(endpoint, path, payload.toString(), p.authToken);
        } catch (IOException e) {
            throw e;
        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Payload contract validation failed");
        }
    }

    /**
     * Idempotent sanitized Supabase batch payment ingestion RPC (`/rest/v1/rpc/ingest_nexora_payments_batch`).
     * Never transmits raw Reader Key, Postgres password, or raw SMS body text.
     */
    public static JSONArray putProjectScopedBatchSupabase(
            Project p,
            List<Sms> batch,
            Map<String, String> integritySealsBySmsId,
            String deviceId) throws IOException {
        if (!BackendAuthorization.canUploadSms(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }
        if (batch == null || batch.isEmpty()) {
            return new JSONArray();
        }
        try {
            JSONArray records = new JSONArray();
            for (Sms s : batch) {
                if (s == null || !s.isAssignedTo(p.id)) {
                    throw new SecurityException("Cross-project batch upload rejected");
                }
                String seal = integritySealsBySmsId.get(s.id);
                JSONObject item = PaymentPayload.buildProjectScoped(s, p.id, p.backendProjectId, seal);
                item.put("idempotencyKey", s.idempotencyKey);
                item.put("category", s.scopeCategory != null && !s.scopeCategory.isEmpty()
                        ? s.scopeCategory : SmsRedactor.CAT_PAYMENT_CREDIT);
                if (p.readerId != null && !p.readerId.trim().isEmpty()) {
                    item.put("readerId", p.readerId.trim());
                }
                if (deviceId != null && !deviceId.isEmpty()) {
                    item.put("sourceDeviceId", deviceId);
                }
                PaymentPayload.assertNoForbiddenKeys(item);
                records.put(item);
            }
            JSONObject rpcBody = new JSONObject()
                    .put("p_project_id", p.backendProjectId)
                    .put("p_records", records);
            String raw = postSupabaseRpc(
                    p.resolvedHttpsEndpoint(),
                    "ingest_nexora_payments_batch",
                    rpcBody,
                    p.authToken,
                    ""
            );
            return raw != null && raw.trim().startsWith("[") ? new JSONArray(raw.trim()) : new JSONArray();
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Supabase batch sync failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    /** Calls non-destructive `inspect_and_init_nexora_schema` RPC and returns canonical JSON status + identity. */
    public static JSONObject inspectSupabaseSchema(Project p) throws IOException {
        if (!BackendAuthorization.canVerifyOrManageSupabaseProject(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }
        try {
            JSONObject body = new JSONObject()
                    .put("p_project_id", p.backendProjectId)
                    .put("p_database_provider", p.connectionType != null ? p.connectionType : "");
            String raw = postSupabaseRpc(
                    p.resolvedHttpsEndpoint(),
                    "inspect_and_init_nexora_schema",
                    body,
                    p.authToken,
                    ""
            );
            String trimmed = raw != null ? raw.trim() : "";
            return trimmed.startsWith("{") ? new JSONObject(trimmed) : new JSONObject();
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Schema validation failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    public static JSONObject verifySupabaseIdentity(Project p) throws IOException {
        if (!BackendAuthorization.canVerifyOrManageSupabaseProject(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }
        try {
            JSONObject body = new JSONObject().put("p_project_id", p.backendProjectId);
            String raw = postSupabaseRpc(
                    p.resolvedHttpsEndpoint(),
                    "verify_nexora_project_identity",
                    body,
                    p.authToken,
                    ""
            );
            String trimmed = raw != null ? raw.trim() : "";
            return trimmed.startsWith("{") ? new JSONObject(trimmed) : new JSONObject();
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Identity verification failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    public static JSONObject renameSupabaseProject(Project p, String newName) throws IOException {
        if (!BackendAuthorization.canVerifyOrManageSupabaseProject(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }
        try {
            JSONObject body = new JSONObject()
                    .put("p_project_id", p.backendProjectId)
                    .put("p_new_name", newName != null ? newName.trim() : "");
            String raw = postSupabaseRpc(
                    p.resolvedHttpsEndpoint(),
                    "rename_nexora_project",
                    body,
                    p.authToken,
                    ""
            );
            String trimmed = raw != null ? raw.trim() : "";
            return trimmed.startsWith("{") ? new JSONObject(trimmed) : new JSONObject();
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Project rename failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    public static JSONObject updateSupabasePaymentMetadata(Project p, String trx, JSONObject patch) throws IOException {
        if (!BackendAuthorization.canUploadSms(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }
        PaymentPayload.assertNoForbiddenKeys(patch);
        try {
            JSONObject body = new JSONObject()
                    .put("p_project_id", p.backendProjectId)
                    .put("p_trx", trx != null ? trx.trim() : "")
                    .put("p_patch", patch != null ? patch : new JSONObject());
            String raw = postSupabaseRpc(
                    p.resolvedHttpsEndpoint(),
                    "update_nexora_payment_metadata",
                    body,
                    p.authToken,
                    ""
            );
            String trimmed = raw != null ? raw.trim() : "";
            return trimmed.startsWith("{") ? new JSONObject(trimmed) : new JSONObject();
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Remote metadata update failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    public static JSONObject deleteSupabasePaymentRemote(Project p, String trx) throws IOException {
        if (!BackendAuthorization.canUploadSms(p)) {
            throw new SecurityException(BackendAuthorization.CODE_BLOCKED);
        }
        try {
            JSONObject body = new JSONObject()
                    .put("p_project_id", p.backendProjectId)
                    .put("p_trx", trx != null ? trx.trim() : "");
            String raw = postSupabaseRpc(
                    p.resolvedHttpsEndpoint(),
                    "delete_nexora_payment_remote",
                    body,
                    p.authToken,
                    ""
            );
            String trimmed = raw != null ? raw.trim() : "";
            return trimmed.startsWith("{") ? new JSONObject(trimmed) : new JSONObject();
        } catch (IOException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Remote payment deletion failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    private static String readStream(InputStream in) throws IOException {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        char[] buf = new char[4096];
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            int n;
            while ((n = r.read(buf)) != -1) {
                if (sb.length() + n > MAX_RESPONSE_CHARS) {
                    throw new IOException("HTTP response exceeded maximum safe size limit");
                }
                sb.append(buf, 0, n);
            }
        }
        return sb.toString().trim();
    }
}
