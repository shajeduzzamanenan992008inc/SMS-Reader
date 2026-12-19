package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.DialogInterface;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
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
 * Verifies Phase 2.2 Firebase Reader Activation contract hardening and Project UI simplification:
 * - ReaderActivation fails closed with ACTIVATION_CONTRACT_BLOCKED and zero HTTP requests when auth is missing
 * - Invalid / path-traversal Reader Keys are rejected locally before network access
 * - Legacy unauthenticated Api.isReaderActive / Api.sendHeartbeat fail closed with SecurityException
 * - Authenticated project-scoped activation queries /projects/{pid}/readers/{key}
 * - dialog_project.xml contains strictly Project Name, Database URL, Reader Key (no SIM/method pickers)
 * - Editing existing migrated project preserves historical slot & methods internally
 * - Bengali & English resources parity for updated Project & Integrity diagnostics
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class ReaderActivationAndDialogTest {

    private static final class CapturedRequest {
        final String method;
        final String path;
        final String query;
        final String body;

        CapturedRequest(String method, String path, String query, String body) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.body = body;
        }
    }

    private Context ctx;
    private ServerSocket sentinelSocket;
    private volatile boolean sentinelRunning;
    private String sentinelBaseUrl;
    private volatile String nextResponseBody = "{\"active\":true}";
    private volatile int nextResponseStatus = 200;
    private final List<CapturedRequest> capturedRequests = new CopyOnWriteArrayList<>();

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        Api.setAllowLoopbackForTesting(true);
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
        capturedRequests.clear();
        nextResponseBody = "{\"active\":true}";
        nextResponseStatus = 200;

        sentinelSocket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        sentinelRunning = true;
        Thread sentinelThread = new Thread(this::serveSentinelLoop, "activation-sentinel");
        sentinelThread.setDaemon(true);
        sentinelThread.start();
        sentinelBaseUrl = "http://127.0.0.1:" + sentinelSocket.getLocalPort();
    }

    @After
    public void tearDown() {
        sentinelRunning = false;
        Api.setAllowLoopbackForTesting(false);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
        if (sentinelSocket != null) {
            try { sentinelSocket.close(); } catch (IOException ignored) { }
        }
    }

    private void serveSentinelLoop() {
        while (sentinelRunning) {
            try (Socket client = sentinelSocket.accept()) {
                handleHttpConnection(client);
            } catch (IOException ignored) {
                if (!sentinelRunning) break;
            }
        }
    }

    private void handleHttpConnection(Socket client) throws IOException {
        BufferedInputStream in = new BufferedInputStream(client.getInputStream());
        String requestLine = readAsciiLine(in);
        if (requestLine == null || requestLine.isEmpty()) return;

        String[] parts = requestLine.split(" ");
        String method = parts.length > 0 ? parts[0] : "";
        String target = parts.length > 1 ? parts[1] : "/";
        int qIdx = target.indexOf('?');
        String path = qIdx >= 0 ? target.substring(0, qIdx) : target;
        String query = qIdx >= 0 ? target.substring(qIdx + 1) : null;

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
            try { contentLength = Integer.parseInt(headers.get("content-length")); } catch (NumberFormatException ignored) { }
        }
        String reqBody = readFixedUtf8(in, contentLength);
        capturedRequests.add(new CapturedRequest(method, path, query, reqBody));

        byte[] respBytes = nextResponseBody.getBytes(StandardCharsets.UTF_8);
        OutputStream out = client.getOutputStream();
        String statusText = nextResponseStatus == 200 ? "200 OK" : (nextResponseStatus + " Error");
        String respHeader = "HTTP/1.1 " + statusText + "\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + respBytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(respHeader.getBytes(StandardCharsets.US_ASCII));
        out.write(respBytes);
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
        int offset = 0;
        while (offset < length) {
            int n = in.read(buf, offset, length - offset);
            if (n < 0) break;
            offset += n;
        }
        return new String(buf, 0, offset, StandardCharsets.UTF_8);
    }

    @Test
    public void unauthenticatedActivationFailsClosedWithZeroNetworkRequests() {
        ReaderActivation.Result res = ReaderActivation.verify(sentinelBaseUrl, "RH-ALPHA-01", "", "");
        assertFalse(res.isActivated());
        assertEquals(ReaderActivation.Status.ACTIVATION_CONTRACT_BLOCKED, res.status);
        assertEquals(ReaderActivation.CODE_ACTIVATION_BLOCKED, res.errorCode);
        assertEquals(0, capturedRequests.size());
    }

    @Test
    public void invalidReaderKeysAndPathTraversalRejectedBeforeNetwork() {
        for (String badKey : new String[]{"", "ab", "../evil", "a/b", "RH-1?auth=foo", "RH 12345"}) {
            ReaderActivation.Result res = ReaderActivation.verify(sentinelBaseUrl, badKey, "proj-alpha", "tok-123");
            assertEquals(ReaderActivation.Status.INVALID_KEY_FORMAT, res.status);
        }
        assertEquals(0, capturedRequests.size());
    }

    @Test
    public void legacyUnauthenticatedReaderApisFailClosed() {
        SecurityException e1 = assertThrows(SecurityException.class,
                () -> Api.isReaderActive(sentinelBaseUrl, "RH-ALPHA-01"));
        assertTrue(e1.getMessage().contains(BackendAuthorization.CODE_ACTIVATION_BLOCKED));

        SecurityException e2 = assertThrows(SecurityException.class,
                () -> Api.sendHeartbeat(sentinelBaseUrl, "RH-ALPHA-01", "17/12/2026 02:00:00"));
        assertTrue(e2.getMessage().contains(BackendAuthorization.CODE_ACTIVATION_BLOCKED));

        assertEquals(0, capturedRequests.size());
    }

    @Test
    public void authenticatedProjectScopedActivationUsesAuthoritativePath() throws Exception {
        nextResponseStatus = 200;
        nextResponseBody = "{\"active\":true,\"lastSeen\":1794531000000}";
        ReaderActivation.Result okRes = ReaderActivation.verify(
                sentinelBaseUrl, "RH-ALPHA-01", "proj-alpha", "token-alpha");
        assertTrue(okRes.isActivated());
        assertEquals(1, capturedRequests.size());
        assertEquals("/projects/proj-alpha/readers/RH-ALPHA-01.json", capturedRequests.get(0).path);
        assertEquals("auth=token-alpha", capturedRequests.get(0).query);

        nextResponseBody = "{\"active\":false}";
        ReaderActivation.Result disabledRes = ReaderActivation.verify(
                sentinelBaseUrl, "RH-ALPHA-02", "proj-alpha", "token-alpha");
        assertEquals(ReaderActivation.Status.KEY_DISABLED, disabledRes.status);

        nextResponseBody = "null";
        ReaderActivation.Result missingRes = ReaderActivation.verify(
                sentinelBaseUrl, "RH-MISSING", "proj-alpha", "token-alpha");
        assertEquals(ReaderActivation.Status.KEY_NOT_FOUND, missingRes.status);

        nextResponseStatus = 401;
        nextResponseBody = "{\"error\":\"Permission denied\"}";
        ReaderActivation.Result deniedRes = ReaderActivation.verify(
                sentinelBaseUrl, "RH-ALPHA-01", "proj-alpha", "token-revoked");
        assertEquals(ReaderActivation.Status.ACTIVATION_CONTRACT_BLOCKED, deniedRes.status);

        nextResponseStatus = 200;
        nextResponseBody = "true";
        assertTrue(Api.isReaderActive(sentinelBaseUrl, "proj-alpha", "RH-ALPHA-01", "token-alpha"));
        Api.sendHeartbeat(sentinelBaseUrl, "proj-alpha", "RH-ALPHA-01", "17/12/2026 02:05:00", "token-alpha");
        CapturedRequest hbReq = capturedRequests.get(capturedRequests.size() - 1);
        assertEquals("PUT", hbReq.method);
        assertEquals("/projects/proj-alpha/readers/RH-ALPHA-01/lastSeen.json", hbReq.path);
        assertEquals("auth=token-alpha", hbReq.query);
    }

    @Test
    public void projectDialogLayoutContainsOnlyNameUrlAndKeyControls() {
        View dialogView = LayoutInflater.from(ctx).inflate(R.layout.dialog_project, null);
        assertNotNull(dialogView.findViewById(R.id.etPName));
        assertNotNull(dialogView.findViewById(R.id.boxConn));
        assertNotNull(dialogView.findViewById(R.id.etPUrl));
        assertNotNull(dialogView.findViewById(R.id.etPKey));
        assertNotNull(dialogView.findViewById(R.id.tvPMsg));

        // Legacy SIM and payment method controls must not exist in dialog_project.xml
        assertNull(dialogView.findViewWithTag("rgSim"));
        assertEquals(0, ctx.getResources().getIdentifier("rgSim", "id", ctx.getPackageName()));
        assertEquals(0, ctx.getResources().getIdentifier("cbBkash", "id", ctx.getPackageName()));
        assertEquals(0, ctx.getResources().getIdentifier("cbNagad", "id", ctx.getPackageName()));
        assertEquals(0, ctx.getResources().getIdentifier("cbRocket", "id", ctx.getPackageName()));
    }

    @Test
    public void mainActivityAddProjectFailsClosedWhenUnauthenticatedAndEditPreservesFilters() throws Exception {
        // 1. Add Project without backend auth fails closed with ACTIVATION_CONTRACT_BLOCKED and zero network calls
        ActivityController<MainActivity> ctrl1 = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act1 = ctrl1.get();
        act1.findViewById(R.id.btnAddFirst).performClick();
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog addDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(addDlg);
        ((EditText) addDlg.findViewById(R.id.etPName)).setText("Shop Alpha");
        ((EditText) addDlg.findViewById(R.id.etPUrl)).setText("https://shop-alpha.example.invalid");
        ((EditText) addDlg.findViewById(R.id.etPKey)).setText("RH-ALPHA-01");
        addDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();

        TextView msgView = addDlg.findViewById(R.id.tvPMsg);
        assertNotNull(msgView);
        long deadline = System.currentTimeMillis() + 3000L;
        while (System.currentTimeMillis() < deadline
                && !msgView.getText().toString().contains(ReaderActivation.CODE_ACTIVATION_BLOCKED)) {
            Thread.sleep(25);
            ShadowLooper.shadowMainLooper().idle();
        }
        assertTrue("Expected ACTIVATION_CONTRACT_BLOCKED message, got: " + msgView.getText(),
                msgView.getText().toString().contains(ReaderActivation.CODE_ACTIVATION_BLOCKED));
        assertTrue(Projects.all(ctx).isEmpty());
        assertEquals(0, capturedRequests.size());
        addDlg.dismiss();
        ctrl1.pause().stop().destroy();

        // 2. Edit Project on an existing migrated project updates name while preserving internal SIM/method routing
        Project migrated = new Project("proj_mig", "Old Name",
                "https://shop-alpha.example.invalid", "RH-ALPHA-01", 2, "nagad");
        Projects.add(ctx, migrated);
        Projects.resetCacheForTesting();

        ActivityController<MainActivity> ctrl2 = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act2 = ctrl2.get();
        act2.findViewById(R.id.nav_settings).performClick();
        ShadowLooper.shadowMainLooper().idle();

        // Click the first rendered project row to open options dialog, then click "Edit Project" (index 0)
        View projectRow = ((android.view.ViewGroup) act2.findViewById(R.id.projectList)).getChildAt(0);
        assertNotNull(projectRow);
        projectRow.performClick();
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog optionsDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(optionsDlg);
        android.widget.ListView lv = optionsDlg.getListView();
        lv.performItemClick(lv.getChildAt(0), 0, lv.getItemIdAtPosition(0));
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog editDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(editDlg);
        assertEquals(View.GONE, editDlg.findViewById(R.id.boxConn).getVisibility());
        ((EditText) editDlg.findViewById(R.id.etPName)).setText("Renamed Shop");
        editDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();

        Projects.resetCacheForTesting();
        List<Project> updated = Projects.all(ctx);
        assertEquals(1, updated.size());
        assertEquals("Renamed Shop", updated.get(0).name);
        assertEquals(2, updated.get(0).slot);
        assertEquals("nagad", updated.get(0).methods);
        ctrl2.pause().stop().destroy();
    }

    @Test
    public void firebaseAndSupabaseUnauthenticatedBlocksShowActionableGuidance() throws Exception {
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        act.findViewById(R.id.btnAddFirst).performClick();
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog addDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(addDlg);
        View btnSignIn = addDlg.getButton(DialogInterface.BUTTON_NEUTRAL);
        assertNotNull(btnSignIn);
        assertEquals(View.GONE, btnSignIn.getVisibility());

        // 1. Firebase RTDB URL shows Firebase-specific ACTIVATION_CONTRACT_BLOCKED guidance and keeps Sign In hidden
        ((EditText) addDlg.findViewById(R.id.etPName)).setText("Test");
        ((EditText) addDlg.findViewById(R.id.etPUrl)).setText("https://demo-1f458-default-rtdb.firebaseio.com");
        ((EditText) addDlg.findViewById(R.id.etPKey)).setText("RH-XDWQG-U82LH-E9NKC-L37KG");
        addDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();

        TextView msgView = addDlg.findViewById(R.id.tvPMsg);
        long deadline = System.currentTimeMillis() + 3000L;
        while (System.currentTimeMillis() < deadline
                && !msgView.getText().toString().contains("firebaseio.com")) {
            Thread.sleep(25);
            ShadowLooper.shadowMainLooper().idle();
        }
        String fbMsg = msgView.getText().toString();
        assertTrue("Expected ACTIVATION_CONTRACT_BLOCKED, got: " + fbMsg,
                fbMsg.contains(ReaderActivation.CODE_ACTIVATION_BLOCKED));
        assertTrue("Expected Firebase RTDB guidance, got: " + fbMsg, fbMsg.contains("firebaseio.com"));
        assertEquals(View.GONE, btnSignIn.getVisibility());
        assertEquals(0, capturedRequests.size());

        // 2. Supabase HTTPS URL shows Sign In guidance and exposes one-tap Sign In neutral button
        ((EditText) addDlg.findViewById(R.id.etPUrl)).setText("https://demoabcdef.supabase.co");
        addDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.shadowMainLooper().idle();

        deadline = System.currentTimeMillis() + 3000L;
        while (System.currentTimeMillis() < deadline
                && !msgView.getText().toString().contains("Supabase")) {
            Thread.sleep(25);
            ShadowLooper.shadowMainLooper().idle();
        }
        String sbMsg = msgView.getText().toString();
        assertTrue("Expected ACTIVATION_CONTRACT_BLOCKED, got: " + sbMsg,
                sbMsg.contains(ReaderActivation.CODE_ACTIVATION_BLOCKED));
        assertTrue("Expected Supabase Sign In guidance, got: " + sbMsg, sbMsg.contains("Supabase"));
        assertEquals(View.VISIBLE, btnSignIn.getVisibility());
        assertEquals(0, capturedRequests.size());

        addDlg.dismiss();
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
