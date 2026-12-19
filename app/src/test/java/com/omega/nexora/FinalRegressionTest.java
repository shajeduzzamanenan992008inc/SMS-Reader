package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Final regression coverage (Phase 1 + Phase 2):
 * 1. Key-Gen /reader/activate that omits key metadata must not fabricate capabilities.
 * 2. Supabase preflight/consume/inspection responses must fail closed on missing schema_version,
 *    malformed payloads, project-name mismatch, or missing reader_name.
 * 3. Pre-0007 (legacy 3-arg consume) deployments remain compatible while still validating identity.
 * 4. Authoritative HTTP 401 blocks sync as REAUTH_REQUIRED; 403 is not treated as auth expiry;
 *    429 honors retry instructions; 5xx keeps pending rows for controlled retry; re-auth resumes sync.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class FinalRegressionTest {

    private interface MockResponder {
        MockResponse handle(CapturedRequest req) throws Exception;
    }

    private static final class MockResponse {
        final int status;
        final String body;

        MockResponse(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }

    private static final class CapturedRequest {
        final String method;
        final String path;
        final String body;

        CapturedRequest(String method, String path, String body) {
            this.method = method;
            this.path = path;
            this.body = body != null ? body : "";
        }
    }

    private Context ctx;
    private ServerSocket serverSocket;
    private volatile boolean running;
    private String baseUrl;
    private volatile MockResponder responder;
    private final List<CapturedRequest> captured = new CopyOnWriteArrayList<>();

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        SupabaseAuthManager.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Api.setAllowLoopbackForTesting(true);
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
        captured.clear();
        responder = req -> new MockResponse(200, "{}");

        serverSocket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        running = true;
        Thread t = new Thread(this::serveLoop, "final-regression-mock");
        t.setDaemon(true);
        t.start();
        baseUrl = "http://127.0.0.1:" + serverSocket.getLocalPort();
    }

    @After
    public void tearDown() {
        running = false;
        Api.setAllowLoopbackForTesting(false);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
        SupabaseAuthManager.setCryptoEngineForTesting(null);
        if (serverSocket != null) {
            try { serverSocket.close(); } catch (IOException ignored) { }
        }
    }

    private void serveLoop() {
        while (running) {
            try (Socket client = serverSocket.accept()) {
                handleHttp(client);
            } catch (IOException ignored) {
                if (!running) break;
            }
        }
    }

    private void handleHttp(Socket client) throws IOException {
        BufferedInputStream in = new BufferedInputStream(client.getInputStream());
        String reqLine = readAsciiLine(in);
        if (reqLine == null || reqLine.isEmpty()) return;
        String[] parts = reqLine.split(" ");
        String method = parts.length > 0 ? parts[0] : "";
        String target = parts.length > 1 ? parts[1] : "/";
        int qIdx = target.indexOf('?');
        String path = qIdx >= 0 ? target.substring(0, qIdx) : target;

        Map<String, String> headers = new HashMap<>();
        while (true) {
            String line = readAsciiLine(in);
            if (line == null || line.isEmpty()) break;
            int colon = line.indexOf(':');
            if (colon > 0) {
                headers.put(line.substring(0, colon).trim().toLowerCase(Locale.US),
                        line.substring(colon + 1).trim());
            }
        }
        int contentLen = 0;
        if (headers.containsKey("content-length")) {
            try { contentLen = Integer.parseInt(headers.get("content-length")); } catch (NumberFormatException ignored) { }
        }
        String reqBody = readFixedUtf8(in, contentLen);
        captured.add(new CapturedRequest(method, path, reqBody));

        MockResponse mr;
        try {
            mr = responder.handle(new CapturedRequest(method, path, reqBody));
        } catch (Exception e) {
            mr = new MockResponse(500, "{\"error\":\"MOCK_FAILURE\"}");
        }
        byte[] bytes = mr.body.getBytes(StandardCharsets.UTF_8);
        String hdr = "HTTP/1.1 " + mr.status + " OK\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = client.getOutputStream();
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }

    private static String readAsciiLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
        }
        if (b == -1 && buf.size() == 0) return null;
        return new String(buf.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static String readFixedUtf8(InputStream in, int length) throws IOException {
        if (length <= 0) return "";
        byte[] buf = new byte[length];
        int off = 0;
        while (off < length) {
            int n = in.read(buf, off, length - off);
            if (n < 0) break;
            off += n;
        }
        return new String(buf, 0, off, StandardCharsets.UTF_8);
    }

    @Test
    public void readerActivateWithoutServerMetadataDoesNotFabricateCapabilities() {
        responder = req -> {
            assertEquals("/api/v1/reader/activate", req.path);
            // Mirrors the real reference backend response, which omits key metadata.
            return new MockResponse(200,
                    "{\"status\":\"activated\",\"project_id\":\"proj-nometa-1\",\"project_name\":\"NoMeta Shop\","
                            + "\"installation_id\":\"inst-nometa-1\",\"device_credential\":\"cred-nometa-1\"}");
        };

        String key = "NXR-NOMETA-ABCD-1234";
        ReaderActivation.Result res = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", key, "", "", "dev-nometa-1", "", "NoMeta Shop");

        assertTrue(res.isActivated());
        assertEquals("proj-nometa-1", res.backendProjectId);
        assertEquals("", res.keyTypeId);
        assertEquals("", res.keyTypeName);
        assertEquals("", res.keyPermissions);
        assertEquals("USED", res.keyStatus);
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey(key)));
    }

    @Test
    public void supabaseConsumeWithoutSchemaVersionFailsClosed() {
        responder = req -> {
            if (req.path.endsWith("/preflight_nexora_reader_key")) {
                return new MockResponse(200,
                        "{\"ok\":true,\"project_id\":\"proj-supa-nover\",\"project_name\":\"Supa Shop\","
                                + "\"reader_name\":\"Counter A\",\"schema_version\":7,"
                                + "\"key_status\":\"UNUSED\",\"activation_status\":\"ACTIVE\"}");
            }
            if (req.path.endsWith("/inspect_and_init_nexora_schema")) {
                return new MockResponse(200,
                        "{\"ok\":true,\"schema_version\":7,\"identity\":{\"project_id\":\"proj-supa-nover\","
                                + "\"project_name\":\"Supa Shop\",\"reader_id\":null,\"reader_name\":null,"
                                + "\"reader_key_id\":null,\"activation_status\":\"ACTIVE\",\"key_status\":\"UNBOUND\","
                                + "\"database_provider\":\"SUPABASE_TRANSACTION_POOLER\",\"schema_version\":7}}");
            }
            if (req.path.endsWith("/consume_nexora_reader_key")) {
                return new MockResponse(200,
                        "[{\"activated\":true,\"project_id\":\"proj-supa-nover\",\"project_name\":\"Supa Shop\","
                                + "\"reader_id\":\"rdr-1\",\"reader_name\":\"Counter A\",\"reader_key_id\":\"rk-1\","
                                + "\"key_status\":\"USED\",\"activation_status\":\"ACTIVE\"}]");
            }
            return new MockResponse(404, "{}");
        };

        SupabasePoolerConfig cfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        ReaderActivation.Result res = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-NOVER-5555", "", "supa_jwt_token", "dev-nover", "", "Supa Shop");

        assertFalse("Missing schema_version must fail closed", res.isActivated());
        assertEquals(ReaderActivation.Status.SCHEMA_VALIDATION_FAILED, res.status);
        assertEquals(ReaderActivation.CODE_SCHEMA_INVALID, res.errorCode);
        assertEquals(0, res.schemaVersion);
        String fp = Projects.fingerprintReaderKey("NXR-NOVER-5555");
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, fp));
        assertFalse("Pending recovery nonce must stay so the consumed key can be recovered",
                Projects.peekPendingActivationNonce(ctx, baseUrl, fp).isEmpty());
    }

    @Test
    public void malformedPreflightResponseFailsClosedWithoutConsume() {
        responder = req -> new MockResponse(200, "{}");
        SupabasePoolerConfig cfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        ReaderActivation.Result res = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-BADPRE-1111", "", "supa_jwt", "dev-badpre", "", "Bad Preflight Shop");

        assertFalse(res.isActivated());
        assertEquals(ReaderActivation.Status.ACTIVATION_CONTRACT_BLOCKED, res.status);
        assertEquals("INVALID_PREFLIGHT_RESPONSE", res.errorCode);
        for (CapturedRequest r : captured) {
            assertFalse("Malformed preflight must never fall through to consume",
                    r.path.endsWith("/consume_nexora_reader_key"));
        }
    }

    @Test
    public void preflightProjectNameMismatchAndMissingReaderNameBlockBeforeConsume() {
        responder = req -> new MockResponse(200,
                "{\"ok\":true,\"project_id\":\"p-mismatch\",\"project_name\":\"Other Shop\","
                        + "\"reader_name\":\"Counter A\",\"schema_version\":7}");
        SupabasePoolerConfig cfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        ReaderActivation.Result mismatch = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-MIS-2222", "", "supa_jwt", "dev-mis", "", "Expected Shop");
        assertFalse(mismatch.isActivated());
        assertEquals(ReaderActivation.Status.PROJECT_NAME_MISMATCH, mismatch.status);
        assertEquals("Other Shop", mismatch.backendProjectName);

        captured.clear();
        responder = req -> new MockResponse(200,
                "{\"ok\":true,\"project_id\":\"p-noname\",\"project_name\":\"Expected Shop\",\"schema_version\":7}");
        ReaderActivation.Result noName = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-NONAME-3333", "", "supa_jwt", "dev-noname", "", "Expected Shop");
        assertFalse(noName.isActivated());
        assertEquals(ReaderActivation.Status.READER_NAME_NOT_CONFIGURED, noName.status);
        for (CapturedRequest r : captured) {
            assertFalse("Preflight failure must never consume the key",
                    r.path.endsWith("/consume_nexora_reader_key"));
        }
    }

    @Test
    public void preflightMissingSchemaVersionFailsClosedBeforeConsume() {
        responder = req -> new MockResponse(200,
                "{\"ok\":true,\"project_id\":\"p-noschema\",\"project_name\":\"Schema Shop\","
                        + "\"reader_name\":\"Counter A\"}");
        SupabasePoolerConfig cfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        ReaderActivation.Result res = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-NOSCHEMA-4444", "", "supa_jwt", "dev-noschema", "", "Schema Shop");
        assertFalse(res.isActivated());
        assertEquals(ReaderActivation.Status.SCHEMA_VALIDATION_FAILED, res.status);
        assertEquals(ReaderActivation.CODE_SCHEMA_INVALID, res.errorCode);
        for (CapturedRequest r : captured) {
            assertFalse(r.path.endsWith("/consume_nexora_reader_key"));
        }
    }

    @Test
    public void legacyPre0007DeploymentUsesThreeArgConsumeWithoutAssumingSchemaZero() {
        responder = req -> {
            if (req.path.endsWith("/preflight_nexora_reader_key")) {
                return new MockResponse(404, "{\"message\":\"PRE_0007_SERVER\"}");
            }
            if (req.path.endsWith("/consume_nexora_reader_key")) {
                return new MockResponse(200,
                        "[{\"activated\":true,\"project_id\":\"proj-legacy\",\"project_name\":\"Legacy Shop\","
                                + "\"reader_id\":\"rdr-old\",\"reader_name\":null,\"reader_key_id\":\"rk-old\","
                                + "\"activation_status\":\"ACTIVE\",\"key_status\":\"USED\","
                                + "\"database_provider\":\"SUPABASE_REST\",\"schema_version\":6,\"status\":\"USED\"}]");
            }
            return new MockResponse(500, "{\"message\":\"UNEXPECTED\"}");
        };
        SupabasePoolerConfig cfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        ReaderActivation.Result res = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-LEGACY-5555", "", "supa_jwt", "dev-legacy", "", "Legacy Shop");

        assertTrue(res.isActivated());
        assertEquals("proj-legacy", res.backendProjectId);
        assertEquals(6, res.schemaVersion);
        assertEquals("", res.readerName);
        assertEquals("USED", res.keyStatus);
        boolean sawConsume = false;
        for (CapturedRequest r : captured) {
            if (r.path.endsWith("/consume_nexora_reader_key")) {
                sawConsume = true;
                assertFalse("Legacy 3-arg consume must not send 4th argument",
                        r.body.contains("p_expected_project_name"));
            }
            assertFalse("Inspect-before-consume must be skipped on legacy deployment",
                    r.path.endsWith("/inspect_and_init_nexora_schema"));
        }
        assertTrue(sawConsume);
    }

    @Test
    public void legacyConsumeWithoutSchemaVersionFailsClosed() {
        responder = req -> {
            if (req.path.endsWith("/preflight_nexora_reader_key")) {
                return new MockResponse(404, "{\"message\":\"PRE_0007_SERVER\"}");
            }
            if (req.path.endsWith("/consume_nexora_reader_key")) {
                return new MockResponse(200,
                        "[{\"activated\":true,\"project_id\":\"proj-legacy2\",\"project_name\":\"Legacy Two\","
                                + "\"reader_id\":\"rdr-old\",\"reader_name\":null,\"reader_key_id\":\"rk-old\","
                                + "\"activation_status\":\"ACTIVE\",\"key_status\":\"USED\",\"status\":\"USED\"}]");
            }
            return new MockResponse(404, "{}");
        };
        SupabasePoolerConfig cfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        ReaderActivation.Result res = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-LEGACY-6666", "", "supa_jwt", "dev-legacy2", "", "Legacy Two");
        assertFalse(res.isActivated());
        assertEquals(ReaderActivation.Status.SCHEMA_VALIDATION_FAILED, res.status);
        assertEquals(ReaderActivation.CODE_SCHEMA_INVALID, res.errorCode);
        String fp = Projects.fingerprintReaderKey("NXR-LEGACY-6666");
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, fp));
        assertFalse(Projects.peekPendingActivationNonce(ctx, baseUrl, fp).isEmpty());
    }

    @Test
    public void consumeProjectNameMismatchFailsClosed() {
        responder = req -> {
            if (req.path.endsWith("/preflight_nexora_reader_key")) {
                return new MockResponse(404, "{\"message\":\"PRE_0007_SERVER\"}");
            }
            if (req.path.endsWith("/consume_nexora_reader_key")) {
                return new MockResponse(200,
                        "[{\"activated\":true,\"project_id\":\"proj-wrong\",\"project_name\":\"Wrong Shop\","
                                + "\"reader_id\":\"rdr-x\",\"reader_name\":\"Counter X\",\"reader_key_id\":\"rk-x\","
                                + "\"activation_status\":\"ACTIVE\",\"key_status\":\"USED\",\"schema_version\":6}]");
            }
            return new MockResponse(404, "{}");
        };
        SupabasePoolerConfig cfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        ReaderActivation.Result res = ReaderActivation.activateWithConfig(
                ctx, cfg, "NXR-MISM-7777", "", "supa_jwt", "dev-wrong", "", "Right Shop");
        assertFalse(res.isActivated());
        assertEquals(ReaderActivation.Status.PROJECT_NAME_MISMATCH, res.status);
        assertEquals("Wrong Shop", res.backendProjectName);
        String fp = Projects.fingerprintReaderKey("NXR-MISM-7777");
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, fp));
        assertTrue(Projects.peekPendingActivationNonce(ctx, baseUrl, fp).isEmpty());
    }

    @Test
    public void supabaseAuthoritative401MarksReauthAndBlocksFurtherSync() {
        Project p = new Project("p_supa_401", "Shop401", baseUrl, "", 0, "");
        p.canonicalProjectName = "Shop401";
        p.backendProjectId = "supa-proj-401";
        p.authToken = "expired-jwt-token";
        p.keyFingerprint = "fp_supa_401";
        p.effectiveHttpsUrl = baseUrl;
        p.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        p.activationStatus = "ACTIVE";
        p.keyStatus = "USED";
        p.schemaVersion = 7;
        p.schemaCheckStatus = "VERIFIED";
        p.lastValidatedAt = System.currentTimeMillis();
        Projects.add(ctx, p);

        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 100.00 from 01712345678. TrxID R401TRX01.",
                1700000100000L, 0));

        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return new MockResponse(401, "{\"message\":\"JWT expired\"}");
            }
            return new MockResponse(404, "{}");
        };

        SyncResult first = Sync.flush(ctx);
        assertFalse(first.ok);
        assertTrue(first.message.contains(BackendAuthorization.CODE_REAUTH_REQUIRED));

        Projects.resetCacheForTesting();
        Project after = Projects.findById(ctx, "p_supa_401");
        assertNotNull(after);
        assertTrue(after.requiresReauth);
        assertEquals("", after.authToken);
        assertEquals(BackendAuthorization.CODE_REAUTH_REQUIRED, after.lastError);
        assertFalse("Payment must not be marked uploaded without acknowledgement",
                Store.all(ctx).get(0).isUploaded());

        int callsBefore = captured.size();
        SyncResult blocked = Sync.flush(ctx);
        assertFalse(blocked.ok);
        assertTrue(blocked.message.contains(BackendAuthorization.CODE_REAUTH_REQUIRED));
        assertEquals("Re-authentication block must prevent further network calls", callsBefore, captured.size());
    }

    private Project addSupabaseProject(String id, String name, String backendId) {
        Project p = new Project(id, name, baseUrl, "", 0, "");
        p.canonicalProjectName = name;
        p.backendProjectId = backendId;
        p.authToken = "jwt-ok";
        p.keyFingerprint = "fp_" + id;
        p.effectiveHttpsUrl = baseUrl;
        p.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        p.activationStatus = "ACTIVE";
        p.keyStatus = "USED";
        p.readerId = "rdr_" + id;
        p.readerName = "Counter " + id;
        p.schemaVersion = 7;
        p.schemaCheckStatus = "VERIFIED";
        p.lastValidatedAt = System.currentTimeMillis();
        Projects.add(ctx, p);
        return p;
    }

    private static MockResponse batchAckResponse(String reqBody) throws Exception {
        JSONObject req = new JSONObject(reqBody);
        JSONArray recs = req.optJSONArray("p_records");
        JSONArray acks = new JSONArray();
        if (recs != null) {
            for (int i = 0; i < recs.length(); i++) {
                JSONObject item = recs.optJSONObject(i);
                String idemp = item != null ? item.optString("idempotencyKey", "") : "";
                String trx = item != null ? item.optString("trx", "") : "";
                acks.put(new JSONObject()
                        .put("idempotencyKey", idemp)
                        .put("trx", trx)
                        .put("status", "SYNCED")
                        .put("serverId", "srv-" + trx)
                        .put("used", false));
            }
        }
        return new MockResponse(200, acks.toString());
    }

    private static boolean hasBatchRequest(List<CapturedRequest> requests) {
        for (CapturedRequest r : requests) {
            if (r.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) return true;
        }
        return false;
    }

    @Test
    public void supabase403IsNotTreatedAsAuthExpiry() {
        Project p = addSupabaseProject("p_supa_403", "Shop403", "supa-proj-403");
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 100.00 from 01712345678. TrxID R403TRX01.",
                1700000200000L, 0));
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return new MockResponse(403, "{\"message\":\"permission denied\"}");
            }
            return new MockResponse(404, "{}");
        };
        SyncResult res = Sync.flush(ctx);
        assertFalse(res.ok);
        assertTrue(res.message.contains(BackendAuthorization.CODE_PERMISSION_DENIED));
        assertFalse(res.message.contains(BackendAuthorization.CODE_REAUTH_REQUIRED));

        Projects.resetCacheForTesting();
        Project after = Projects.findById(ctx, "p_supa_403");
        assertNotNull(after);
        assertFalse("403 must not set requiresReauth", after.requiresReauth);
        assertEquals("JWT/token must not be cleared on a 403 permission denial", "jwt-ok", after.authToken);
        assertEquals("AUTH_BLOCKED", after.syncStateLabel);
        assertFalse(Store.all(ctx).get(0).isUploaded());
        assertTrue(Store.all(ctx).get(0).canEnterUploadQueue());
    }

    @Test
    public void supabase429HonorsRetryAfterAndKeepsPending() throws Exception {
        Project p = addSupabaseProject("p_supa_429", "Shop429", "supa-proj-429");
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 100.00 from 01712345678. TrxID R429TRX01.",
                1700000300000L, 0));
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return new MockResponse(429, "{\"message\":\"rate limited\",\"retry_after_seconds\":45}");
            }
            return new MockResponse(404, "{}");
        };
        SyncResult first = Sync.flush(ctx);
        assertFalse(first.ok);
        assertTrue("Retry-After seconds must be shown: " + first.message, first.message.contains("45"));
        Projects.resetCacheForTesting();
        Project after = Projects.findById(ctx, "p_supa_429");
        assertNotNull(after);
        assertEquals("RETRY_REQUIRED", after.syncStateLabel);
        assertFalse(Store.all(ctx).get(0).isUploaded());
        assertTrue(Sync.retryAfterRemainingMs(ctx, "p_supa_429") > 0L);

        int callsBeforeBlocked = captured.size();
        SyncResult blocked = Sync.flush(ctx);
        assertFalse(blocked.ok);
        assertTrue(blocked.message.contains("45") || blocked.message.contains("44") || blocked.message.contains("43"));
        assertEquals("No network request may be sent before Retry-After elapses",
                callsBeforeBlocked, captured.size());
        assertFalse(Store.all(ctx).get(0).isUploaded());

        // Simulate Retry-After elapsing, then server accepts the still-pending payment.
        Prefs.sp(ctx).edit().putLong(Sync.retryAfterKey("p_supa_429"), 1L).commit();
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return batchAckResponse(req.body);
            }
            return new MockResponse(404, "{}");
        };
        SyncResult resumed = Sync.flush(ctx);
        assertTrue("Expected sync to resume after retry-after: " + resumed.message, resumed.ok);
        assertTrue(Store.all(ctx).get(0).isUploaded());
    }

    @Test
    public void supabase5xxUsesControlledRetryAndKeepsPending() throws Exception {
        Project p = addSupabaseProject("p_supa_503", "Shop503", "supa-proj-503");
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 100.00 from 01712345678. TrxID R503TRX01.",
                1700000400000L, 0));
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return new MockResponse(503, "{\"message\":\"service unavailable\"}");
            }
            return new MockResponse(404, "{}");
        };
        SyncResult first = Sync.flush(ctx);
        assertFalse(first.ok);
        Projects.resetCacheForTesting();
        Project after = Projects.findById(ctx, "p_supa_503");
        assertNotNull(after);
        assertEquals("RETRY_REQUIRED", after.syncStateLabel);
        Sms pending = Store.all(ctx).get(0);
        assertFalse(pending.isUploaded());
        assertTrue(pending.canEnterUploadQueue());

        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return batchAckResponse(req.body);
            }
            return new MockResponse(404, "{}");
        };
        SyncResult second = Sync.flush(ctx);
        assertTrue("Expected retry to succeed: " + second.message, second.ok);
        assertTrue(Store.all(ctx).get(0).isUploaded());
    }

    @Test
    public void successfulSupabaseReauthResumesPendingSync() throws Exception {
        Project p = addSupabaseProject("p_supa_reauth", "ShopReauth", "supa-proj-reauth");
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 100.00 from 01712345678. TrxID RRER01.",
                1700000500000L, 0));
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return new MockResponse(401, "{\"message\":\"JWT expired\"}");
            }
            return new MockResponse(404, "{}");
        };
        SyncResult blocked = Sync.flush(ctx);
        assertFalse(blocked.ok);
        assertTrue(blocked.message.contains(BackendAuthorization.CODE_REAUTH_REQUIRED));
        assertFalse(Store.all(ctx).get(0).isUploaded());
        assertEquals(1, captured.size());

        // A successful Supabase sign-in/refresh calls refreshSupabaseBearerToken with a new JWT.
        Projects.refreshSupabaseBearerToken(ctx, baseUrl, "fresh-jwt-token");
        Projects.resetCacheForTesting();
        Project after = Projects.findById(ctx, "p_supa_reauth");
        assertNotNull(after);
        assertFalse("Successful re-auth must clear requiresReauth", after.requiresReauth);
        assertEquals("fresh-jwt-token", after.authToken);
        assertEquals(BackendAuthorization.AuthStatus.AUTHORIZED_PROJECT_SCOPED, BackendAuthorization.evaluate(after));

        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                return batchAckResponse(req.body);
            }
            return new MockResponse(404, "{}");
        };
        SyncResult resumed = Sync.flush(ctx);
        assertTrue("Re-authenticated session must resume sync: " + resumed.message, resumed.ok);
        assertEquals(2, captured.size());
        assertTrue(hasBatchRequest(captured.subList(1, 2)));
        assertTrue(Store.all(ctx).get(0).isUploaded());
    }

    @Test
    public void updateCredentialsClearsReauthOnlyWhenCredentialsComplete() {
        Project p = addSupabaseProject("p_cred_fix", "ShopCred", "supa-proj-cred");
        Projects.requireSupabaseReauth(ctx, "p_cred_fix", BackendAuthorization.CODE_REAUTH_REQUIRED);
        Projects.resetCacheForTesting();
        assertTrue(Projects.findById(ctx, "p_cred_fix").requiresReauth);

        Projects.updateCredentials(ctx, "p_cred_fix", baseUrl, "replacement-reader-key");
        Projects.resetCacheForTesting();
        Project fixed = Projects.findById(ctx, "p_cred_fix");
        assertNotNull(fixed);
        assertFalse("Providing valid credentials must clear REAUTH_REQUIRED", fixed.requiresReauth);
        assertEquals("", fixed.lastError);

        Projects.requireSupabaseReauth(ctx, "p_cred_fix", BackendAuthorization.CODE_REAUTH_REQUIRED);
        Projects.updateCredentials(ctx, "p_cred_fix", baseUrl, "");
        Projects.resetCacheForTesting();
        Project stillBlocked = Projects.findById(ctx, "p_cred_fix");
        assertNotNull(stillBlocked);
        assertTrue("Empty credentials must keep REAUTH_REQUIRED", stillBlocked.requiresReauth);
    }

    @Test
    public void schemaVerificationFailsClosedOnMissingVersionOrIdentity() throws Exception {
        Project p = addSupabaseProject("p_supa_schema", "ShopSchema", "supa-proj-schema");

        responder = req -> new MockResponse(200, "{\"ok\":true}");
        try {
            Sync.verifySchemaAndIdentityNow(ctx, Projects.findById(ctx, "p_supa_schema"));
            org.junit.Assert.fail("Missing schema_version must fail closed");
        } catch (SecurityException se) {
            assertEquals(BackendAuthorization.CODE_SCHEMA_INVALID, se.getMessage());
        }
        Projects.resetCacheForTesting();
        assertEquals("FAILED", Projects.findById(ctx, "p_supa_schema").schemaCheckStatus);

        responder = req -> new MockResponse(200, "{\"ok\":true,\"schema_version\":6}");
        try {
            Sync.verifySchemaAndIdentityNow(ctx, Projects.findById(ctx, "p_supa_schema"));
            org.junit.Assert.fail("Missing identity object must fail closed");
        } catch (SecurityException se) {
            assertEquals(BackendAuthorization.CODE_SCHEMA_INVALID, se.getMessage());
        }

        responder = req -> new MockResponse(200,
                "{\"ok\":true,\"schema_version\":7,\"identity\":{\"project_id\":\"supa-proj-schema\","
                        + "\"project_name\":\"ShopSchema\",\"reader_id\":\"rdr_p_supa_schema\",\"reader_name\":null,"
                        + "\"reader_key_id\":\"rk\",\"activation_status\":\"ACTIVE\",\"key_status\":\"USED\","
                        + "\"database_provider\":\"SUPABASE_REST\"}}");
        try {
            Sync.verifySchemaAndIdentityNow(ctx, Projects.findById(ctx, "p_supa_schema"));
            org.junit.Assert.fail("Schema v7 with null reader_name must fail closed");
        } catch (SecurityException se) {
            assertEquals(BackendAuthorization.CODE_SCHEMA_INVALID, se.getMessage());
        }

        responder = req -> new MockResponse(200,
                "{\"ok\":true,\"schema_version\":7,\"identity\":{\"project_id\":\"supa-proj-schema\","
                        + "\"project_name\":\"ShopSchema\",\"reader_id\":\"rdr_p_supa_schema\",\"reader_name\":\"Counter p_supa_schema\","
                        + "\"reader_key_id\":\"rk\",\"activation_status\":\"ACTIVE\",\"key_status\":\"USED\","
                        + "\"database_provider\":\"SUPABASE_REST\"}}");
        assertTrue(Sync.verifySchemaAndIdentityNow(ctx, Projects.findById(ctx, "p_supa_schema")));
        Projects.resetCacheForTesting();
        Project verified = Projects.findById(ctx, "p_supa_schema");
        assertEquals("VERIFIED", verified.schemaCheckStatus);
        assertEquals(7, verified.schemaVersion);
        assertEquals("Counter p_supa_schema", verified.readerName);
    }

    private static void deleteAllFiles(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) deleteAllFiles(f);
                f.delete();
            }
        }
    }
}
