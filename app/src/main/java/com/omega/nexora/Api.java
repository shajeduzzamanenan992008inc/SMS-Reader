package com.omega.nexora;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * REST client for Firebase Realtime Database contracts.
 * Enforces HTTPS in production, sanitizes error messages against credential leakage,
 * and gates payment writes behind BackendAuthorization + PaymentPayload validation.
 */
public final class Api {
    private Api() {}

    private static volatile boolean allowLoopbackForTesting = false;

    static void setAllowLoopbackForTesting(boolean allow) {
        allowLoopbackForTesting = allow;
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
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            return sb.toString().trim();
        } finally {
            c.disconnect();
        }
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
            String path = "projects/" + p.backendProjectId + "/payments/" + s.trx;
            putIfAbsent(p.dbUrl, path, payload.toString(), p.authToken);
        } catch (IOException e) {
            throw e;
        } catch (SecurityException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Payload contract validation failed");
        }
    }
}
