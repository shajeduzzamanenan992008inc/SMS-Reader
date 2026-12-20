package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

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
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Comprehensive verification suite for:
 * 1. Firebase Sync fail-closed authorization & authorized project-scoped upload
 * 2. Visible Project Delete button (>=48dp, confirmation dialog, isolation, no resurrection)
 * 3. Transactions screen typography (zero letter spacing, no wide Orbitron stretch, recycled views, themes)
 * 4. Complete removal of user-facing Sign-in UI and unreachable dialogs/strings
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase13RemediationTest {

    private static final class RecordedRequest {
        final String method;
        final String target;
        final String body;
        final Map<String, String> headers;

        RecordedRequest(String method, String target, String body, Map<String, String> headers) {
            this.method = method;
            this.target = target;
            this.body = body;
            this.headers = headers;
        }
    }

    private static final class MockRtdbServer implements AutoCloseable {
        final ServerSocket socket;
        final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
        volatile int putStatus = 200;
        volatile String getBody = "false";
        volatile int getStatus = 200;
        volatile boolean running = true;

        MockRtdbServer() throws IOException {
            socket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(this::loop, "mock-rtdb-server");
            t.setDaemon(true);
            t.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + socket.getLocalPort();
        }

        void loop() {
            while (running) {
                try (Socket client = socket.accept()) {
                    handle(client);
                } catch (IOException ignored) {
                    if (!running) break;
                }
            }
        }

        void handle(Socket client) throws IOException {
            BufferedInputStream in = new BufferedInputStream(client.getInputStream());
            String requestLine = readAsciiLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;
            String[] parts = requestLine.split(" ");
            String method = parts.length > 0 ? parts[0] : "";
            String target = parts.length > 1 ? parts[1] : "";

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
            int contentLength = 0;
            if (headers.containsKey("content-length")) {
                try {
                    contentLength = Integer.parseInt(headers.get("content-length"));
                } catch (NumberFormatException ignored) {
                }
            }
            String body = readFixedString(in, contentLength);
            requests.add(new RecordedRequest(method, target, body, headers));

            int status = "GET".equals(method) ? getStatus : putStatus;
            String respBody;
            if ("GET".equals(method)) {
                respBody = getBody;
            } else if (status == 200) {
                respBody = body.isEmpty() ? "{}" : body;
            } else {
                respBody = "{\"error\":\"denied\"}";
            }
            byte[] bytes = respBody.getBytes(StandardCharsets.UTF_8);
            String head = "HTTP/1.1 " + status + " Status\r\n"
                    + "Content-Type: application/json\r\n"
                    + "Content-Length: " + bytes.length + "\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream out = client.getOutputStream();
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.write(bytes);
            out.flush();
        }

        @Override
        public void close() {
            running = false;
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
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

    private static String readFixedString(InputStream in, int length) throws IOException {
        if (length <= 0) return "";
        byte[] buf = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(buf, offset, length - offset);
            if (n < 0) break;
            offset += n;
        }
        return new String(buf, 0, offset, StandardCharsets.UTF_8);
    }

    private Context ctx;
    private MockRtdbServer server;

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        SupabaseAuthManager.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Api.setAllowLoopbackForTesting(true);
        MotionHelper.setReducedMotionForTesting(true);
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
        server = new MockRtdbServer();
        server.getBody = "{\"active\":true}";
    }

    @After
    public void tearDown() {
        MotionHelper.setReducedMotionForTesting(null);
        Api.setAllowLoopbackForTesting(false);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
        SupabaseAuthManager.setCryptoEngineForTesting(null);
        if (server != null) server.close();
    }

    // -------------------------------------------------------------------------
    // 1. Firebase Sync Authorization & Project-Scoped Upload
    // -------------------------------------------------------------------------

    @Test
    public void directFirebaseProjectWithoutAuthSessionImmediatelyMarksAuthBlockedAndNeverUploads() {
        FirebaseProjectAdd.AddOutcome out =
                FirebaseProjectAdd.addProject(ctx, "Shop Direct", server.baseUrl(), "RH-AUTH-0001");
        assertTrue(out.result.isActivated());
        Project saved = Projects.findById(ctx, out.project.id);
        assertNotNull(saved);
        assertEquals(BackendAuthorization.CODE_BLOCKED, saved.lastError);
        assertEquals("AUTH_BLOCKED", saved.syncStateLabel);
        assertFalse(BackendAuthorization.canUploadSms(saved));

        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 500.00 from 01711112222. TrxID FBAUTH01",
                1700000010000L, 1));
        int before = server.requests.size();
        SyncResult sr = Sync.flush(ctx);
        assertFalse(sr.ok);
        assertEquals("No outbound HTTP write may occur without project-scoped auth",
                before, server.requests.size());
        assertEquals(BackendAuthorization.CODE_BLOCKED, Projects.findById(ctx, saved.id).lastError);
    }

    @Test
    public void authorizedFirebaseProjectPersistsUploadsSanitizedPayloadChecksUsedAndSendsHeartbeat()
            throws Exception {
        Project p = new Project("fb-auth-1", "Authorized Shop", server.baseUrl(), "RH-GOOD-0001", 0, "");
        p.active = true;
        p.connectionType = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
        p.databaseProvider = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
        p.effectiveHttpsUrl = server.baseUrl();
        p.backendProjectId = "proj-alpha-99";
        p.authToken = "scoped-fb-token-abc";
        p.activationStatus = "ACTIVE";
        p.keyStatus = "ACTIVE";
        Projects.add(ctx, p);

        // Survives cold reload
        Projects.resetCacheForTesting();
        Project reloaded = Projects.findById(ctx, "fb-auth-1");
        assertNotNull(reloaded);
        assertTrue(BackendAuthorization.canUploadSms(reloaded));
        assertEquals("proj-alpha-99", reloaded.backendProjectId);
        assertEquals("scoped-fb-token-abc", reloaded.authToken);

        // Ingest real bKash payment SMS (assigned to sole active project)
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 1,250.00 from 01712345678. TrxID FBUPL0001",
                1700000050000L, 1));
        server.getBody = "true";

        SyncResult sr = Sync.flush(ctx);
        assertTrue("Expected authorized Firebase sync success: " + sr.message, sr.ok);

        boolean sawPaymentPut = false;
        boolean sawUsedGet = false;
        boolean sawHeartbeatPut = false;
        for (RecordedRequest req : server.requests) {
            assertFalse("Never write to legacy /sms_inbox/", req.target.contains("/sms_inbox"));
            if ("PUT".equals(req.method) && req.target.startsWith("/projects/proj-alpha-99/payments/FBUPL0001.json")) {
                assertTrue("Upload must carry auth token query param", req.target.contains("auth=scoped-fb-token-abc"));
                JSONObject json = new JSONObject(req.body);
                PaymentPayload.assertNoForbiddenKeys(json);
                assertEquals("proj-alpha-99", json.getString("projectId"));
                assertEquals("FBUPL0001", json.getString("trx"));
                sawPaymentPut = true;
            } else if ("GET".equals(req.method)
                    && req.target.startsWith("/projects/proj-alpha-99/payments/FBUPL0001/used.json")) {
                sawUsedGet = true;
            } else if ("PUT".equals(req.method)
                    && req.target.startsWith("/projects/proj-alpha-99/readers/RH-GOOD-0001/lastSeen.json")) {
                sawHeartbeatPut = true;
            }
        }
        assertTrue("Expected PUT /projects/proj-alpha-99/payments/FBUPL0001.json", sawPaymentPut);
        assertTrue("Expected GET .../used.json", sawUsedGet);
        assertTrue("Expected PUT .../lastSeen.json", sawHeartbeatPut);

        Project after = Projects.findById(ctx, "fb-auth-1");
        assertEquals("SYNCED", after.syncStateLabel);
        assertTrue(after.lastOk > 0);
        assertEquals(Sms.SYNC_USED, Store.all(ctx).get(0).syncState);
    }

    @Test
    public void firebaseUpload401SetsReauthAnd403SetsPermissionDeniedWithoutClearingToken() {
        // Case 401 -> REAUTH_REQUIRED
        Project p401 = new Project("fb-401", "Shop 401", server.baseUrl(), "RH-401-0001", 0, "");
        p401.connectionType = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
        p401.effectiveHttpsUrl = server.baseUrl();
        p401.backendProjectId = "proj-401";
        p401.authToken = "expired-tok";
        Projects.add(ctx, p401);
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 100.00 from 01700000001. TrxID FB401AAA",
                1700000060000L, 1));
        server.putStatus = 401;
        SyncResult r401 = Sync.flush(ctx);
        assertFalse(r401.ok);
        Project after401 = Projects.findById(ctx, "fb-401");
        assertTrue(after401.requiresReauth);
        assertEquals(BackendAuthorization.CODE_REAUTH_REQUIRED, after401.lastError);

        // Case 403 -> PERMISSION_DENIED (token preserved, requiresReauth remains false)
        Projects.remove(ctx, "fb-401");
        Store.clear(ctx);
        Project p403 = new Project("fb-403", "Shop 403", server.baseUrl(), "RH-403-0001", 0, "");
        p403.connectionType = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
        p403.effectiveHttpsUrl = server.baseUrl();
        p403.backendProjectId = "proj-403";
        p403.authToken = "valid-but-forbidden-tok";
        Projects.add(ctx, p403);
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 200.00 from 01700000002. TrxID FB403BBB",
                1700000070000L, 1));
        server.putStatus = 403;
        SyncResult r403 = Sync.flush(ctx);
        assertFalse(r403.ok);
        Project after403 = Projects.findById(ctx, "fb-403");
        assertFalse(after403.requiresReauth);
        assertEquals("valid-but-forbidden-tok", after403.authToken);
        assertEquals(BackendAuthorization.CODE_PERMISSION_DENIED, after403.lastError);
    }

    // -------------------------------------------------------------------------
    // 2. Visible Project Delete Button & Isolation
    // -------------------------------------------------------------------------

    @Test
    public void projectCardRendersVisibleAccessibleDeleteButtonWithConfirmCancelAndIsolation() {
        Project a = new Project("p-alpha", "Alpha Shop", server.baseUrl(), "RH-DEL-A-0001", 0, "");
        a.connectionType = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
        a.effectiveHttpsUrl = server.baseUrl();
        a.lastError = BackendAuthorization.CODE_BLOCKED;
        Project b = new Project("p-beta", "Beta Shop", server.baseUrl(), "RH-DEL-B-0002", 0, "");
        b.connectionType = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
        b.effectiveHttpsUrl = server.baseUrl();
        b.lastError = BackendAuthorization.CODE_BLOCKED;
        Projects.add(ctx, a);
        Projects.add(ctx, b);

        // Queue one SMS assigned exclusively to Alpha
        Sms sAlpha = new Sms("s-alpha", "bKash", "You have received Tk 500.00", 1700000100000L,
                "bKash", "ALPHA001", 500.0, "01711111111", 1,
                Sms.OwnershipState.ASSIGNED, "p-alpha", Sms.SYNC_PENDING, 1);
        Store.add(ctx, sAlpha);

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        LinearLayout projectList = act.findViewById(R.id.projectList);
        assertEquals(2, projectList.getChildCount());

        View rowA = projectList.getChildAt(0);
        ImageButton btnDeleteA = rowA.findViewById(R.id.btnDeleteProject);
        assertNotNull(btnDeleteA);
        assertEquals(View.VISIBLE, btnDeleteA.getVisibility());
        assertTrue("Delete button must have >=48dp minWidth", btnDeleteA.getMinimumWidth() >= Ui.dp(act, 48));
        assertTrue("Delete button must have >=48dp minHeight", btnDeleteA.getMinimumHeight() >= Ui.dp(act, 48));
        assertEquals(act.getString(R.string.project_opt_delete), btnDeleteA.getContentDescription().toString());

        // Project status pill displays localized Authorization blocked instead of raw enum noise
        TextView statePill = rowA.findViewById(R.id.tvPrjState);
        assertEquals(act.getString(R.string.state_auth_blocked), statePill.getText().toString());

        // Cancel leaves both projects intact
        btnDeleteA.performClick();
        ShadowLooper.shadowMainLooper().idle();
        AlertDialog dlgCancel = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(dlgCancel);
        TextView titleView = dlgCancel.findViewById(androidx.appcompat.R.id.alertTitle);
        assertTrue(titleView.getText().toString().contains("Alpha Shop"));
        dlgCancel.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(2, Projects.all(ctx).size());

        // Confirm deletes ONLY Alpha, quarantines Alpha's SMS, and leaves Beta intact
        btnDeleteA.performClick();
        ShadowLooper.shadowMainLooper().idle();
        AlertDialog dlgConfirm = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        dlgConfirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();

        assertNull(Projects.findById(ctx, "p-alpha"));
        assertNotNull(Projects.findById(ctx, "p-beta"));
        assertEquals(1, Projects.all(ctx).size());
        assertEquals(1, projectList.getChildCount());
        assertTrue(Projects.isDeleted(ctx, "p-alpha"));

        // Subsequent sync must not resurrect deleted project or upload its quarantined SMS
        int reqBefore = server.requests.size();
        Sync.flush(ctx);
        assertEquals(reqBefore, server.requests.size());
        assertEquals(Sms.SyncLifecycle.DELETED_PROJECT, Store.all(ctx).get(0).lifecycle);

        ctrl.pause().stop().destroy();
    }

    // -------------------------------------------------------------------------
    // 3. Transactions Typography & Letter Spacing (Light + Dark, Recycled Views)
    // -------------------------------------------------------------------------

    @Test
    public void transactionsTitleAndRecycledRowsUseCleanZeroLetterSpacingAcrossScriptsAndThemes() {
        for (String mode : new String[]{ThemeManager.MODE_LIGHT, ThemeManager.MODE_DARK}) {
            ThemeManager.setModeAndApply(ctx, mode);
            Project p = new Project("p-typ", "Typo Shop", server.baseUrl(), "RH-TYP-0001", 0, "");
            p.connectionType = SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName;
            p.effectiveHttpsUrl = server.baseUrl();
            Projects.add(ctx, p);

            ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
            MainActivity act = ctrl.get();
            TextView tvTitle = act.findViewById(R.id.tvTransactionsTitle);
            assertNotNull(tvTitle);
            assertEquals("Transactions heading must use zero letter spacing", 0f, tvTitle.getLetterSpacing(), 0.0001f);
            assertFalse("Transactions heading must not force Orbitron",
                    NexoraTypography.getOrbitron(act, true) == tvTitle.getTypeface());

            SmsAdapter adapter = new SmsAdapter(s -> {});
            Map<String, String> names = Collections.singletonMap("p-typ", "বাংলা শপ Demo");
            adapter.setNames(names);

            Sms sEn = new Sms("s-1", "bKash", "You have received Tk 1250.50", 1700000200000L,
                    "bKash", "TXNENGLISH1", 1250.50, "01711111111", 1,
                    Sms.OwnershipState.ASSIGNED, "p-typ", Sms.SYNC_PENDING, 1);
            Sms sMix = new Sms("s-2", "Nagad", "Cash In Tk 99.00", 1700000210000L,
                    "Nagad", "TXNMIXED99", 99.00, "01822222222", 2,
                    Sms.OwnershipState.ASSIGNED, "p-typ", Sms.SYNC_PENDING, 1);
            sMix.rawBodyCleaned = true;
            adapter.submit(java.util.Arrays.asList(sEn, sMix));

            FrameLayout parent = new FrameLayout(act);
            SmsAdapter.VH vh = adapter.onCreateViewHolder(parent, 0);
            // Simulate a recycled view with polluted letter spacing
            vh.methodName.setLetterSpacing(0.25f);
            vh.trx.setLetterSpacing(0.25f);
            vh.txMeta.setLetterSpacing(0.25f);
            vh.time.setLetterSpacing(0.25f);
            vh.proj.setLetterSpacing(0.25f);
            vh.amount.setLetterSpacing(0.25f);
            vh.state.setLetterSpacing(0.25f);

            adapter.onBindViewHolder(vh, 0);
            assertZeroSpacing(vh);
            assertEquals(Typeface.MONOSPACE, vh.trx.getTypeface());
            assertTrue("Amount should use tabular numerals", "tnum".equals(vh.amount.getFontFeatureSettings()));
            assertFalse("Amount should not use Orbitron",
                    NexoraTypography.getOrbitron(act, true) == vh.amount.getTypeface());

            adapter.onBindViewHolder(vh, 1);
            assertZeroSpacing(vh);
            assertTrue(vh.proj.getText().toString().contains("বাংলা"));

            ctrl.pause().stop().destroy();
            Projects.remove(ctx, "p-typ");
        }
    }

    private static void assertZeroSpacing(SmsAdapter.VH vh) {
        assertEquals(0f, vh.methodName.getLetterSpacing(), 0.0001f);
        assertEquals(0f, vh.method.getLetterSpacing(), 0.0001f);
        assertEquals(0f, vh.trx.getLetterSpacing(), 0.0001f);
        assertEquals(0f, vh.txMeta.getLetterSpacing(), 0.0001f);
        assertEquals(0f, vh.time.getLetterSpacing(), 0.0001f);
        assertEquals(0f, vh.proj.getLetterSpacing(), 0.0001f);
        assertEquals(0f, vh.amount.getLetterSpacing(), 0.0001f);
        assertEquals(0f, vh.state.getLetterSpacing(), 0.0001f);
    }

    // -------------------------------------------------------------------------
    // 4. Complete Sign-In Removal Verification
    // -------------------------------------------------------------------------

    @Test
    public void noSignInUiOrDialogOrStringsRemainReachable() {
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        String pkg = act.getPackageName();
        String[] removedIds = {"btnAuthLogin", "tvAuthLogin", "cardCloudAuth", "rowCloudAuth",
                "tvCloudAuthSub", "tvCloudAuthStatus"};
        for (String id : removedIds) {
            assertEquals("Removed view ID must not exist: " + id,
                    0, act.getResources().getIdentifier(id, "id", pkg));
        }
        String[] removedStrings = {
                "section_cloud_account", "row_cloud_auth_title", "row_cloud_auth_sub",
                "btn_auth_sign_in", "btn_auth_sign_up", "btn_auth_sign_out",
                "auth_dialog_title", "err_activation_firebase_blocked", "err_activation_supabase_sign_in"
        };
        for (String key : removedStrings) {
            assertEquals("Removed Sign-in string must not exist: " + key,
                    0, act.getResources().getIdentifier(key, "string", pkg));
        }
        for (Method m : DashboardDialogs.class.getDeclaredMethods()) {
            assertFalse("showSupabaseAuthDialog must be removed",
                    "showSupabaseAuthDialog".equals(m.getName()));
        }
        ctrl.pause().stop().destroy();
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
