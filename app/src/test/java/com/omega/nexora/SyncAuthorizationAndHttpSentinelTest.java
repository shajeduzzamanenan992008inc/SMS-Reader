package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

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
 * HTTP sentinel & Sync integration tests proving:
 * 1. Sync.flush fails closed with SYNC_AUTHORIZATION_BLOCKED and makes ZERO unauthorized DB writes.
 * 2. When project-scoped auth is present, only project-scoped payments are sent and ZERO raw SMS
 *    body text, OTPs, PINs, or cross-project writes ever leave the device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class SyncAuthorizationAndHttpSentinelTest {

    private static final class CapturedRequest {
        final String method;
        final String path;
        final String query;
        final String ifMatch;
        final String body;

        CapturedRequest(String method, String path, String query, String ifMatch, String body) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.ifMatch = ifMatch;
            this.body = body;
        }
    }

    private Context ctx;
    private ServerSocket sentinelSocket;
    private volatile boolean sentinelRunning;
    private Thread sentinelThread;
    private String sentinelBaseUrl;
    private final List<CapturedRequest> capturedRequests = new CopyOnWriteArrayList<>();

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Api.setAllowLoopbackForTesting(true);
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
        capturedRequests.clear();

        sentinelSocket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        sentinelRunning = true;
        sentinelThread = new Thread(this::serveSentinelLoop, "http-sentinel");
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
        capturedRequests.add(new CapturedRequest(method, path, query, headers.get("if-match"), reqBody));

        String respText = ("GET".equalsIgnoreCase(method) && path.endsWith("/used.json")) ? "true" : "{}";
        byte[] respBytes = respText.getBytes(StandardCharsets.UTF_8);
        OutputStream out = client.getOutputStream();
        String respHeader = "HTTP/1.1 200 OK\r\n"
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
    public void flushFailsClosedWithZeroUnauthorizedNetworkWrites() {
        Project alpha = new Project("proj_a", "Alpha Store", sentinelBaseUrl, "rk-alpha-1", 1, "bkash");
        Projects.add(ctx, alpha);

        // OTP SMS is rejected before storage
        assertFalse(Sync.ingest(ctx, "bKash", "Your OTP is 445566. Do not share.", 1700000010000L, 1));
        // Valid incoming credit SMS is assigned strictly to proj_a
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 800.00 from 01712345678. TrxID SNT10001", 1700000011000L, 1));

        List<Sms> stored = Store.all(ctx);
        assertEquals(1, stored.size());
        assertEquals(Sms.OwnershipState.ASSIGNED, stored.get(0).ownershipState);
        assertEquals("proj_a", stored.get(0).ownerProjectId);

        SyncResult res = Sync.flush(ctx);
        assertFalse(res.ok);
        assertTrue(res.message.contains(BackendAuthorization.CODE_BLOCKED));
        assertEquals(0, capturedRequests.size());
        assertEquals(BackendAuthorization.CODE_BLOCKED, Projects.all(ctx).get(0).lastError);
    }

    @Test
    public void ingestMarksAmbiguousAndUnknownSimFailClosed() {
        Project alpha = new Project("proj_a", "Alpha", sentinelBaseUrl, "rk-a", 0, "bkash");
        Project beta = new Project("proj_b", "Beta", sentinelBaseUrl, "rk-b", 1, "bkash");
        Projects.add(ctx, alpha);
        Projects.add(ctx, beta);

        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 500.00 from 01712345678. TrxID AMB10001", 1700000012000L, 1));
        Sms sms = Store.all(ctx).get(0);
        assertEquals(Sms.OwnershipState.AMBIGUOUS, sms.ownershipState);
        assertEquals("", sms.ownerProjectId);
        assertFalse(sms.canEnterUploadQueue());
    }

    @Test
    public void authorizedProjectSyncNeverSendsRawBodyOrCrossProjectWrites() throws Exception {
        Project alpha = new Project("proj_a", "Alpha", sentinelBaseUrl, "rk-alpha-01", 1, "bkash");
        alpha.backendProjectId = "backend_alpha";
        alpha.authToken = "scoped_token_alpha";
        Projects.add(ctx, alpha);

        Project beta = new Project("proj_b", "Beta", sentinelBaseUrl, "rk-beta-02", 2, "nagad");
        beta.backendProjectId = "backend_beta";
        beta.authToken = "scoped_token_beta";
        Projects.add(ctx, beta);

        String canaryBody = "You have received Tk 1250.00 from 01712345678. TrxID SNT20002. SECRET_RAW_CANARY_9911";
        assertTrue(Sync.ingest(ctx, "bKash", canaryBody, 1700000013000L, 1));

        // Second SMS belonging solely to beta must NOT be touched by alpha sync
        assertTrue(Sync.ingest(ctx, "Nagad",
                "You have received Tk 400.00 from 01812345678. TrxID BET30003. BETA_ONLY_CANARY", 1700000014000L, 2));

        int sent = Sync.syncAuthorizedProject(ctx, alpha, Store.all(ctx));
        assertEquals(1, sent);

        // Expect: PUT payment, GET used check, PUT heartbeat (3 calls, all scoped to backend_alpha)
        assertEquals(3, capturedRequests.size());
        for (CapturedRequest req : capturedRequests) {
            assertTrue("Expected auth token query parameter", req.query != null && req.query.contains("auth=scoped_token_alpha"));
            assertFalse("Legacy /sms_inbox/ path forbidden", req.path.contains("sms_inbox"));
            assertFalse("Cross-project write to beta forbidden", req.path.contains("backend_beta"));
            assertFalse("Raw SMS body text leaked over HTTP", req.body.contains("SECRET_RAW_CANARY_9911"));
            assertFalse("Beta SMS leaked during alpha sync", req.body.contains("BET30003"));
            assertFalse("Raw body JSON key forbidden", req.body.contains("\"body\"") || req.body.contains("\"sms_body\""));
        }

        CapturedRequest uploadReq = capturedRequests.get(0);
        assertEquals("PUT", uploadReq.method);
        assertEquals("/projects/backend_alpha/payments/SNT20002.json", uploadReq.path);
        assertEquals("null_etag", uploadReq.ifMatch);
        JSONObject sentJson = new JSONObject(uploadReq.body);
        assertEquals("SNT20002", sentJson.getString("trx"));
        assertEquals("backend_alpha", sentJson.getString("projectId"));
        assertEquals("CREDIT", sentJson.getString("direction"));
        assertTrue(sentJson.getString("integritySeal").length() >= 16);

        // Alpha SMS marked used via owner-scoped GET reconciliation; Beta SMS untouched (still SYNC_PENDING)
        List<Sms> after = Store.all(ctx);
        for (Sms s : after) {
            if ("SNT20002".equals(s.trx)) {
                assertTrue(s.isUsed());
            } else if ("BET30003".equals(s.trx)) {
                assertEquals(Sms.SYNC_PENDING, s.syncState);
                assertEquals("proj_b", s.ownerProjectId);
            }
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
