package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.TextView;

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
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Phase 2.5 Gap-Closure Verification Suite:
 * 1. Encrypted Supabase Auth session persistence, password sign-in, email sign-up confirmation,
 *    automatic single 401 refresh-token retry in Api.postSupabaseRpc, and sign-out cleanup.
 * 2. Read-only `preflight_nexora_reader_key` enforcement for PROJECT_NAME_MISMATCH and
 *    READER_NAME_NOT_CONFIGURED prior to calling `consume_nexora_reader_key`.
 * 3. Deep `inspect_and_init_nexora_schema` diagnostics (types, nullable, constraints, indexes)
 *    and canonical server `reader_id` / `reader_name` mismatch fail-closed gating.
 * 4. Transaction-type DashboardFilter + MainActivity Cloud Auth UI chip/card & dialog wiring.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase25GapClosureTest {

    private static final class CapturedHttp {
        final String path;
        final String query;
        final String authHeader;
        final String apiKeyHeader;
        final String body;

        CapturedHttp(String path, String query, String authHeader, String apiKeyHeader, String body) {
            this.path = path;
            this.query = query;
            this.authHeader = authHeader;
            this.apiKeyHeader = apiKeyHeader;
            this.body = body;
        }
    }

    private Context ctx;
    private ServerSocket serverSocket;
    private volatile boolean serverRunning;
    private String baseUrl;
    private final List<CapturedHttp> requests = new CopyOnWriteArrayList<>();

    private final AtomicInteger consumeCallCount = new AtomicInteger(0);
    private final AtomicInteger identityCallCount = new AtomicInteger(0);
    private volatile boolean forceReaderNameMissingInPreflight = false;
    private volatile boolean requireRefreshedJwtForIdentity = false;
    private volatile String schemaResponseMode = "VALID"; // VALID | INVALID_DEEP | READER_MISMATCH

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        SupabaseAuthManager.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        Store.resetCacheForTesting();
        SupabaseAuthManager.resetCacheForTesting();
        NexoraDatabase.closeAndResetForTesting(ctx, true);
        Api.setAllowLoopbackForTesting(true);
        Api.initAuthContext(ctx);
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();

        requests.clear();
        consumeCallCount.set(0);
        identityCallCount.set(0);
        forceReaderNameMissingInPreflight = false;
        requireRefreshedJwtForIdentity = false;
        schemaResponseMode = "VALID";

        serverSocket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        serverRunning = true;
        Thread serverThread = new Thread(this::serveLoop, "phase25-mock-server");
        serverThread.setDaemon(true);
        serverThread.start();
        baseUrl = "http://127.0.0.1:" + serverSocket.getLocalPort();
    }

    @After
    public void tearDown() {
        serverRunning = false;
        Api.setAllowLoopbackForTesting(false);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        SupabaseAuthManager.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
        Store.resetCacheForTesting();
        SupabaseAuthManager.resetCacheForTesting();
        NexoraDatabase.closeAndResetForTesting(ctx, true);
        if (serverSocket != null) {
            try { serverSocket.close(); } catch (IOException ignored) { }
        }
    }

    private void serveLoop() {
        while (serverRunning) {
            try (Socket client = serverSocket.accept()) {
                handleHttp(client);
            } catch (IOException ignored) {
                if (!serverRunning) break;
            }
        }
    }

    private void handleHttp(Socket client) throws IOException {
        BufferedInputStream in = new BufferedInputStream(client.getInputStream());
        String reqLine = readLine(in);
        if (reqLine == null || reqLine.isEmpty()) return;
        String[] parts = reqLine.split(" ");
        String target = parts.length > 1 ? parts[1] : "/";
        int qIdx = target.indexOf('?');
        String path = qIdx >= 0 ? target.substring(0, qIdx) : target;
        String query = qIdx >= 0 ? target.substring(qIdx + 1) : "";

        Map<String, String> headers = new HashMap<>();
        while (true) {
            String line = readLine(in);
            if (line == null || line.isEmpty()) break;
            int c = line.indexOf(':');
            if (c > 0) {
                headers.put(line.substring(0, c).trim().toLowerCase(Locale.US),
                        line.substring(c + 1).trim());
            }
        }
        int len = 0;
        if (headers.containsKey("content-length")) {
            try { len = Integer.parseInt(headers.get("content-length")); } catch (NumberFormatException ignored) { }
        }
        String body = readFixed(in, len);
        String authHdr = headers.getOrDefault("authorization", "");
        String apiKeyHdr = headers.getOrDefault("apikey", "");
        requests.add(new CapturedHttp(path, query, authHdr, apiKeyHdr, body));

        int code = 200;
        String resp = "{}";
        try {
            if ("/auth/v1/token".equals(path) && "grant_type=password".equals(query)) {
                JSONObject req = new JSONObject(body);
                String email = req.optString("email", "");
                resp = new JSONObject()
                        .put("access_token", "access-jwt-1")
                        .put("refresh_token", "refresh-tok-1")
                        .put("expires_in", 3600)
                        .put("user", new JSONObject().put("id", "uid-owner-1").put("email", email))
                        .toString();
            } else if ("/auth/v1/token".equals(path) && "grant_type=refresh_token".equals(query)) {
                JSONObject req = new JSONObject(body);
                if ("refresh-tok-1".equals(req.optString("refresh_token", ""))) {
                    resp = new JSONObject()
                            .put("access_token", "access-jwt-2")
                            .put("refresh_token", "refresh-tok-2")
                            .put("expires_in", 3600)
                            .put("user", new JSONObject().put("id", "uid-owner-1").put("email", "owner@nexora.example"))
                            .toString();
                } else {
                    code = 401;
                    resp = "{\"error\":\"invalid_grant\"}";
                }
            } else if ("/auth/v1/signup".equals(path)) {
                JSONObject req = new JSONObject(body);
                String email = req.optString("email", "");
                resp = new JSONObject()
                        .put("id", "uid-pending-2")
                        .put("email", email)
                        .toString();
            } else if ("/auth/v1/logout".equals(path)) {
                resp = "{}";
            } else if (path.endsWith("/rest/v1/rpc/verify_nexora_project_identity")) {
                identityCallCount.incrementAndGet();
                if (requireRefreshedJwtForIdentity && !"Bearer access-jwt-2".equals(authHdr)) {
                    code = 401;
                    resp = "{\"message\":\"JWT expired\"}";
                } else {
                    resp = new JSONObject()
                            .put("ok", true)
                            .put("project_id", "supa-proj-01")
                            .put("project_name", "Official Merchant Shop")
                            .toString();
                }
            } else if (path.endsWith("/rest/v1/rpc/preflight_nexora_reader_key")) {
                JSONObject req = new JSONObject(body);
                String expName = req.optString("p_expected_project_name", "").trim();
                if (forceReaderNameMissingInPreflight) {
                    resp = new JSONObject()
                            .put("ok", false)
                            .put("error_code", "READER_NAME_NOT_CONFIGURED")
                            .put("project_name", "Official Merchant Shop")
                            .toString();
                } else if (!expName.isEmpty() && !"Official Merchant Shop".equalsIgnoreCase(expName)) {
                    resp = new JSONObject()
                            .put("ok", false)
                            .put("error_code", "PROJECT_NAME_MISMATCH")
                            .put("project_name", "Official Merchant Shop")
                            .toString();
                } else {
                    resp = new JSONObject()
                            .put("ok", true)
                            .put("project_id", "supa-proj-01")
                            .put("project_name", "Official Merchant Shop")
                            .put("reader_name", "Desk Counter A")
                            .put("schema_version", 7)
                            .toString();
                }
            } else if (path.endsWith("/rest/v1/rpc/consume_nexora_reader_key")) {
                consumeCallCount.incrementAndGet();
                resp = new JSONArray().put(new JSONObject()
                        .put("activated", true)
                        .put("recovered", false)
                        .put("project_id", "supa-proj-01")
                        .put("project_name", "Official Merchant Shop")
                        .put("reader_id", "rdr-01")
                        .put("reader_name", "Desk Counter A")
                        .put("reader_key_id", "rk-01")
                        .put("activation_status", "ACTIVE")
                        .put("key_status", "USED")
                        .put("database_provider", "supabase_transaction_pooler")
                        .put("schema_version", 7)
                        .put("status", "USED")
                        .put("consumed_at", "2026-12-18T00:00:00Z")).toString();
            } else if (path.endsWith("/rest/v1/rpc/inspect_and_init_nexora_schema")) {
                if ("INVALID_DEEP".equals(schemaResponseMode)) {
                    resp = new JSONObject()
                            .put("ok", false)
                            .put("schema_version", 7)
                            .put("missing_tables", new JSONArray())
                            .put("missing_columns", new JSONArray())
                            .put("invalid_column_types", new JSONArray().put("nexora_payments.amount:integer"))
                            .put("nullable_violations", new JSONArray().put("nexora_payments.trx:nullable"))
                            .put("missing_constraints", new JSONArray().put("uq_nexora_payments_project_method_trx"))
                            .put("missing_indexes", new JSONArray().put("idx_nexora_payments_project_time"))
                            .toString();
                } else if ("READER_MISMATCH".equals(schemaResponseMode)) {
                    resp = new JSONObject()
                            .put("ok", true)
                            .put("schema_version", 7)
                            .put("identity", new JSONObject()
                                    .put("project_id", "supa-proj-01")
                                    .put("project_name", "Official Merchant Shop")
                                    .put("reader_id", "rdr-tampered-99")
                                    .put("reader_name", "Desk Counter A")
                                    .put("reader_key_id", "rk-01")
                                    .put("activation_status", "ACTIVE")
                                    .put("key_status", "USED")
                                    .put("database_provider", "supabase_transaction_pooler")
                                    .put("schema_version", 7))
                            .toString();
                } else {
                    resp = new JSONObject()
                            .put("ok", true)
                            .put("schema_version", 7)
                            .put("identity", new JSONObject()
                                    .put("project_id", "supa-proj-01")
                                    .put("project_name", "Official Merchant Shop")
                                    .put("reader_id", "rdr-01")
                                    .put("reader_name", "Desk Counter A")
                                    .put("reader_key_id", "rk-01")
                                    .put("activation_status", "ACTIVE")
                                    .put("key_status", "USED")
                                    .put("database_provider", "supabase_transaction_pooler")
                                    .put("schema_version", 7))
                            .toString();
                }
            }
        } catch (Exception e) {
            code = 400;
            resp = "{\"message\":\"BAD_REQUEST\"}";
        }

        byte[] outBytes = resp.getBytes(StandardCharsets.UTF_8);
        OutputStream out = client.getOutputStream();
        String hdr = "HTTP/1.1 " + code + " OK\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + outBytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(outBytes);
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
        }
        return (c == -1 && b.size() == 0) ? null : new String(b.toByteArray(), StandardCharsets.US_ASCII);
    }

    private static String readFixed(InputStream in, int len) throws IOException {
        if (len <= 0) return "";
        byte[] buf = new byte[len];
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) break;
            off += n;
        }
        return new String(buf, 0, off, StandardCharsets.UTF_8);
    }

    @Test
    public void supabaseAuthEncryptedSessionSignInRefreshRetryAndSignOut() throws Exception {
        // 1. Sign in -> stores encrypted session without plaintext tokens/email on disk
        SupabaseAuthManager.Session signedIn = SupabaseAuthManager.signInWithPassword(
                ctx, baseUrl, "sb_publishable_test_key", "owner@nexora.example", "SecretPass!123");
        assertTrue(signedIn.isSignedIn());
        assertEquals("access-jwt-1", signedIn.accessToken);
        assertEquals("refresh-tok-1", signedIn.refreshToken);

        File authFile = new File(ctx.getFilesDir(), "nexora_auth_session.enc");
        assertTrue(authFile.exists());
        String rawDisk = readFileAsString(authFile);
        assertFalse(rawDisk.contains("owner@nexora.example"));
        assertFalse(rawDisk.contains("access-jwt-1"));
        assertFalse(rawDisk.contains("refresh-tok-1"));
        assertFalse(rawDisk.contains("sb_publishable_test_key"));

        // 2. Process restart reload
        SupabaseAuthManager.resetCacheForTesting();
        SupabaseAuthManager.Session reloaded = SupabaseAuthManager.loadSession(ctx);
        assertTrue(reloaded.isSignedIn());
        assertEquals("owner@nexora.example", reloaded.email);

        // 3. Single 401 refresh-token retry in Api.postSupabaseRpc updates project token & passes apikey header
        Project proj = new Project("p_auth", "Official Merchant Shop", baseUrl, "", 1, "bkash");
        proj.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        proj.effectiveHttpsUrl = baseUrl;
        proj.backendProjectId = "supa-proj-01";
        proj.authToken = "access-jwt-1";
        proj.keyFingerprint = Projects.fingerprintReaderKey("RK-AUTH-01");
        Projects.add(ctx, proj);

        requireRefreshedJwtForIdentity = true;
        JSONObject idRes = Api.verifySupabaseIdentity(proj);
        assertTrue(idRes.optBoolean("ok", false));
        assertEquals(2, identityCallCount.get());
        assertEquals("access-jwt-2", SupabaseAuthManager.loadSession(ctx).accessToken);
        assertEquals("access-jwt-2", Projects.all(ctx).get(0).authToken);

        CapturedHttp retriedRpc = requests.get(requests.size() - 1);
        assertEquals("Bearer access-jwt-2", retriedRpc.authHeader);
        assertEquals("sb_publishable_test_key", retriedRpc.apiKeyHeader);

        // 4. Sign-out revokes session locally & deletes encrypted file
        SupabaseAuthManager.signOut(ctx);
        assertFalse(SupabaseAuthManager.loadSession(ctx).isSignedIn());
        assertFalse(authFile.exists());

        // 5. Sign-up pending email confirmation returns confirmationPending=true without active session
        SupabaseAuthManager.AuthResult signUpPending = SupabaseAuthManager.signUpWithEmail(
                ctx, baseUrl, "sb_publishable_test_key", "newuser@nexora.example", "Pass!12345");
        assertTrue(signUpPending.confirmationPending);
        assertFalse(signUpPending.session.isSignedIn());
    }

    @Test
    public void preflightProjectNameMismatchAndMissingReaderNameFailClosedWithoutConsumingKey() {
        String poolerUri = "postgresql://postgres.abcdefghijklmnop:DbPw99@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres";
        SupabasePoolerConfig cfg = SupabasePoolerConfig.parse(poolerUri, false)
                .withHttpsOverrideForTesting(baseUrl);

        // 1. Mismatched project name blocks BEFORE consume_nexora_reader_key
        ReaderActivation.Result nameMismatch = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-PREFLIGHT-01", "", "access-jwt-1", "dev-01", "", "Wrong Shop Name");
        assertEquals(ReaderActivation.Status.PROJECT_NAME_MISMATCH, nameMismatch.status);
        assertEquals("Official Merchant Shop", nameMismatch.backendProjectName);
        assertEquals(0, consumeCallCount.get());
        assertFalse(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey("RK-PREFLIGHT-01")));

        // 2. Missing reader_name on server blocks BEFORE consume_nexora_reader_key
        forceReaderNameMissingInPreflight = true;
        ReaderActivation.Result missingReader = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-PREFLIGHT-01", "", "access-jwt-1", "dev-01", "", "Official Merchant Shop");
        assertEquals(ReaderActivation.Status.READER_NAME_NOT_CONFIGURED, missingReader.status);
        assertEquals(0, consumeCallCount.get());
        assertFalse(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey("RK-PREFLIGHT-01")));

        // 3. Invalid schema BEFORE consumption aborts activation without consuming Reader Key
        forceReaderNameMissingInPreflight = false;
        schemaResponseMode = "INVALID_DEEP";
        ReaderActivation.Result schemaFailed = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-PREFLIGHT-01", "", "access-jwt-1", "dev-01", "", "Official Merchant Shop");
        assertEquals(ReaderActivation.Status.SCHEMA_VALIDATION_FAILED, schemaFailed.status);
        assertEquals(ReaderActivation.CODE_SCHEMA_INVALID, schemaFailed.errorCode);
        assertEquals(0, consumeCallCount.get());
        assertFalse(Projects.isReaderKeyLocallyConsumed(ctx, Projects.fingerprintReaderKey("RK-PREFLIGHT-01")));

        // 4. Exact normalized match + configured reader_name + valid schema passes in strict sequence:
        //    preflight_nexora_reader_key -> inspect_and_init_nexora_schema -> consume_nexora_reader_key
        schemaResponseMode = "VALID";
        int reqBeforeValid = requests.size();
        ReaderActivation.Result activated = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-PREFLIGHT-01", "", "access-jwt-1", "dev-01", "", "official merchant shop");
        assertTrue(activated.isActivated());
        assertEquals(1, consumeCallCount.get());
        assertEquals("Desk Counter A", activated.readerName);
        assertEquals("Official Merchant Shop", activated.backendProjectName);
        assertEquals(7, activated.schemaVersion);

        int preflightIdx = -1;
        int inspectIdx = -1;
        int consumeIdx = -1;
        for (int i = reqBeforeValid; i < requests.size(); i++) {
            String p = requests.get(i).path;
            if (p.endsWith("/rpc/preflight_nexora_reader_key")) preflightIdx = i;
            if (p.endsWith("/rpc/inspect_and_init_nexora_schema")) inspectIdx = i;
            if (p.endsWith("/rpc/consume_nexora_reader_key")) consumeIdx = i;
        }
        assertTrue(preflightIdx >= 0 && inspectIdx > preflightIdx && consumeIdx > inspectIdx);
    }

    @Test
    public void deepSchemaDiagnosticsAndIdentityMismatchBlockSync() throws Exception {
        JSONObject diagSample = new JSONObject()
                .put("missing_tables", new JSONArray().put("nexora_payments"))
                .put("missing_columns", new JSONArray().put("nexora_payments.trx"))
                .put("invalid_column_types", new JSONArray().put("nexora_payments.amount:integer"))
                .put("nullable_violations", new JSONArray().put("nexora_payments.trx:nullable"))
                .put("missing_constraints", new JSONArray().put("uq_nexora_payments_project_method_trx"))
                .put("missing_indexes", new JSONArray().put("idx_nexora_payments_project_time"));
        String summary = Sync.summarizeSchemaDiagnostics(diagSample);
        assertTrue(summary.contains("tables=[nexora_payments]"));
        assertTrue(summary.contains("types=[nexora_payments.amount:integer]"));
        assertTrue(summary.contains("nullable=[nexora_payments.trx:nullable]"));
        assertTrue(summary.contains("constraints=[uq_nexora_payments_project_method_trx]"));
        assertTrue(summary.contains("indexes=[idx_nexora_payments_project_time]"));

        Project p = new Project("p_deep", "Official Merchant Shop", baseUrl, "", 1, "bkash");
        p.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER.wireName;
        p.effectiveHttpsUrl = baseUrl;
        p.backendProjectId = "supa-proj-01";
        p.canonicalProjectName = "Official Merchant Shop";
        p.readerId = "rdr-01";
        p.readerName = "Desk Counter A";
        p.authToken = "access-jwt-1";
        p.keyFingerprint = Projects.fingerprintReaderKey("RK-DEEP-01");
        Projects.add(ctx, p);

        // 1. Deep schema violation throws SecurityException with diagnostics and marks FAILED
        schemaResponseMode = "INVALID_DEEP";
        SecurityException schemaErr = assertThrows(
                SecurityException.class, () -> Sync.verifySchemaAndIdentityNow(ctx, p));
        assertTrue(schemaErr.getMessage().contains(BackendAuthorization.CODE_SCHEMA_INVALID));
        assertTrue(schemaErr.getMessage().contains("nexora_payments.amount:integer"));
        assertEquals("FAILED", Projects.all(ctx).get(0).schemaCheckStatus);

        // 2. Mismatched server reader_id triggers IDENTITY_MISMATCH and blocks upload
        schemaResponseMode = "READER_MISMATCH";
        SecurityException idErr = assertThrows(
                SecurityException.class, () -> Sync.verifySchemaAndIdentityNow(ctx, p));
        assertTrue(idErr.getMessage().contains(BackendAuthorization.CODE_IDENTITY_MISMATCH));
        Project afterMismatch = Projects.all(ctx).get(0);
        assertEquals("MISMATCH", afterMismatch.schemaCheckStatus);
        assertTrue(afterMismatch.hasCanonicalIdentityMismatch());
        assertEquals(BackendAuthorization.AuthStatus.IDENTITY_MISMATCH, BackendAuthorization.evaluate(afterMismatch));

        // 3. Valid schema v7 + matching identity marks VERIFIED and clears mismatch
        schemaResponseMode = "VALID";
        assertTrue(Sync.verifySchemaAndIdentityNow(ctx, afterMismatch));
        Project verified = Projects.all(ctx).get(0);
        assertEquals("VERIFIED", verified.schemaCheckStatus);
        assertEquals(7, verified.schemaVersion);
        assertFalse(verified.hasCanonicalIdentityMismatch());
    }

    @Test
    public void dashboardFilterTransactionTypeAndMainActivityCloudAuthUiWork() throws Exception {
        DashboardFilter filter = new DashboardFilter();
        filter.transactionType = "CASH_OUT";

        Sms cashOut = new Sms("s1", "bKash", "raw", System.currentTimeMillis(),
                "bkash", "TRXCO100", 500.0, "01711", 1,
                Sms.OwnershipState.ASSIGNED, "p1", Sms.SYNC_PENDING, 1);
        cashOut.transactionType = "CASH_OUT";
        Sms received = new Sms("s2", "bKash", "raw", System.currentTimeMillis(),
                "bkash", "TRXRC100", 500.0, "01711", 1,
                Sms.OwnershipState.ASSIGNED, "p1", Sms.SYNC_PENDING, 1);
        received.transactionType = "PAYMENT_RECEIVED";

        assertTrue(filter.hasExtraFilters());
        assertTrue(filter.signature().contains("CASH_OUT"));
        assertTrue(filter.matches(ctx, cashOut, "", R.id.chipAll));
        assertFalse(filter.matches(ctx, received, "", R.id.chipAll));
        filter.reset();
        assertFalse(filter.hasExtraFilters());
        assertTrue(filter.matches(ctx, received, "", R.id.chipAll));

        MotionHelper.setReducedMotionForTesting(true);
        try {
            // Signed-out onboarding renders btnAuthLogin & signed-out status
            ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
            MainActivity act = ctrl.get();
            View btnAuthLogin = act.findViewById(R.id.btnAuthLogin);
            TextView tvAuthLogin = act.findViewById(R.id.tvAuthLogin);
            assertNotNull(btnAuthLogin);
            assertNotNull(tvAuthLogin);
            assertEquals(View.VISIBLE, btnAuthLogin.getVisibility());
            assertEquals(act.getString(R.string.btn_auth_sign_in), tvAuthLogin.getText().toString());

            // Clicking Settings Cloud Auth card opens Supabase Auth dialog cleanly
            View cardCloudAuth = act.findViewById(R.id.cardCloudAuth);
            assertNotNull(cardCloudAuth);
            act.findViewById(R.id.rowCloudAuth).performClick();
            ShadowLooper.shadowMainLooper().idle();
            Dialog dlg = ShadowDialog.getLatestDialog();
            assertNotNull(dlg);
            assertTrue(dlg.isShowing());
            dlg.dismiss();
            ctrl.pause().stop().destroy();

            // Saving an authenticated session renders masked email on Onboarding and ON badge in Settings
            SupabaseAuthManager.saveSession(ctx, new SupabaseAuthManager.Session(
                    baseUrl, "sb_pub", "jwt-tok", "ref-tok",
                    System.currentTimeMillis() + 3_600_000L, "uid-1", "merchant@nexora.example"));
            ActivityController<MainActivity> ctrl2 = Robolectric.buildActivity(MainActivity.class).setup();
            MainActivity act2 = ctrl2.get();
            TextView tvAuthLogin2 = act2.findViewById(R.id.tvAuthLogin);
            TextView tvCloudStatus2 = act2.findViewById(R.id.tvCloudAuthStatus);
            assertNotEquals(act2.getString(R.string.btn_auth_sign_in), tvAuthLogin2.getText().toString());
            assertTrue(tvAuthLogin2.getText().toString().contains("m***@nexora.example"));
            assertEquals(act2.getString(R.string.perm_badge_on), tvCloudStatus2.getText().toString());
            ctrl2.pause().stop().destroy();
        } finally {
            MotionHelper.setReducedMotionForTesting(null);
        }
    }

    private static String readFileAsString(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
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
