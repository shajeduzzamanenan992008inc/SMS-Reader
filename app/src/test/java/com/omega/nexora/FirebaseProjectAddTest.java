package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.DialogInterface;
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
import java.security.GeneralSecurityException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Firebase-first Project Add regression suite.
 *
 * Covers reference v1.2 parity:
 * - GET {databaseUrl}/readers/{readerKey} validation
 * - active must be strictly boolean true
 * - missing / inactive / used / revoked / expired keys fail closed
 * - 401/403 permission denied fails closed
 * - malformed JSON / unexpected types fail closed
 * - network failures fail closed
 * - no project is persisted after a failed validation
 * - duplicate add requests (sequential and concurrent) create exactly one project
 * - multiple independent Firebase projects persist side by side
 * - encrypted local persistence is verified, and a persistence failure is reported
 * - Add Project requires no Supabase Sign-in, email or password
 * - existing multi-project isolation rules stay intact
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class FirebaseProjectAddTest {

    private static final class MockFirebaseServer implements AutoCloseable {
        final ServerSocket socket;
        final List<String> requestLines = new CopyOnWriteArrayList<>();
        volatile String responseBody = "{\"active\":true}";
        volatile int responseStatus = 200;
        volatile CountDownLatch blockRequest = null;
        volatile CountDownLatch requestArrived = null;
        volatile boolean running = true;

        MockFirebaseServer() throws IOException {
            socket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(this::loop, "mock-firebase-server");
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
            requestLines.add(requestLine);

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
            readFixed(in, contentLength);

            CountDownLatch arrived = requestArrived;
            if (arrived != null) arrived.countDown();
            CountDownLatch blocker = blockRequest;
            if (blocker != null) {
                try { blocker.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
            }

            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            String statusText = responseStatus == 200 ? "200 OK" : (responseStatus + " Error");
            String head = "HTTP/1.1 " + statusText + "\r\n"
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
            try { socket.close(); } catch (IOException ignored) { }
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

    private static void readFixed(InputStream in, int length) throws IOException {
        if (length <= 0) return;
        byte[] buf = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(buf, offset, length - offset);
            if (n < 0) break;
            offset += n;
        }
    }

    private Context ctx;
    private MockFirebaseServer server;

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
        server = new MockFirebaseServer();
    }

    @After
    public void tearDown() {
        Api.setAllowLoopbackForTesting(false);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
        SupabaseAuthManager.setCryptoEngineForTesting(null);
        if (server != null) server.close();
    }

    @Test
    public void validActiveReaderKeyValidatesViaReadersPathAndPersistsProject() {
        FirebaseProjectAdd.AddOutcome outcome =
                FirebaseProjectAdd.addProject(ctx, "Shop Alpha", server.baseUrl(), "nx-test-0001");

        assertTrue("Expected activation success: " + outcome.result.status, outcome.result.isActivated());
        assertNotNull(outcome.project);
        assertEquals(1, server.requestLines.size());
        assertTrue("Expected GET /readers/NX-TEST-0001.json, got: " + server.requestLines.get(0),
                server.requestLines.get(0).startsWith("GET /readers/NX-TEST-0001.json "));

        List<Project> saved = Projects.all(ctx);
        assertEquals(1, saved.size());
        Project p = saved.get(0);
        assertEquals("Shop Alpha", p.name);
        assertEquals(server.baseUrl(), p.dbUrl);
        assertEquals("NX-TEST-0001", p.key);
        assertEquals(SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB.wireName, p.connectionType);
        assertEquals("ACTIVE", p.activationStatus);
        assertEquals("ACTIVE", p.keyStatus);
        assertTrue(p.lastValidatedAt > 0);
        assertEquals(p.id, outcome.project.id);

        // Reader Key and URL must stay out of plaintext metadata SharedPreferences.
        String meta = Prefs.sp(ctx).getString("projects_meta_v2", "");
        assertFalse(meta.contains("NX-TEST-0001"));
        assertFalse(meta.contains(server.baseUrl()));

        // Persistence survives a cold cache reload (decrypts from Keystore vault).
        Projects.resetCacheForTesting();
        List<Project> reloaded = Projects.all(ctx);
        assertEquals(1, reloaded.size());
        assertEquals("NX-TEST-0001", reloaded.get(0).key);
        assertEquals(server.baseUrl(), reloaded.get(0).dbUrl);
    }

    @Test
    public void trailingSlashAndJsonSuffixAreNormalizedInStoredUrl() {
        FirebaseProjectAdd.AddOutcome outcome = FirebaseProjectAdd.addProject(
                ctx, "Shop Slash", server.baseUrl() + "/.json", "NX-TEST-0002");
        assertTrue(outcome.result.isActivated());
        assertEquals(server.baseUrl(), Projects.all(ctx).get(0).dbUrl);
        assertTrue(server.requestLines.get(0).startsWith("GET /readers/NX-TEST-0002.json "));
    }

    @Test
    public void missingReaderKeyFailsClosedWithoutCreatingProject() {
        server.responseBody = "null";
        FirebaseProjectAdd.AddOutcome outcome =
                FirebaseProjectAdd.addProject(ctx, "Shop", server.baseUrl(), "NX-MISSING-01");
        assertEquals(ReaderActivation.Status.KEY_NOT_FOUND, outcome.result.status);
        assertNull(outcome.project);
        assertTrue(Projects.all(ctx).isEmpty());
    }

    @Test
    public void inactiveRevokedUsedAndExpiredReaderKeysFailClosed() {
        Object[][] cases = {
                {"{\"active\":false}", ReaderActivation.Status.KEY_DISABLED},
                {"{\"active\":true,\"status\":\"REVOKED\"}", ReaderActivation.Status.KEY_DISABLED},
                {"{\"active\":true,\"status\":\"USED\"}", ReaderActivation.Status.KEY_ALREADY_USED},
                {"{\"active\":true,\"status\":\"EXPIRED\"}", ReaderActivation.Status.KEY_EXPIRED},
                {"{\"active\":true,\"used\":true}", ReaderActivation.Status.KEY_ALREADY_USED},
                {"{\"active\":true,\"revoked\":true}", ReaderActivation.Status.KEY_DISABLED},
                {"{\"active\":true,\"expired\":true}", ReaderActivation.Status.KEY_EXPIRED},
        };
        for (int i = 0; i < cases.length; i++) {
            server.responseBody = (String) cases[i][0];
            ReaderActivation.Status expected = (ReaderActivation.Status) cases[i][1];
            FirebaseProjectAdd.AddOutcome outcome = FirebaseProjectAdd.addProject(
                    ctx, "Shop " + i, server.baseUrl(), "NX-CASE-000" + i);
            assertEquals("Case " + i + " body " + cases[i][0],
                    expected, outcome.result.status);
            assertNull(outcome.project);
        }
        assertTrue(Projects.all(ctx).isEmpty());
    }

    @Test
    public void malformedOrUnexpectedResponsesFailClosed() {
        String[] badBodies = {
                "",
                "not-json",
                "[]",
                "true",
                "{}",
                "{\"active\":\"true\"}",
                "{\"active\":1}",
                "{\"active\":true,\"used\":\"yes\"}",
                "{\"active\":true,\"revoked\":\"no\"}",
                "{\"active\":true,\"expired\":1}",
        };
        for (int i = 0; i < badBodies.length; i++) {
            server.responseBody = badBodies[i];
            FirebaseProjectAdd.AddOutcome outcome = FirebaseProjectAdd.addProject(
                    ctx, "Bad " + i, server.baseUrl(), "NX-BAD-000" + i);
            assertEquals("Body: " + badBodies[i],
                    ReaderActivation.Status.INVALID_RESPONSE, outcome.result.status);
            assertNull(outcome.project);
        }
        assertTrue(Projects.all(ctx).isEmpty());
    }

    @Test
    public void invalidUrlsFailClosed() {
        String[] badUrls = {
                "not-a-url",
                "http://demo.firebaseio.com",
                "ftp://demo.firebaseio.com",
                "https://shop-alpha.example.invalid",
                "https://user:pass@demo.firebaseio.com",
        };
        for (String bad : badUrls) {
            FirebaseProjectAdd.AddOutcome outcome =
                    FirebaseProjectAdd.addProject(ctx, "Shop", bad, "NX-URL-0001");
            assertEquals("URL: " + bad,
                    ReaderActivation.Status.INVALID_ENDPOINT, outcome.result.status);
            assertNull(outcome.project);
        }
        assertEquals(0, server.requestLines.size());
        assertTrue(Projects.all(ctx).isEmpty());
    }

    @Test
    public void firebasePermissionDeniedFailsClosed() {
        for (int status : new int[]{401, 403}) {
            server.responseStatus = status;
            server.responseBody = "{\"error\":\"Permission denied\"}";
            FirebaseProjectAdd.AddOutcome outcome = FirebaseProjectAdd.addProject(
                    ctx, "Shop", server.baseUrl(), "NX-PERM-" + status);
            assertEquals(status, outcome.result.httpCode);
            assertEquals(ReaderActivation.Status.PERMISSION_DENIED, outcome.result.status);
            assertNull(outcome.project);
        }
        assertTrue(Projects.all(ctx).isEmpty());
    }

    @Test
    public void networkFailureFailsClosed() throws Exception {
        MockFirebaseServer dead = new MockFirebaseServer();
        String deadUrl = dead.baseUrl();
        dead.close();
        FirebaseProjectAdd.AddOutcome outcome =
                FirebaseProjectAdd.addProject(ctx, "Shop", deadUrl, "NX-NET-0001");
        assertEquals(ReaderActivation.Status.NETWORK_ERROR, outcome.result.status);
        assertNull(outcome.project);
        assertTrue(Projects.all(ctx).isEmpty());
    }

    @Test
    public void duplicateSequentialAddCreatesOnlyOneProject() {
        FirebaseProjectAdd.AddOutcome first =
                FirebaseProjectAdd.addProject(ctx, "Shop", server.baseUrl(), "NX-DUP-0001");
        assertTrue(first.result.isActivated());
        int requestsAfterFirst = server.requestLines.size();

        FirebaseProjectAdd.AddOutcome second =
                FirebaseProjectAdd.addProject(ctx, "Shop Again", server.baseUrl(), "nx-dup-0001");
        assertEquals(ReaderActivation.Status.DUPLICATE_PROJECT, second.result.status);
        assertNull(second.project);
        assertEquals("Duplicate must be rejected before any network call",
                requestsAfterFirst, server.requestLines.size());
        assertEquals(1, Projects.all(ctx).size());
    }

    @Test
    public void repeatedConcurrentTapsCreateOnlyOneProject() throws Exception {
        final CountDownLatch arrived = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        server.requestArrived = arrived;
        server.blockRequest = release;

        final AtomicReference<FirebaseProjectAdd.AddOutcome> firstResult = new AtomicReference<>();
        Thread first = new Thread(() -> firstResult.set(
                FirebaseProjectAdd.addProject(ctx, "Shop", server.baseUrl(), "NX-RACE-0001")));
        first.start();
        assertTrue("First request never reached server", arrived.await(3, TimeUnit.SECONDS));

        FirebaseProjectAdd.AddOutcome second =
                FirebaseProjectAdd.addProject(ctx, "Shop", server.baseUrl(), "NX-RACE-0001");
        assertEquals(ReaderActivation.Status.DUPLICATE_PROJECT, second.result.status);
        assertEquals(FirebaseProjectAdd.CODE_DUPLICATE_REQUEST, second.result.errorCode);
        assertNull(second.project);

        release.countDown();
        first.join(5000);
        assertNotNull(firstResult.get());
        assertTrue(firstResult.get().result.isActivated());
        assertEquals(1, Projects.all(ctx).size());
        assertEquals(1, server.requestLines.size());
    }

    @Test
    public void multipleIndependentFirebaseProjectsPersistWithoutMixing() throws Exception {
        MockFirebaseServer serverB = new MockFirebaseServer();
        try {
            FirebaseProjectAdd.AddOutcome a = FirebaseProjectAdd.addProject(
                    ctx, "Shop A", server.baseUrl(), "NX-SHOP-A-0001");
            FirebaseProjectAdd.AddOutcome b = FirebaseProjectAdd.addProject(
                    ctx, "Shop B", serverB.baseUrl(), "NX-SHOP-B-0002");
            assertTrue(a.result.isActivated());
            assertTrue(b.result.isActivated());
            assertTrue(server.requestLines.get(0).contains("/readers/NX-SHOP-A-0001.json"));
            assertTrue(serverB.requestLines.get(0).contains("/readers/NX-SHOP-B-0002.json"));

            Projects.resetCacheForTesting();
            List<Project> saved = Projects.all(ctx);
            assertEquals(2, saved.size());
            assertTrue(!saved.get(0).id.equals(saved.get(1).id));
            Project pa = Projects.findById(ctx, a.project.id);
            Project pb = Projects.findById(ctx, b.project.id);
            assertNotNull(pa);
            assertNotNull(pb);
            assertEquals(server.baseUrl(), pa.dbUrl);
            assertEquals("NX-SHOP-A-0001", pa.key);
            assertEquals("Shop A", pa.name);
            assertEquals(serverB.baseUrl(), pb.dbUrl);
            assertEquals("NX-SHOP-B-0002", pb.key);
            assertEquals("Shop B", pb.name);
        } finally {
            serverB.close();
        }
    }

    @Test
    public void persistenceFailureIsReportedAndDoesNotMutateProjectList() {
        Projects.setCryptoEngineForTesting(new CryptoEngine() {
            @Override
            public byte[] encrypt(byte[] plaintext, byte[] aad) throws GeneralSecurityException {
                throw new GeneralSecurityException("simulated persistence failure");
            }

            @Override
            public byte[] decrypt(byte[] envelope, byte[] aad) throws GeneralSecurityException {
                throw new GeneralSecurityException("simulated persistence failure");
            }
        });
        Projects.resetCacheForTesting();

        FirebaseProjectAdd.AddOutcome outcome =
                FirebaseProjectAdd.addProject(ctx, "Shop", server.baseUrl(), "NX-PERSIST-0001");
        assertEquals(ReaderActivation.Status.PERSISTENCE_FAILED, outcome.result.status);
        assertNull(outcome.project);
        assertTrue(Projects.all(ctx).isEmpty());
    }

    @Test
    public void mainActivityAddsFirebaseProjectWithThreeFieldsAndNoSignIn() throws Exception {
        server.responseBody = "{\"active\":true}";

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        assertFalse("Test starts with no Supabase session", SupabaseAuthManager.loadSession(act).isSignedIn());
        act.findViewById(R.id.btnAddFirst).performClick();
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog addDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(addDlg);
        View btnSignIn = addDlg.getButton(DialogInterface.BUTTON_NEUTRAL);
        assertTrue("No Sign In action in Add Project", btnSignIn == null || btnSignIn.getVisibility() != View.VISIBLE);

        ((EditText) addDlg.findViewById(R.id.etPName)).setText("Firebase Shop");
        ((EditText) addDlg.findViewById(R.id.etPUrl)).setText(server.baseUrl());
        ((EditText) addDlg.findViewById(R.id.etPKey)).setText("NX-UI-FIREBASE-0001");
        addDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();

        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline && Projects.all(ctx).isEmpty()) {
            Thread.sleep(30);
            ShadowLooper.shadowMainLooper().idle();
        }
        ShadowLooper.shadowMainLooper().idle();

        List<Project> saved = Projects.all(ctx);
        assertEquals(1, saved.size());
        assertEquals("Firebase Shop", saved.get(0).name);
        assertEquals(server.baseUrl(), saved.get(0).dbUrl);
        assertEquals("NX-UI-FIREBASE-0001", saved.get(0).key);
        assertFalse("Add Project must not require or create a Supabase session",
                SupabaseAuthManager.loadSession(act).isSignedIn());
        assertTrue(server.requestLines.get(0).startsWith("GET /readers/NX-UI-FIREBASE-0001.json "));

        ctrl.pause().stop().destroy();
    }

    @Test
    public void mainActivityShowsInactiveKeyErrorAndCreatesNoProject() throws Exception {
        server.responseBody = "{\"active\":false}";

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        act.findViewById(R.id.btnAddFirst).performClick();
        ShadowLooper.shadowMainLooper().idle();

        AlertDialog addDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(addDlg);
        ((EditText) addDlg.findViewById(R.id.etPName)).setText("Firebase Shop");
        ((EditText) addDlg.findViewById(R.id.etPUrl)).setText(server.baseUrl());
        ((EditText) addDlg.findViewById(R.id.etPKey)).setText("NX-UI-INACTIVE-0001");
        addDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();

        TextView msgView = addDlg.findViewById(R.id.tvPMsg);
        String expected = act.getString(R.string.err_reader_key_disabled);
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline
                && !expected.equals(msgView.getText().toString())) {
            Thread.sleep(30);
            ShadowLooper.shadowMainLooper().idle();
        }
        assertEquals(expected, msgView.getText().toString());
        assertTrue(Projects.all(ctx).isEmpty());
        ctrl.pause().stop().destroy();
    }

    @Test
    public void newlyAddedFirebaseProjectsNeverCauseCrossProjectOrUnclassifiedSync() {
        assertTrue(FirebaseProjectAdd.addProject(ctx, "Shop A", server.baseUrl(), "NX-ISO-A-0001")
                .result.isActivated());
        assertTrue(FirebaseProjectAdd.addProject(ctx, "Shop B", server.baseUrl(), "NX-ISO-B-0002")
                .result.isActivated());
        assertEquals(2, Projects.all(ctx).size());

        // Two matching projects => payment is AMBIGUOUS and has no owner project.
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 950.00 from 01712345678. TrxID FBISO0001",
                1700000020000L, 1));
        List<Sms> stored = Store.all(ctx);
        assertEquals(1, stored.size());
        assertEquals(Sms.OwnershipState.AMBIGUOUS, stored.get(0).ownershipState);
        assertEquals("", stored.get(0).ownerProjectId);

        // OTP / personal messages are rejected before storage and sync.
        assertFalse(Sync.ingest(ctx, "bKash", "Your OTP is 123456", 1700000030000L, 1));
        assertEquals(1, Store.all(ctx).size());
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
