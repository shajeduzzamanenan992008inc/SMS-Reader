package com.omega.nexora;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Locale;

/**
 * Manages authenticated Supabase user sessions (email/password sign-in, sign-up,
 * refresh token rotation, and sign-out) stored encrypted at rest inside an
 * Android Keystore AES-256-GCM vault (`nexora_auth_session.enc`).
 */
public final class SupabaseAuthManager {
    private SupabaseAuthManager() {}

    private static final String AUTH_FILE = "nexora_auth_session.enc";
    private static final String KEY_ALIAS = "nexora_auth_session_aes_v1";
    private static final byte[] AUTH_AAD = "nexora:auth_session:v1".getBytes(StandardCharsets.UTF_8);
    private static final long EXPIRY_SKEW_MS = 30_000L;

    private static CryptoEngine cryptoEngine = new AndroidKeyStoreCipher(KEY_ALIAS);
    private static Session cachedSession = null;

    public static final class Session {
        public final String supabaseUrl;
        public final String publishableKey;
        public final String accessToken;
        public final String refreshToken;
        public final long expiresAtMs;
        public final String userId;
        public final String email;

        public Session(
                String supabaseUrl,
                String publishableKey,
                String accessToken,
                String refreshToken,
                long expiresAtMs,
                String userId,
                String email) {
            this.supabaseUrl = supabaseUrl != null ? normalizeUrl(supabaseUrl) : "";
            this.publishableKey = publishableKey != null ? publishableKey.trim() : "";
            this.accessToken = accessToken != null ? accessToken.trim() : "";
            this.refreshToken = refreshToken != null ? refreshToken.trim() : "";
            this.expiresAtMs = expiresAtMs;
            this.userId = userId != null ? userId.trim() : "";
            this.email = email != null ? email.trim() : "";
        }

        public static Session empty() {
            return new Session("", "", "", "", 0L, "", "");
        }

        public boolean isSignedIn() {
            return !supabaseUrl.isEmpty() && !accessToken.isEmpty();
        }

        public boolean isExpiredSoon(long skewMs) {
            return expiresAtMs > 0L && (System.currentTimeMillis() + Math.max(0L, skewMs) >= expiresAtMs);
        }

        public boolean matchesEndpoint(String endpointUrl) {
            if (supabaseUrl.isEmpty() || endpointUrl == null || endpointUrl.trim().isEmpty()) {
                return false;
            }
            return supabaseUrl.equalsIgnoreCase(normalizeUrl(endpointUrl));
        }

        public String maskedEmail() {
            if (email.isEmpty()) return "";
            int at = email.indexOf('@');
            if (at <= 1) return email;
            return email.charAt(0) + "***" + email.substring(at);
        }

        JSONObject toJson() throws Exception {
            return new JSONObject()
                    .put("supabaseUrl", supabaseUrl)
                    .put("publishableKey", publishableKey)
                    .put("accessToken", accessToken)
                    .put("refreshToken", refreshToken)
                    .put("expiresAtMs", expiresAtMs)
                    .put("userId", userId)
                    .put("email", email);
        }

        static Session fromJson(JSONObject o) {
            if (o == null) return empty();
            return new Session(
                    o.optString("supabaseUrl", ""),
                    o.optString("publishableKey", ""),
                    o.optString("accessToken", ""),
                    o.optString("refreshToken", ""),
                    o.optLong("expiresAtMs", 0L),
                    o.optString("userId", ""),
                    o.optString("email", "")
            );
        }
    }

    public static final class AuthResult {
        public final Session session;
        public final boolean confirmationPending;
        public final String email;

        public AuthResult(Session session, boolean confirmationPending, String email) {
            this.session = session != null ? session : Session.empty();
            this.confirmationPending = confirmationPending;
            this.email = email != null ? email : "";
        }
    }

    static synchronized void setCryptoEngineForTesting(CryptoEngine engine) {
        cryptoEngine = engine != null ? engine : new AndroidKeyStoreCipher(KEY_ALIAS);
        cachedSession = null;
    }

    static synchronized void resetCacheForTesting() {
        cachedSession = null;
    }

    static String normalizeUrl(String rawUrl) {
        if (rawUrl == null) return "";
        String u = rawUrl.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public static synchronized Session loadSession(Context ctx) {
        if (cachedSession != null) return cachedSession;
        if (ctx == null) return Session.empty();
        Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        File file = new File(appCtx.getFilesDir(), AUTH_FILE);
        if (!file.exists()) {
            cachedSession = Session.empty();
            return cachedSession;
        }
        try {
            byte[] enc = readAllBytes(file);
            byte[] plain = cryptoEngine.decrypt(enc, AUTH_AAD);
            Session parsed = Session.fromJson(new JSONObject(new String(plain, StandardCharsets.UTF_8)));
            cachedSession = parsed;
            return parsed;
        } catch (Exception e) {
            cachedSession = Session.empty();
            return cachedSession;
        }
    }

    public static synchronized void saveSession(Context ctx, Session session) throws IOException {
        if (ctx == null || session == null) return;
        Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        File dst = new File(appCtx.getFilesDir(), AUTH_FILE);
        File tmp = new File(appCtx.getFilesDir(), AUTH_FILE + ".tmp");
        try {
            byte[] plain = session.toJson().toString().getBytes(StandardCharsets.UTF_8);
            byte[] enc = cryptoEngine.encrypt(plain, AUTH_AAD);
            try (FileOutputStream os = new FileOutputStream(tmp)) {
                os.write(enc);
                os.getFD().sync();
            }
            if (!tmp.renameTo(dst)) {
                if (dst.exists() && !dst.delete()) {
                    throw new IOException("Unable to replace encrypted auth session file");
                }
                if (!tmp.renameTo(dst)) {
                    throw new IOException("Atomic auth session write failed");
                }
            }
            cachedSession = session;
        } catch (GeneralSecurityException e) {
            throw new IOException("Keystore encryption failed for auth session");
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Auth session serialization failed");
        }
    }

    public static synchronized void clearSession(Context ctx) {
        cachedSession = Session.empty();
        if (ctx == null) return;
        Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        File dst = new File(appCtx.getFilesDir(), AUTH_FILE);
        File tmp = new File(appCtx.getFilesDir(), AUTH_FILE + ".tmp");
        if (dst.exists()) dst.delete();
        if (tmp.exists()) tmp.delete();
    }

    public static Session signInWithPassword(
            Context ctx,
            String supabaseUrl,
            String publishableKey,
            String email,
            String password) throws IOException {
        String base = Api.validateEndpoint(supabaseUrl);
        String cleanKey = publishableKey != null ? publishableKey.trim() : "";
        String cleanEmail = email != null ? email.trim() : "";
        String cleanPass = password != null ? password : "";
        if (cleanKey.isEmpty() || cleanEmail.isEmpty() || cleanPass.isEmpty()) {
            throw new IOException("Supabase URL, publishable key, email, and password are required");
        }
        try {
            JSONObject body = new JSONObject()
                    .put("email", cleanEmail)
                    .put("password", cleanPass);
            JSONObject res = postAuthJson(
                    base + "/auth/v1/token?grant_type=password",
                    cleanKey,
                    null,
                    body
            );
            Session session = parseTokenResponse(base, cleanKey, cleanEmail, res);
            if (!session.isSignedIn()) {
                throw new IOException("Auth response omitted access_token");
            }
            saveSession(ctx, session);
            Projects.refreshSupabaseBearerToken(ctx, base, session.accessToken);
            return session;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Supabase sign-in failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    public static AuthResult signUpWithEmail(
            Context ctx,
            String supabaseUrl,
            String publishableKey,
            String email,
            String password) throws IOException {
        String base = Api.validateEndpoint(supabaseUrl);
        String cleanKey = publishableKey != null ? publishableKey.trim() : "";
        String cleanEmail = email != null ? email.trim() : "";
        String cleanPass = password != null ? password : "";
        if (cleanKey.isEmpty() || cleanEmail.isEmpty() || cleanPass.length() < 6) {
            throw new IOException("Valid Supabase credentials and password (min 6 chars) required");
        }
        try {
            JSONObject body = new JSONObject()
                    .put("email", cleanEmail)
                    .put("password", cleanPass);
            JSONObject res = postAuthJson(base + "/auth/v1/signup", cleanKey, null, body);
            Session session = parseTokenResponse(base, cleanKey, cleanEmail, res);
            if (session.isSignedIn()) {
                saveSession(ctx, session);
                Projects.refreshSupabaseBearerToken(ctx, base, session.accessToken);
                return new AuthResult(session, false, session.email);
            }
            return new AuthResult(Session.empty(), true, cleanEmail);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Supabase sign-up failed: " + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    public static synchronized Session refreshSession(Context ctx) throws IOException {
        Session current = loadSession(ctx);
        if (current.supabaseUrl.isEmpty() || current.refreshToken.isEmpty()) {
            throw new IOException("No active Supabase refresh token");
        }
        String base = Api.validateEndpoint(current.supabaseUrl);
        try {
            JSONObject body = new JSONObject().put("refresh_token", current.refreshToken);
            JSONObject res = postAuthJson(
                    base + "/auth/v1/token?grant_type=refresh_token",
                    current.publishableKey,
                    null,
                    body
            );
            Session next = parseTokenResponse(base, current.publishableKey, current.email, res);
            if (!next.isSignedIn()) {
                throw new IOException("Refreshed session omitted access_token");
            }
            saveSession(ctx, next);
            Projects.refreshSupabaseBearerToken(ctx, base, next.accessToken);
            return next;
        } catch (HttpError he) {
            if (he.code == 400 || he.code == 401 || he.code == 403) {
                clearSession(ctx);
            }
            throw he;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Supabase session refresh failed: "
                    + SupabasePoolerConfig.scrubSecrets(e.getMessage()));
        }
    }

    public static void signOut(Context ctx) {
        Session current = loadSession(ctx);
        if (current.isSignedIn() && !current.publishableKey.isEmpty()) {
            try {
                String base = Api.validateEndpoint(current.supabaseUrl);
                postAuthJson(base + "/auth/v1/logout", current.publishableKey, current.accessToken, new JSONObject());
            } catch (Exception ignored) { }
        }
        clearSession(ctx);
    }

    public static String getEffectiveBearerToken(Context ctx, String endpointUrl) {
        Session current = loadSession(ctx);
        if (!current.isSignedIn() || !current.matchesEndpoint(endpointUrl)) {
            return "";
        }
        if (current.isExpiredSoon(EXPIRY_SKEW_MS) && !current.refreshToken.isEmpty()) {
            try {
                return refreshSession(ctx).accessToken;
            } catch (Exception ignored) {
                return "";
            }
        }
        return current.accessToken;
    }

    public static String getPublishableKeyForEndpoint(Context ctx, String endpointUrl) {
        Session current = loadSession(ctx);
        if (current.publishableKey.isEmpty()) return "";
        if (endpointUrl == null || endpointUrl.trim().isEmpty()) return "";
        return current.matchesEndpoint(endpointUrl) ? current.publishableKey : "";
    }

    private static Session parseTokenResponse(
            String baseUrl, String publishableKey, String fallbackEmail, JSONObject res) {
        String access = res.optString("access_token", "");
        String refresh = res.optString("refresh_token", "");
        long expiresAtSec = res.optLong("expires_at", 0L);
        long expiresInSec = res.optLong("expires_in", 0L);
        long expiresAtMs;
        if (expiresAtSec > 0L) {
            if (expiresAtSec <= (Long.MAX_VALUE / 1000L)) {
                expiresAtMs = expiresAtSec * 1000L;
            } else {
                expiresAtMs = 0L;
            }
        } else if (expiresInSec > 0L) {
            long nowMs = System.currentTimeMillis();
            if (expiresInSec <= (Long.MAX_VALUE / 1000L)) {
                long ttlMs = expiresInSec * 1000L;
                if (ttlMs <= (Long.MAX_VALUE - nowMs)) {
                    expiresAtMs = nowMs + ttlMs;
                } else {
                    expiresAtMs = 0L;
                }
            } else {
                expiresAtMs = 0L;
            }
        } else {
            expiresAtMs = 0L;
        }
        JSONObject userObj = res.optJSONObject("user");
        String userId = userObj != null ? userObj.optString("id", "") : res.optString("user_id", "");
        String email = userObj != null ? userObj.optString("email", fallbackEmail) : res.optString("email", fallbackEmail);
        return new Session(baseUrl, publishableKey, access, refresh, expiresAtMs, userId, email);
    }

    private static JSONObject postAuthJson(
            String targetUrl,
            String publishableKey,
            String bearerToken,
            JSONObject body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(targetUrl).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(10_000);
        c.setReadTimeout(10_000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        c.setRequestProperty("Accept", "application/json");
        if (publishableKey != null && !publishableKey.trim().isEmpty()) {
            c.setRequestProperty("apikey", publishableKey.trim());
        }
        if (bearerToken != null && !bearerToken.trim().isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + bearerToken.trim());
        }
        try (OutputStream os = c.getOutputStream()) {
            os.write((body != null ? body.toString() : "{}").getBytes(StandardCharsets.UTF_8));
        }
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                String err = SupabasePoolerConfig.scrubSecrets(readStream(c.getErrorStream()));
                throw new HttpError(code, err);
            }
            String raw = readStream(c.getInputStream());
            if (raw.isEmpty() || !raw.trim().startsWith("{")) {
                return new JSONObject();
            }
            return new JSONObject(raw.trim());
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Auth response parse error: " + e.getMessage());
        } finally {
            c.disconnect();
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

    private static String readStream(InputStream in) throws IOException {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
        }
        return sb.toString().trim();
    }
}
