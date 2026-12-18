package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.DialogInterface;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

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
 * Phase 2.7 Universal Reader Key & NexOra Key-Gen Platform verification suite:
 * - Validates NexOra Key-Gen Platform URL parsing & query target Supabase propagation
 * - Verifies POST /api/v1/reader/activate contract, success state, and all error codes
 * - Verifies POST /api/v1/access/authenticate across all 20 built-in + custom key types
 *   with strict server-authoritative permission enforcement (zero prefix inference)
 * - Verifies POST /api/v1/reader/heartbeat & GET /api/v1/reader/status in Sync + fail-closed
 *   revocation cleanup wiping encrypted deviceCredential on 401/403
 * - Verifies end-to-end MainActivity 3-field dialog activation against Key-Gen API
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase27UniversalReaderKeyTest {

    private interface MockResponder {
        MockResponse handle(CapturedRequest req) throws Exception;
    }

    private static final class MockResponse {
        final int status;
        final String body;
        final Map<String, String> extraHeaders;

        MockResponse(int status, String body) {
            this(status, body, new HashMap<>());
        }

        MockResponse(int status, String body, Map<String, String> extraHeaders) {
            this.status = status;
            this.body = body;
            this.extraHeaders = extraHeaders;
        }
    }

    private static final class CapturedRequest {
        final String method;
        final String path;
        final String authorization;
        final String body;

        CapturedRequest(String method, String path, String authorization, String body) {
            this.method = method;
            this.path = path;
            this.authorization = authorization != null ? authorization : "";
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
        Thread t = new Thread(this::serveLoop, "p27-mock-platform");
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
        CapturedRequest req = new CapturedRequest(method, path, headers.get("authorization"), reqBody);
        captured.add(req);

        MockResponse mr;
        try {
            mr = responder.handle(req);
        } catch (Exception e) {
            mr = new MockResponse(500, "{\"error\":\"MOCK_FAILURE\"}");
        }
        byte[] bytes = mr.body.getBytes(StandardCharsets.UTF_8);
        StringBuilder hdr = new StringBuilder();
        hdr.append("HTTP/1.1 ").append(mr.status).append(" OK\r\n");
        hdr.append("Content-Type: application/json\r\n");
        hdr.append("Content-Length: ").append(bytes.length).append("\r\n");
        for (Map.Entry<String, String> e : mr.extraHeaders.entrySet()) {
            hdr.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        }
        hdr.append("Connection: close\r\n\r\n");
        OutputStream out = client.getOutputStream();
        out.write(hdr.toString().getBytes(StandardCharsets.US_ASCII));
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
    public void poolerConfigParsesKeyGenEndpointsWithoutBreakingCustomGateway() {
        SupabasePoolerConfig keygenOnly = SupabasePoolerConfig.parse(
                "https://keygen.nexora.example/api/v1/reader/activate", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API, keygenOnly.type);
        assertEquals("https://keygen.nexora.example", keygenOnly.httpsBaseUrl);
        assertEquals("", keygenOnly.targetSupabaseUrl);

        SupabasePoolerConfig keygenWithSupa = SupabasePoolerConfig.parse(
                "https://keygen.nexora.example/api/v1?supabase_url=https://abcdefghij12345.supabase.co", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API, keygenWithSupa.type);
        assertEquals("https://keygen.nexora.example", keygenWithSupa.httpsBaseUrl);
        assertEquals("https://abcdefghij12345.supabase.co", keygenWithSupa.targetSupabaseUrl);
        assertEquals("abcdefghij12345", keygenWithSupa.supabaseProjectRef);

        SupabasePoolerConfig plainGateway = SupabasePoolerConfig.parse("https://shop-alpha.example.invalid", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY, plainGateway.type);
        assertTrue(SupabasePoolerConfig.scrubSecrets("Authorization: Bearer secret_token_12345").contains("Bearer ***"));
    }

    @Test
    public void readerActivateHappyPathAndErrorCodeMappings() throws Exception {
        responder = req -> {
            assertEquals("POST", req.method);
            assertEquals("/api/v1/reader/activate", req.path);
            JSONObject body = new JSONObject(req.body);
            assertEquals("Alpha Store", body.getString("project_name"));
            assertEquals(baseUrl, body.getString("supabase_url"));
            assertEquals("NXR-RDR-ABCD-EFGH-2345", body.getString("reader_key"));
            assertEquals("dev-android-01", body.getString("device_id"));
            return new MockResponse(200,
                    "{\"status\":\"activated\",\"project_id\":\"proj-uuid-1\",\"project_name\":\"Alpha Store\","
                            + "\"installation_id\":\"inst-uuid-1\",\"device_credential\":\"cred-opaque-xyz\","
                            + "\"key_type\":\"reader\",\"key_type_name\":\"Reader Key\","
                            + "\"permissions\":[\"read\",\"device_access\"],\"activated_at\":\"2026-12-18T00:00:00Z\"}");
        };

        ReaderActivation.Result ok = ReaderActivation.activateOneTimeProject(
                ctx,
                baseUrl + "/api/v1",
                "NXR-RDR-ABCD-EFGH-2345",
                "",
                "",
                "dev-android-01",
                "",
                "Alpha Store"
        );
        assertTrue(ok.isActivated());
        assertEquals("proj-uuid-1", ok.backendProjectId);
        assertEquals("Alpha Store", ok.backendProjectName);
        assertEquals("inst-uuid-1", ok.installationId);
        assertEquals("cred-opaque-xyz", ok.deviceCredential);
        assertEquals(baseUrl, ok.keyPlatformUrl);
        assertEquals("reader", ok.keyTypeId);
        assertEquals("Reader Key", ok.keyTypeName);
        assertEquals("read,device_access", ok.keyPermissions);

        // Local ledger blocks same key immediately without network call
        int callsBefore = captured.size();
        ReaderActivation.Result replay = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", "NXR-RDR-ABCD-EFGH-2345", "", "", "dev-android-01", "", "Alpha Store");
        assertEquals(ReaderActivation.Status.KEY_ALREADY_USED, replay.status);
        assertEquals(callsBefore, captured.size());

        // Map all Key-Gen error codes cleanly
        Object[][] errorCases = {
                {400, "INVALID_DATABASE_URL", ReaderActivation.Status.INVALID_ENDPOINT},
                {400, "DATABASE_URL_MISMATCH", ReaderActivation.Status.DATABASE_URL_MISMATCH},
                {403, "KEY_PROJECT_MISMATCH", ReaderActivation.Status.PROJECT_NAME_MISMATCH},
                {403, "PROJECT_ARCHIVED", ReaderActivation.Status.PROJECT_ARCHIVED},
                {403, "PROJECT_EXPIRED", ReaderActivation.Status.PROJECT_EXPIRED},
                {404, "PROJECT_NOT_FOUND", ReaderActivation.Status.PROJECT_INACTIVE},
                {404, "KEY_NOT_FOUND", ReaderActivation.Status.KEY_NOT_FOUND},
                {409, "ACTIVE_INSTALLATION_EXISTS", ReaderActivation.Status.ACTIVE_INSTALLATION_EXISTS},
                {410, "KEY_ALREADY_USED", ReaderActivation.Status.KEY_ALREADY_USED},
                {410, "KEY_REVOKED", ReaderActivation.Status.KEY_DISABLED},
                {410, "KEY_EXPIRED", ReaderActivation.Status.KEY_EXPIRED},
                {503, "SERVER_CONFIGURATION_ERROR", ReaderActivation.Status.SERVER_CONFIGURATION_ERROR},
        };
        for (int i = 0; i < errorCases.length; i++) {
            final int httpCode = (int) errorCases[i][0];
            final String errCode = (String) errorCases[i][1];
            final ReaderActivation.Status expectedStatus = (ReaderActivation.Status) errorCases[i][2];
            responder = req -> new MockResponse(httpCode, "{\"error\":\"" + errCode + "\"}");
            ReaderActivation.Result res = ReaderActivation.activateOneTimeProject(
                    ctx, baseUrl + "/api/v1", "KEY-ERR-" + i + "-ABCD", "", "", "dev-1", "", "Alpha");
            assertEquals("Failed mapping for " + errCode, expectedStatus, res.status);
            assertEquals(errCode, res.errorCode);
        }

        // Verify 429 Retry-After parsing
        Map<String, String> rlHdrs = new HashMap<>();
        rlHdrs.put("Retry-After", "45");
        responder = req -> new MockResponse(429, "{\"error\":\"rate_limited\"}", rlHdrs);
        ReaderActivation.Result rlRes = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", "KEY-RATE-LIMIT-1234", "", "", "dev-1", "", "Alpha");
        assertEquals(ReaderActivation.Status.RATE_LIMITED, rlRes.status);
        assertEquals(45, rlRes.retryAfterSeconds);
    }

    @Test
    public void universalKeyAuthenticationSupportsAllBuiltInAndCustomTypesWithoutPrefixInference() {
        String[] allKeyTypes = {
                "reader", "license", "api", "admin", "service", "webhook", "user", "device",
                "temporary", "custom", "oauth_client", "enterprise", "trial", "subscription",
                "sandbox", "production", "developer", "partner", "access_token", "ai_service",
                "custom_pos_partner"
        };
        for (final String typeId : allKeyTypes) {
            responder = req -> {
                assertEquals("/api/v1/access/authenticate", req.path);
                return new MockResponse(200,
                        "{\"authenticated\":true,\"project\":{\"id\":\"p1\",\"name\":\"Shop P1\"},"
                                + "\"key\":{\"id\":\"k1\",\"hint\":\"NXR-***-9999\",\"fingerprint\":\"fp01\","
                                + "\"type\":\"" + typeId + "\",\"type_name\":\"Type " + typeId + "\","
                                + "\"permissions\":[\"read\",\"device_access\"],\"expires_at\":\"2027-01-01T00:00:00Z\"},"
                                + "\"device\":{\"id\":\"dev-1\"},\"human_admin_session\":false}");
            };
            // Deliberately pass a "LIC-" prefix to prove capability relies strictly on server JSON, not prefix
            ReaderActivation.Result r = ReaderActivation.authenticateUniversalKey(
                    ctx, baseUrl, "LIC-NONREADER-PREFIX-TEST-9999", "device_access", "p1",
                    "dev-1", "Pixel", "Pixel 9");
            assertTrue("Expected auth pass for type " + typeId, r.isActivated());
            assertEquals(typeId, r.keyTypeId);
            assertEquals("Type " + typeId, r.keyTypeName);
            assertEquals("read,device_access", r.keyPermissions);
            assertEquals("2027-01-01T00:00:00Z", r.keyExpiresAt);
        }

        // Key starting with "RDR-" whose server JSON lacks "device_access" MUST fail closed!
        responder = req -> new MockResponse(200,
                "{\"authenticated\":true,\"project\":{\"id\":\"p1\",\"name\":\"Shop P1\"},"
                        + "\"key\":{\"id\":\"k2\",\"hint\":\"RDR-***-1111\",\"fingerprint\":\"fp02\","
                        + "\"type\":\"reader\",\"type_name\":\"Reader Key\","
                        + "\"permissions\":[\"read\"],\"expires_at\":null},\"device\":{\"id\":\"dev-1\"}}");
        ReaderActivation.Result deniedClientCheck = ReaderActivation.authenticateUniversalKey(
                ctx, baseUrl, "RDR-DOWNGRADED-KEY-1111", "device_access", "p1", "dev-1", "Pixel", "Pixel 9");
        assertEquals(ReaderActivation.Status.PERMISSION_DENIED, deniedClientCheck.status);

        // Server 400/401/403/410/429 universal error codes
        Object[][] univErrs = {
                {400, "DEVICE_ID_REQUIRED", ReaderActivation.Status.DEVICE_ID_REQUIRED},
                {401, "INVALID_KEY", ReaderActivation.Status.ACTIVATION_CONTRACT_BLOCKED},
                {403, "KEY_DEACTIVATED", ReaderActivation.Status.KEY_DISABLED},
                {403, "KEY_TYPE_INACTIVE", ReaderActivation.Status.KEY_DISABLED},
                {403, "PERMISSION_DENIED", ReaderActivation.Status.PERMISSION_DENIED},
                {403, "ENDPOINT_PERMISSION_DENIED", ReaderActivation.Status.PERMISSION_DENIED},
                {403, "DEVICE_REVOKED", ReaderActivation.Status.DEVICE_REVOKED},
                {403, "DEVICE_LIMIT_REACHED", ReaderActivation.Status.DEVICE_LIMIT_REACHED},
                {410, "KEY_REVOKED", ReaderActivation.Status.KEY_DISABLED},
                {410, "KEY_EXPIRED", ReaderActivation.Status.KEY_EXPIRED},
                {429, "KEY_RATE_LIMITED", ReaderActivation.Status.RATE_LIMITED},
                {429, "USAGE_LIMIT_REACHED", ReaderActivation.Status.USAGE_LIMIT_REACHED},
        };
        for (Object[] c : univErrs) {
            final int httpCode = (int) c[0];
            final String code = (String) c[1];
            final ReaderActivation.Status st = (ReaderActivation.Status) c[2];
            responder = req -> new MockResponse(httpCode, "{\"error\":\"" + code + "\"}");
            ReaderActivation.Result err = ReaderActivation.authenticateUniversalKey(
                    ctx, baseUrl, "NXR-UNIV-TEST-123456", "device_access", "p1", "dev-1", "Pixel", "Pixel 9");
            assertEquals("Expected status " + st + " for " + code, st, err.status);
        }
    }

    @Test
    public void encryptedDeviceCredentialAndHeartbeatRevocationFailClosed() throws Exception {
        Project p = new Project("proj_kg_1", "Alpha Store", baseUrl + "/api/v1", "", 0, "");
        p.canonicalProjectName = "Alpha Store";
        p.backendProjectId = "proj-uuid-1";
        p.installationId = "inst-uuid-1";
        p.deviceCredential = "secret_device_cred_998877";
        p.keyPlatformUrl = baseUrl;
        p.effectiveHttpsUrl = baseUrl;
        p.connectionType = SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API.wireName;
        p.keyTypeId = "reader";
        p.keyTypeName = "Reader Key";
        p.keyPermissions = "read,device_access";
        p.keyFingerprint = "fp_kg_1";
        Projects.add(ctx, p);

        // Verify deviceCredential is NOT written to SharedPreferences XML
        String metaJson = Prefs.sp(ctx).getString("projects_meta_v2", "");
        assertFalse(metaJson.contains("secret_device_cred_998877"));
        assertFalse(metaJson.contains(baseUrl));
        assertTrue(metaJson.contains("Reader Key"));
        assertTrue(metaJson.contains("inst-uuid-1"));

        // Healthy heartbeat during Sync.flush keeps project connected
        responder = req -> {
            assertEquals("POST", req.method);
            assertEquals("/api/v1/reader/heartbeat", req.path);
            assertEquals("Bearer secret_device_cred_998877", req.authorization);
            return new MockResponse(200,
                    "{\"status\":\"ok\",\"project_id\":\"proj-uuid-1\",\"project_name\":\"Alpha Store\","
                            + "\"timestamp\":\"2026-12-18T00:05:00Z\"}");
        };
        SyncResult okSync = Sync.flush(ctx);
        assertTrue("Expected ok sync, got: " + okSync.message, okSync.ok);

        // Revocation (403 INSTALLATION_REVOKED) wipes encrypted credential immediately
        responder = req -> new MockResponse(403, "{\"error\":\"INSTALLATION_REVOKED\"}");
        SyncResult revSync = Sync.flush(ctx);
        assertFalse(revSync.ok);
        assertTrue(revSync.message.contains("INSTALLATION_REVOKED"));

        Projects.resetCacheForTesting();
        Project afterRevoke = Projects.findById(ctx, "proj_kg_1");
        assertNotNull(afterRevoke);
        assertTrue(afterRevoke.requiresReauth);
        assertEquals("", afterRevoke.deviceCredential);
        assertEquals("INSTALLATION_REVOKED", afterRevoke.lastError);
        assertEquals("REVOKED", afterRevoke.activationStatus);

        // Subsequent Sync.flush fails closed locally with REAUTH_REQUIRED and zero network calls
        int beforeReplay = captured.size();
        SyncResult blockedSync = Sync.flush(ctx);
        assertFalse(blockedSync.ok);
        assertTrue(blockedSync.message.contains(BackendAuthorization.CODE_REAUTH_REQUIRED));
        assertEquals(beforeReplay, captured.size());
    }

    @Test
    public void hybridKeyGenPlusSupabaseRunsHeartbeatThenBatchUpload() throws Exception {
        Project p = new Project("proj_hyb", "Hybrid Shop", baseUrl + "/api/v1?supabase_url=" + baseUrl, "", 1, "bkash");
        p.canonicalProjectName = "Hybrid Shop";
        p.backendProjectId = "proj-hyb-uuid";
        p.installationId = "inst-hyb-1";
        p.deviceCredential = "hyb_dev_cred_111";
        p.keyPlatformUrl = baseUrl;
        p.effectiveHttpsUrl = baseUrl + "/supa"; // Distinct URL marks Supabase target active
        p.authToken = "supa_jwt_token_222";
        p.databaseProvider = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        p.connectionType = SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API.wireName;
        p.keyTypeId = "reader";
        p.keyTypeName = "Reader Key";
        p.keyPermissions = "read,device_access";
        p.keyFingerprint = "fp_hyb";
        p.schemaVersion = 7;
        p.schemaCheckStatus = "VERIFIED";
        p.lastValidatedAt = System.currentTimeMillis();
        Projects.add(ctx, p);

        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 950.00 from 01712345678. TrxID HYB10001. SECRET_CANARY_HYB",
                1700000020000L, 1));

        responder = req -> {
            if ("/api/v1/reader/heartbeat".equals(req.path)) {
                assertEquals("Bearer hyb_dev_cred_111", req.authorization);
                return new MockResponse(200, "{\"status\":\"ok\",\"project_id\":\"proj-hyb-uuid\",\"project_name\":\"Hybrid Shop\"}");
            }
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                assertEquals("Bearer supa_jwt_token_222", req.authorization);
                assertFalse(req.body.contains("SECRET_CANARY_HYB"));
                JSONObject rpcBody = new JSONObject(req.body);
                JSONArray recs = rpcBody.getJSONArray("p_records");
                String idemp = recs.getJSONObject(0).getString("idempotencyKey");
                return new MockResponse(200,
                        "[{\"idempotencyKey\":\"" + idemp + "\",\"status\":\"SYNCED\",\"serverId\":\"srv-hyb-1\",\"used\":false}]");
            }
            return new MockResponse(404, "{\"error\":\"UNEXPECTED_PATH\"}");
        };

        SyncResult res = Sync.flush(ctx);
        assertTrue(res.ok);
        boolean sawHeartbeat = false, sawBatch = false;
        for (CapturedRequest r : captured) {
            if ("/api/v1/reader/heartbeat".equals(r.path)) sawHeartbeat = true;
            if (r.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) sawBatch = true;
        }
        assertTrue(sawHeartbeat);
        assertTrue(sawBatch);
    }

    @Test
    public void mainActivityActivatesProjectViaKeyGenThreeFieldDialog() throws Exception {
        responder = req -> {
            if ("/api/v1/reader/activate".equals(req.path)) {
                return new MockResponse(200,
                        "{\"status\":\"activated\",\"project_id\":\"proj-ui-1\",\"project_name\":\"UI Store\","
                                + "\"installation_id\":\"inst-ui-99\",\"device_credential\":\"cred-ui-secret\","
                                + "\"key_type\":\"reader\",\"key_type_name\":\"Reader Key\","
                                + "\"permissions\":[\"read\",\"device_access\"]}");
            }
            if ("/api/v1/reader/heartbeat".equals(req.path)) {
                return new MockResponse(200, "{\"status\":\"ok\",\"project_id\":\"proj-ui-1\",\"project_name\":\"UI Store\"}");
            }
            return new MockResponse(200, "{}");
        };

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        act.findViewById(R.id.btnAddFirst).performClick();
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog addDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(addDlg);
        ((EditText) addDlg.findViewById(R.id.etPName)).setText("UI Store");
        ((EditText) addDlg.findViewById(R.id.etPUrl)).setText(baseUrl + "/api/v1");
        ((EditText) addDlg.findViewById(R.id.etPKey)).setText("NXR-UIKEY-ABCD-5678");
        addDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();

        long deadline = System.currentTimeMillis() + 4000L;
        while (System.currentTimeMillis() < deadline && Projects.all(ctx).isEmpty()) {
            Thread.sleep(30);
            ShadowLooper.shadowMainLooper().idle();
        }
        ShadowLooper.shadowMainLooper().idle();

        List<Project> saved = Projects.all(ctx);
        assertEquals(1, saved.size());
        Project created = saved.get(0);
        assertEquals("proj-ui-1", created.backendProjectId);
        assertEquals("UI Store", created.canonicalProjectName);
        assertEquals("inst-ui-99", created.installationId);
        assertEquals("cred-ui-secret", created.deviceCredential);
        assertEquals("reader", created.keyTypeId);
        assertEquals("Reader Key", created.keyTypeName);
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey("NXR-UIKEY-ABCD-5678")));

        String inspected = DashboardDialogs.formatCanonicalIdentityBody(act, created);
        assertTrue(inspected.contains("UI Store"));
        assertTrue(inspected.contains("Reader Key"));
        assertTrue(inspected.contains("inst-ui-99"));
        assertTrue(inspected.contains("read,device_access"));
        ctrl.pause().stop().destroy();
    }

    @Test
    public void nestedKeyGenErrorsAndHybridPoolerQueryUriParsedSafely() throws Exception {
        // Hybrid Key-Gen endpoint carrying a Pooler postgres:// URI in ?supabase_url=
        SupabasePoolerConfig hybPooler = SupabasePoolerConfig.parse(
                "https://keygen.nexora.example/api/v1?supabase_url=postgresql%3A%2F%2Fpostgres.abcdefghij12345%3ASUPER_SECRET_DB_PASS%40aws-0-ap-southeast-1.pooler.supabase.com%3A6543%2Fpostgres",
                false);
        assertEquals(SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API, hybPooler.type);
        assertEquals("https://keygen.nexora.example", hybPooler.httpsBaseUrl);
        assertEquals("https://abcdefghij12345.supabase.co", hybPooler.targetSupabaseUrl);
        assertEquals("abcdefghij12345", hybPooler.supabaseProjectRef);

        // Authoritative NexOra-Database-key-Gen errors.py nested envelope:
        // {"error":{"code":"...","message":"...","request_id":"...","details":{...}}}
        responder = req -> new MockResponse(410,
                "{\"error\":{\"code\":\"KEY_ALREADY_USED\",\"message\":\"Reader key consumed\","
                        + "\"request_id\":\"req-kg-1\",\"details\":{}}}");
        ReaderActivation.Result usedRes = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", "KEY-NESTED-USED-1111", "", "", "dev-1", "", "Alpha");
        assertEquals(ReaderActivation.Status.KEY_ALREADY_USED, usedRes.status);
        assertEquals("KEY_ALREADY_USED", usedRes.errorCode);

        // Nested 429 with details.retry_after_seconds (without HTTP Retry-After header)
        responder = req -> new MockResponse(429,
                "{\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Slow down\","
                        + "\"request_id\":\"req-kg-2\",\"details\":{\"retry_after_seconds\":75}}}");
        ReaderActivation.Result rlNested = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", "KEY-NESTED-RL-2222", "", "", "dev-1", "", "Alpha");
        assertEquals(ReaderActivation.Status.RATE_LIMITED, rlNested.status);
        assertEquals(75, rlNested.retryAfterSeconds);

        // HTTP 422 FastAPI validation_error: supabase_url field error -> INVALID_ENDPOINT
        responder = req -> new MockResponse(422,
                "{\"error\":{\"code\":\"validation_error\",\"message\":\"Validation failed\","
                        + "\"details\":{\"fields\":{\"supabase_url\":\"Must be HTTPS Supabase URL\"}}}}");
        ReaderActivation.Result valSupa = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", "KEY-VAL-SUPA-3333", "", "", "dev-1", "", "Alpha");
        assertEquals(ReaderActivation.Status.INVALID_ENDPOINT, valSupa.status);

        // HTTP 422 FastAPI validation_error: project_name field error -> PROJECT_NAME_MISMATCH
        responder = req -> new MockResponse(422,
                "{\"error\":{\"code\":\"validation_error\",\"message\":\"Validation failed\","
                        + "\"details\":{\"fields\":{\"project_name\":\"Project name invalid\"}}}}");
        ReaderActivation.Result valProj = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", "KEY-VAL-PROJ-4444", "", "", "dev-1", "", "Alpha");
        assertEquals(ReaderActivation.Status.PROJECT_NAME_MISMATCH, valProj.status);

        // PROJECT_NAME_MISMATCH & READER_NAME_NOT_CONFIGURED direct error codes
        responder = req -> new MockResponse(403,
                "{\"error\":{\"code\":\"PROJECT_NAME_MISMATCH\",\"message\":\"Mismatch\",\"details\":{}}}");
        assertEquals(ReaderActivation.Status.PROJECT_NAME_MISMATCH,
                ReaderActivation.activateOneTimeProject(
                        ctx, baseUrl + "/api/v1", "KEY-MISMATCH-5555", "", "", "dev-1", "", "Alpha").status);

        responder = req -> new MockResponse(422,
                "{\"error\":{\"code\":\"READER_NAME_NOT_CONFIGURED\",\"message\":\"Missing reader name\",\"details\":{}}}");
        assertEquals(ReaderActivation.Status.READER_NAME_NOT_CONFIGURED,
                ReaderActivation.activateOneTimeProject(
                        ctx, baseUrl + "/api/v1", "KEY-NONAME-6666", "", "", "dev-1", "", "Alpha").status);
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
