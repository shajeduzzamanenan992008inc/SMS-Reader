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
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Phase 2.8 Final Production Certification Test Suite:
 * - Authoritative server-driven Universal Key fallback (`reader` / `device` / `custom(device_access)`
 *   vs all 18 non-reader types denied without `device_access`)
 * - Strict one-time permanence vs non-one-time (`ACTIVE`, `max_devices > 1`, `can_regenerate`)
 *   reusable lifecycle preservation
 * - Failed activations never consume/burn keys locally
 * - Concurrent one-time activation & idempotent recovery nonce after lost response
 * - Encrypted standalone Universal Key persistence & 410/403 revocation fail-closed during Sync
 * - MainActivity 3-field dialog activation with Universal Key (>100 char & DEV key)
 * - Offline Room queue durability, partial batch ack retry, deleted-project quarantine, & bn/en/ar RTL
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase28ProductionCertificationTest {

    private interface MockResponder {
        MockResponse handle(CapturedRequest req) throws Exception;
    }

    private static final class MockResponse {
        final int status;
        final String body;
        final boolean dropConnection;

        MockResponse(int status, String body) {
            this(status, body, false);
        }

        MockResponse(int status, String body, boolean dropConnection) {
            this.status = status;
            this.body = body;
            this.dropConnection = dropConnection;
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

        serverSocket = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"));
        running = true;
        Thread t = new Thread(this::serveLoop, "p28-mock-platform");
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
            try {
                final Socket client = serverSocket.accept();
                Thread worker = new Thread(() -> {
                    try (Socket s = client) {
                        handleHttp(s);
                    } catch (IOException ignored) { }
                }, "p28-mock-conn");
                worker.setDaemon(true);
                worker.start();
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
        if (mr.dropConnection) {
            return;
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
    public void universalKeyFallbackAuthorizesDeviceAndCustomWithDeviceAccessWhileDenyingNonDeviceTypes() {
        // 1. Device key (status=active -> /reader/activate returns 400 KEY_INVALID_STATE) falls back cleanly
        responder = req -> {
            if ("/api/v1/reader/activate".equals(req.path)) {
                return new MockResponse(400,
                        "{\"error\":{\"code\":\"KEY_INVALID_STATE\",\"message\":\"Reader key is not in a redeemable state (active).\"}}");
            }
            if ("/api/v1/access/authenticate".equals(req.path)) {
                JSONObject b = new JSONObject(req.body);
                assertEquals("device_access", b.getString("permission"));
                return new MockResponse(200,
                        "{\"authenticated\":true,\"project\":{\"id\":\"proj-dev-1\",\"name\":\"Device Shop\"},"
                                + "\"key\":{\"id\":\"key-dev-1\",\"hint\":\"NXR-***-DEV1\",\"fingerprint\":\"fp_dev_1\","
                                + "\"type\":\"device\",\"type_name\":\"Device Key\","
                                + "\"permissions\":[\"read\",\"device_access\"],\"expires_at\":null},"
                                + "\"device\":{\"id\":\"dev-uuid-1\"}}");
            }
            return new MockResponse(404, "{}");
        };

        String devKey = "NXR-DEV-ABCD-EFGH-2345";
        ReaderActivation.Result devRes = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", devKey, "", "", "android-inst-1", "", "Device Shop");
        assertTrue(devRes.isActivated());
        assertEquals("device", devRes.keyTypeId);
        assertEquals("ACTIVE", devRes.keyStatus);
        assertEquals("", devRes.deviceCredential);
        assertFalse("Reusable device key must NOT be locked in local one-time ledger",
                Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey(devKey)));

        // Mismatched expectedProjectName on active device key fails closed
        ReaderActivation.Result mismatch = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", devKey, "", "", "android-inst-1", "", "Wrong Store");
        assertEquals(ReaderActivation.Status.PROJECT_NAME_MISMATCH, mismatch.status);
        assertEquals("Device Shop", mismatch.backendProjectName);

        // 2. All 18 non-device/non-reader built-in key types without `device_access` fail closed with PERMISSION_DENIED
        String[] deniedBuiltInTypes = {
                "license", "api", "admin", "service", "webhook", "user", "temporary",
                "custom", "oauth_client", "enterprise", "trial", "subscription",
                "sandbox", "production", "developer", "partner", "access_token", "ai_service"
        };
        for (int i = 0; i < deniedBuiltInTypes.length; i++) {
            final String typeId = deniedBuiltInTypes[i];
            responder = req -> {
                if ("/api/v1/reader/activate".equals(req.path)) {
                    return new MockResponse(400, "{\"error\":{\"code\":\"KEY_INVALID_STATE\"}}");
                }
                if ("/api/v1/access/authenticate".equals(req.path)) {
                    return new MockResponse(403,
                            "{\"error\":{\"code\":\"PERMISSION_DENIED\",\"message\":\"Type " + typeId + " lacks device_access\"}}");
                }
                return new MockResponse(404, "{}");
            };
            String testKey = "NXR-TYPE-" + i + "-ABCD-9999";
            ReaderActivation.Result denied = ReaderActivation.activateOneTimeProject(
                    ctx, baseUrl + "/api/v1", testKey, "", "", "android-inst-1", "", "Device Shop");
            assertEquals("Expected PERMISSION_DENIED for " + typeId,
                    ReaderActivation.Status.PERMISSION_DENIED, denied.status);
            assertFalse("Denied key must not be recorded consumed for " + typeId,
                    Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey(testKey)));
        }

        // 3. Custom key explicitly granted `device_access` is authorized cleanly
        responder = req -> {
            if ("/api/v1/reader/activate".equals(req.path)) {
                return new MockResponse(400, "{\"error\":{\"code\":\"KEY_INVALID_STATE\"}}");
            }
            return new MockResponse(200,
                    "{\"authenticated\":true,\"project\":{\"id\":\"proj-cust-1\",\"name\":\"Custom POS\"},"
                            + "\"key\":{\"id\":\"key-c-1\",\"hint\":\"NXR-***-CUST\",\"fingerprint\":\"fp_c_1\","
                            + "\"type\":\"custom_pos_reader\",\"type_name\":\"Custom POS Reader\","
                            + "\"permissions\":[\"read\",\"device_access\"]},"
                            + "\"device\":{\"id\":\"dev-cust-1\"}}");
        };
        ReaderActivation.Result customOk = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", "CUST-POS-READER-8888", "", "", "android-inst-1", "", "Custom POS");
        assertTrue(customOk.isActivated());
        assertEquals("custom_pos_reader", customOk.keyTypeId);
        assertEquals("ACTIVE", customOk.keyStatus);
    }

    @Test
    public void failedActivationsNeverConsumeKeyAndOneTimeLockSurvivesProjectDelete() throws Exception {
        // Authoritative one-time detection honors server metadata
        JSONObject nonOneTimeMeta = new JSONObject("{\"one_time\":false,\"lifecycle\":{\"can_regenerate\":true}}");
        assertFalse(ReaderActivation.isAuthoritativeOneTimeResult(nonOneTimeMeta, "custom", "ACTIVE"));
        JSONObject multiDeviceMeta = new JSONObject("{\"device_policy\":{\"max_devices\":3}}");
        assertFalse(ReaderActivation.isAuthoritativeOneTimeResult(multiDeviceMeta, "device", "ACTIVE"));
        assertTrue(ReaderActivation.isAuthoritativeOneTimeResult(new JSONObject(), "reader", ""));

        // Network drop during /reader/activate must NOT consume the key locally
        String key = "NXR-RETRY-SAFE-2222";
        responder = req -> new MockResponse(200, "", true);
        ReaderActivation.Result netErr = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", key, "", "", "dev-1", "", "Alpha Shop");
        assertEquals(ReaderActivation.Status.NETWORK_ERROR, netErr.status);
        assertFalse(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey(key)));

        // Project mismatch error must NOT consume the key locally
        responder = req -> new MockResponse(403, "{\"error\":{\"code\":\"PROJECT_NAME_MISMATCH\"}}");
        ReaderActivation.Result nameErr = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", key, "", "", "dev-1", "", "Wrong Name");
        assertEquals(ReaderActivation.Status.PROJECT_NAME_MISMATCH, nameErr.status);
        assertFalse(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey(key)));

        // Subsequent valid attempt succeeds and marks reader key permanently consumed
        responder = req -> new MockResponse(200,
                "{\"status\":\"activated\",\"project_id\":\"proj-1\",\"project_name\":\"Alpha Shop\","
                        + "\"installation_id\":\"inst-1\",\"device_credential\":\"cred-1\"}");
        ReaderActivation.Result ok = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", key, "", "", "dev-1", "", "Alpha Shop");
        assertTrue(ok.isActivated());
        assertEquals("USED", ok.keyStatus);
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey(key)));

        // Adding and deleting the project does NOT unlock the consumed one-time key
        Project p = new Project("p_local_1", "Alpha Shop", ok.canonicalInput, "", 0, "");
        p.backendProjectId = ok.backendProjectId;
        p.deviceCredential = ok.deviceCredential;
        p.keyPlatformUrl = ok.keyPlatformUrl;
        p.connectionType = ok.connectionType.wireName;
        p.keyFingerprint = ok.keyFingerprint;
        Projects.add(ctx, p);
        Projects.remove(ctx, "p_local_1");

        ReaderActivation.Result replayAfterDelete = ReaderActivation.activateOneTimeProject(
                ctx, baseUrl + "/api/v1", key, "", "", "dev-1", "", "Alpha Shop");
        assertEquals(ReaderActivation.Status.KEY_ALREADY_USED, replayAfterDelete.status);
    }

    @Test
    public void concurrentActivationAndLostResponseNonceRecovery() throws Exception {
        final AtomicBoolean redeemed = new AtomicBoolean(false);
        responder = req -> {
            if ("/api/v1/reader/activate".equals(req.path)) {
                if (redeemed.compareAndSet(false, true)) {
                    return new MockResponse(200,
                            "{\"status\":\"activated\",\"project_id\":\"proj-race\",\"project_name\":\"Race Shop\","
                                    + "\"installation_id\":\"inst-race\",\"device_credential\":\"cred-race\"}");
                }
                return new MockResponse(410, "{\"error\":{\"code\":\"KEY_ALREADY_USED\"}}");
            }
            return new MockResponse(404, "{}");
        };

        final List<ReaderActivation.Result> results = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch startGate = new CountDownLatch(1);
        final CountDownLatch doneGate = new CountDownLatch(2);
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            new Thread(() -> {
                try {
                    startGate.await(2, TimeUnit.SECONDS);
                    results.add(ReaderActivation.activateOneTimeProject(
                            null, baseUrl + "/api/v1", "NXR-CONCURRENT-8888", "", "", "dev-" + idx, "", "Race Shop"));
                } catch (Exception ignored) {
                } finally {
                    doneGate.countDown();
                }
            }).start();
        }
        startGate.countDown();
        assertTrue(doneGate.await(5, TimeUnit.SECONDS));
        assertEquals(2, results.size());
        int okCount = 0;
        int usedCount = 0;
        for (ReaderActivation.Result r : results) {
            if (r.isActivated()) okCount++;
            else if (r.status == ReaderActivation.Status.KEY_ALREADY_USED) usedCount++;
        }
        assertEquals(1, okCount);
        assertEquals(1, usedCount);

        // Supabase lost HTTP response -> idempotent recovery with same nonce
        final AtomicInteger rpcAttempt = new AtomicInteger(0);
        final List<String> seenProofs = new CopyOnWriteArrayList<>();
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/preflight_nexora_reader_key")) {
                return new MockResponse(200,
                        "{\"ok\":true,\"project_id\":\"proj-supa-rec\",\"project_name\":\"Supa Shop\","
                                + "\"reader_name\":\"Counter A\",\"schema_version\":7,"
                                + "\"key_status\":\"UNUSED\",\"activation_status\":\"ACTIVE\"}");
            }
            if (req.path.endsWith("/rest/v1/rpc/inspect_and_init_nexora_schema")) {
                return new MockResponse(200,
                        "{\"ok\":true,\"schema_version\":7,\"identity\":{\"project_id\":\"proj-supa-rec\","
                                + "\"project_name\":\"Supa Shop\",\"reader_id\":null,\"reader_name\":null,"
                                + "\"reader_key_id\":null,\"activation_status\":\"ACTIVE\",\"key_status\":\"UNBOUND\","
                                + "\"database_provider\":\"SUPABASE_TRANSACTION_POOLER\",\"schema_version\":7}}");
            }
            if (req.path.endsWith("/rest/v1/rpc/consume_nexora_reader_key")) {
                JSONObject b = new JSONObject(req.body);
                seenProofs.add(b.optString("p_recovery_proof", ""));
                if (rpcAttempt.incrementAndGet() == 1) {
                    return new MockResponse(504, "{\"error\":\"GATEWAY_TIMEOUT\"}"); // Simulate lost response / upstream timeout after commit
                }
                return new MockResponse(200,
                        "[{\"activated\":true,\"project_id\":\"proj-supa-rec\",\"project_name\":\"Supa Shop\","
                                + "\"reader_id\":\"rdr-1\",\"reader_name\":\"Counter A\",\"reader_key_id\":\"rk-1\",\"recovered\":true,"
                                + "\"schema_version\":7,\"key_status\":\"USED\",\"activation_status\":\"ACTIVE\"}]");
            }
            return new MockResponse(404, "{}");
        };

        String supaKey = "NXR-RECOVER-4444";
        SupabasePoolerConfig supaCfg = SupabasePoolerConfig
                .parse("https://abcdefghij12345.supabase.co", true)
                .withHttpsOverrideForTesting(baseUrl);
        String recoveryFp = Projects.fingerprintReaderKey(supaKey);
        ReaderActivation.Result dropped = ReaderActivation.activateWithConfig(
                ctx, supaCfg, supaKey, "", "supa_jwt_rec", "dev-rec", "", "Supa Shop");
        assertEquals(ReaderActivation.Status.NETWORK_ERROR, dropped.status);
        String pendingNonce = Projects.peekPendingActivationNonce(ctx, baseUrl, recoveryFp);
        assertFalse("Pending recovery nonce must persist after lost response", pendingNonce.isEmpty());

        ReaderActivation.Result recovered = ReaderActivation.activateWithConfig(
                ctx, supaCfg, supaKey, "", "supa_jwt_rec", "dev-rec", "", "Supa Shop");
        assertTrue(recovered.isActivated());
        assertTrue(recovered.recovered);
        assertEquals(2, seenProofs.size());
        assertEquals(pendingNonce, seenProofs.get(0));
        assertEquals(pendingNonce, seenProofs.get(1));
        assertEquals("", Projects.peekPendingActivationNonce(ctx, baseUrl, recoveryFp));
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, recoveryFp));
    }

    @Test
    public void standaloneUniversalKeyPersistsEncryptedAndFailsClosedOnRevocation() throws Exception {
        Project p = new Project("proj_univ_1", "Universal Store", baseUrl + "/api/v1", "NXR-DEV-STANDALONE-7777", 0, "");
        p.canonicalProjectName = "Universal Store";
        p.backendProjectId = "proj-univ-uuid";
        p.installationId = "dev-bound-1";
        p.keyPlatformUrl = baseUrl;
        p.effectiveHttpsUrl = baseUrl;
        p.connectionType = SupabasePoolerConfig.ConnectionType.NEXORA_KEYGEN_API.wireName;
        p.keyTypeId = "device";
        p.keyTypeName = "Device Key";
        p.keyPermissions = "read,device_access";
        p.keyStatus = "ACTIVE";
        p.keyFingerprint = Projects.fingerprintReaderKey("NXR-DEV-STANDALONE-7777");
        Projects.add(ctx, p);

        // Verify cold reload keeps universal key in encrypted vault only, NEVER SharedPreferences XML
        String metaXml = Prefs.sp(ctx).getString("projects_meta_v2", "");
        assertFalse(metaXml.contains("NXR-DEV-STANDALONE-7777"));
        assertFalse(metaXml.contains(baseUrl));

        Projects.resetCacheForTesting();
        Project reloaded = Projects.findById(ctx, "proj_univ_1");
        assertNotNull(reloaded);
        assertTrue(reloaded.hasUniversalPlatformCredential());
        assertTrue(reloaded.hasProjectScopedAuth());
        assertEquals(BackendAuthorization.AuthStatus.AUTHORIZED_PROJECT_SCOPED, BackendAuthorization.evaluate(reloaded));

        // Healthy Universal Key sync checks /api/v1/access/authenticate
        responder = req -> {
            assertEquals("/api/v1/access/authenticate", req.path);
            JSONObject body = new JSONObject(req.body);
            assertEquals("NXR-DEV-STANDALONE-7777", body.getString("key"));
            assertEquals("device_access", body.getString("permission"));
            return new MockResponse(200,
                    "{\"authenticated\":true,\"project\":{\"id\":\"proj-univ-uuid\",\"name\":\"Universal Store\"},"
                            + "\"key\":{\"id\":\"k-u1\",\"type\":\"device\",\"type_name\":\"Device Key\","
                            + "\"permissions\":[\"read\",\"device_access\"]},\"device\":{\"id\":\"dev-bound-1\"}}");
        };
        SyncResult okSync = Sync.flush(ctx);
        assertTrue("Expected ok sync, got: " + okSync.message, okSync.ok);

        // Revoked key (410 KEY_REVOKED) wipes encrypted key & marks REAUTH_REQUIRED
        responder = req -> new MockResponse(410, "{\"error\":{\"code\":\"KEY_REVOKED\"}}");
        SyncResult revSync = Sync.flush(ctx);
        assertFalse(revSync.ok);
        assertTrue(revSync.message.contains("KEY_REVOKED"));

        Projects.resetCacheForTesting();
        Project revoked = Projects.findById(ctx, "proj_univ_1");
        assertNotNull(revoked);
        assertTrue(revoked.requiresReauth);
        assertEquals("", revoked.key);
        assertEquals("KEY_REVOKED", revoked.lastError);

        int callsBefore = captured.size();
        SyncResult blockedSync = Sync.flush(ctx);
        assertFalse(blockedSync.ok);
        assertTrue(blockedSync.message.contains(BackendAuthorization.CODE_REAUTH_REQUIRED));
        assertEquals(callsBefore, captured.size());
    }

    @Test
    public void mainActivityDialogAcceptsLongUniversalKeyViaFallbackWithoutConsumingOneTimeLedger() throws Exception {
        final String longDevKey = "NXR-DEV-0123456789ABCDEF-0123456789ABCDEF-0123456789ABCDEF-0123456789ABCDEF-0123456789ABCDEF-0123456789ABCDEF";
        assertTrue(longDevKey.length() > 100 && longDevKey.length() <= 200);

        responder = req -> {
            if ("/api/v1/access/authenticate".equals(req.path)) {
                return new MockResponse(200,
                        "{\"authenticated\":true,\"project\":{\"id\":\"proj-ui-dev\",\"name\":\"UI Device Store\"},"
                                + "\"key\":{\"id\":\"key-ui-dev\",\"hint\":\"NXR-***-CDEF\",\"fingerprint\":\"fp_ui_dev\","
                                + "\"type\":\"device\",\"type_name\":\"Device Key\","
                                + "\"permissions\":[\"read\",\"device_access\"]},"
                                + "\"device\":{\"id\":\"dev-ui-99\"}}");
            }
            return new MockResponse(404, "{}");
        };

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        act.findViewById(R.id.btnAddFirst).performClick();
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog addDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(addDlg);
        ((EditText) addDlg.findViewById(R.id.etPName)).setText("UI Device Store");
        ((EditText) addDlg.findViewById(R.id.etPUrl)).setText(baseUrl + "/api/v1");
        ((EditText) addDlg.findViewById(R.id.etPKey)).setText(longDevKey);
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
        assertEquals("device", created.keyTypeId);
        assertEquals("ACTIVE", created.keyStatus);
        assertTrue(created.hasUniversalPlatformCredential());
        assertFalse(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey(longDevKey)));
        ctrl.pause().stop().destroy();
    }

    @Test
    public void offlineQueueRetryIdempotencyDeletionQuarantineAndMultilingualRtl() throws Exception {
        Project p = new Project("proj_off_1", "Offline Shop", baseUrl, "", 1, "bkash");
        p.canonicalProjectName = "Offline Shop";
        p.backendProjectId = "proj-off-uuid";
        p.authToken = "supa_jwt_off_1";
        p.keyFingerprint = "fp_off_1";
        p.effectiveHttpsUrl = baseUrl;
        p.databaseProvider = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        p.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        p.schemaVersion = 7;
        p.schemaCheckStatus = "VERIFIED";
        p.lastValidatedAt = System.currentTimeMillis();
        Projects.add(ctx, p);

        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 1,250.00 from 01711112222. TrxID P28TRX0001. Balance Tk 5000.00.",
                1700000090000L, 1));
        assertFalse(Sync.ingest(ctx, "bKash",
                "Your bKash OTP is 554433. Never share PIN.",
                1700000091000L, 1));

        // Only the payment record enters local storage; OTP is rejected
        List<Sms> stored = Store.all(ctx);
        assertEquals(1, stored.size());
        String initialIdempKey = stored.get(0).idempotencyKey;

        // Batch upload loses ACK once -> record moves to RETRY_REQUIRED preserving identical idempotencyKey
        final List<String> batchKeys = new CopyOnWriteArrayList<>();
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                JSONObject b = new JSONObject(req.body);
                JSONArray recs = b.getJSONArray("p_records");
                batchKeys.add(recs.getJSONObject(0).getString("idempotencyKey"));
                return new MockResponse(200, "[]"); // Simulate missing ack / partial batch response
            }
            return new MockResponse(200, "{\"ok\":true}");
        };
        Sync.flush(ctx);
        List<Sms> afterMissingAck = Store.all(ctx);
        assertEquals(Sms.SyncLifecycle.RETRY_REQUIRED, afterMissingAck.get(0).lifecycle);
        assertTrue(afterMissingAck.get(0).canEnterUploadQueue());

        // Replay returns DUPLICATE_SYNCED -> cleans raw payload cleanly and completes upload
        responder = req -> {
            if (req.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                JSONObject b = new JSONObject(req.body);
                JSONArray recs = b.getJSONArray("p_records");
                String key = recs.getJSONObject(0).getString("idempotencyKey");
                batchKeys.add(key);
                return new MockResponse(200,
                        "[{\"idempotencyKey\":\"" + key + "\",\"status\":\"DUPLICATE_SYNCED\",\"serverId\":\"srv-p28-1\",\"used\":false}]");
            }
            return new MockResponse(200, "{\"ok\":true}");
        };
        SyncResult okReplay = Sync.flush(ctx);
        assertTrue(okReplay.ok);
        assertEquals(2, batchKeys.size());
        assertEquals(initialIdempKey, batchKeys.get(0));
        assertEquals(initialIdempKey, batchKeys.get(1));
        List<Sms> afterClean = Store.all(ctx);
        assertEquals(Sms.SYNC_UPLOADED, afterClean.get(0).syncState);
        assertEquals("", afterClean.get(0).body);

        // Deleting project quarantines remaining pending records permanently
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 200.00 from 01722223333. TrxID P28TRX0002.",
                1700000095000L, 1));
        Projects.remove(ctx, "proj_off_1");
        assertTrue(Projects.isDeleted(ctx, "proj_off_1"));
        boolean foundQuarantined = false;
        for (Sms item : Store.all(ctx)) {
            if ("P28TRX0002".equals(item.trx)) {
                assertEquals(Sms.SyncLifecycle.DELETED_PROJECT, item.lifecycle);
                assertFalse(item.canEnterUploadQueue());
                foundQuarantined = true;
            }
        }
        assertTrue(foundQuarantined);

        // Verify runtime localization for bn, en, and RTL ar
        LocaleManager.setLanguageAndApply(ctx, "bn");
        Context bnCtx = LocaleManager.wrap(ctx);
        assertFalse(LocaleManager.isRtl(bnCtx));
        assertEquals("লেনদেন", bnCtx.getString(R.string.nav_sms));

        LocaleManager.setLanguageAndApply(ctx, "ar");
        Context arCtx = LocaleManager.wrap(ctx);
        assertTrue(LocaleManager.isRtl(arCtx));

        LocaleManager.setLanguageAndApply(ctx, "en");
        Context enCtx = LocaleManager.wrap(ctx);
        assertFalse(LocaleManager.isRtl(enCtx));
        assertEquals("Transactions", enCtx.getString(R.string.nav_sms));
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
