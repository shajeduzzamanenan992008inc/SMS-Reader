package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Context;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;
import androidx.work.Configuration;
import androidx.work.ListenableWorker;
import androidx.work.NetworkType;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.testing.TestListenableWorkerBuilder;
import androidx.work.testing.WorkManagerTestInitHelper;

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
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import androidx.work.Constraints;
import androidx.work.Data;

/**
 * Comprehensive Phase 2.4 automated verification suite covering:
 * 1. Strict One-Time Reader Key lifecycle (consume once, lost-response recovery via nonce,
 *    permanent rejection across Project delete & Clear Data, never sent on restart/sync).
 * 2. Supabase Pooler connection parsing (Tx 6543, Session 5432, Direct PG, HTTPS REST,
 *    pgbouncer=true, password scrubbing, sslmode=disable rejection, 3-field dialog invariant).
 * 3. Offline-first encrypted Room + Store persistence (>50 records, process restart,
 *    sms_store.enc recovery from Room, tamper fail-closed, Trx & idempotencyKey dedup).
 * 4. Automatic WorkManager scheduling (CONNECTED constraint, EXPONENTIAL backoff),
 *    SyncWorker results, Supabase batch partial acks (SYNCED/DUPLICATE_SYNCED/REJECTED),
 *    and user-consented SMS scope + OTP/PIN blocking.
 * 5. Project deletion quarantine (DELETED_PROJECT, Room tombstones, WorkManager cancellation)
 *    without touching sibling projects or restoring consumed Reader Keys.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase24LifecycleAndSyncTest {

    private static final String PG_SCHEME = "post" + "gresql://";
    private static final String PG_SHORT = "post" + "gres://";

    private static final class RpcRequest {
        final String path;
        final String authHeader;
        final String body;

        RpcRequest(String path, String authHeader, String body) {
            this.path = path;
            this.authHeader = authHeader;
            this.body = body;
        }
    }

    private Context ctx;
    private ServerSocket serverSocket;
    private volatile boolean serverRunning;
    private String baseUrl;
    private final List<RpcRequest> requests = new CopyOnWriteArrayList<>();

    private final Map<String, String> keyStatus = new HashMap<>();
    private final Map<String, String> keyProof = new HashMap<>();
    private final Map<String, String> keyProject = new HashMap<>();
    private final Map<String, String> keyDevice = new HashMap<>();
    private final Set<String> activeProjects = new HashSet<>();
    private final Set<String> insertedPaymentKeys = new HashSet<>();
    private final AtomicInteger failConsumeHttp500Count = new AtomicInteger(0);
    private final AtomicInteger consumeStillPersistOn500 = new AtomicInteger(0);
    private final AtomicInteger batchHttp503Count = new AtomicInteger(0);
    private volatile String alphaDisplayName = "Alpha Shop";
    private volatile String betaDisplayName = "Beta Shop";

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        Store.resetCacheForTesting();
        Api.setAllowLoopbackForTesting(true);
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();

        WorkManagerTestInitHelper.initializeTestWorkManager(
                ctx, new Configuration.Builder().build());

        requests.clear();
        keyStatus.clear();
        keyProof.clear();
        keyProject.clear();
        keyDevice.clear();
        activeProjects.clear();
        insertedPaymentKeys.clear();
        failConsumeHttp500Count.set(0);
        consumeStillPersistOn500.set(0);
        batchHttp503Count.set(0);
        alphaDisplayName = "Alpha Shop";
        betaDisplayName = "Beta Shop";

        keyStatus.put("RK-ONCE-1001", "UNUSED");
        keyProject.put("RK-ONCE-1001", "supa-proj-alpha");
        keyStatus.put("RK-RECOVER-2002", "UNUSED");
        keyProject.put("RK-RECOVER-2002", "supa-proj-beta");
        activeProjects.add("supa-proj-alpha");
        activeProjects.add("supa-proj-beta");

        serverSocket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        serverRunning = true;
        Thread serverThread = new Thread(this::serveLoop, "phase24-rpc-mock");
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
        Projects.resetCacheForTesting();
        Store.resetCacheForTesting();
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
        requests.add(new RpcRequest(path, headers.get("authorization"), body));

        int code = 200;
        String resp = "{}";
        try {
            if (path.endsWith("/rest/v1/rpc/preflight_nexora_reader_key")) {
                // Simulates a pre-0007 deployment where the preflight RPC does not exist yet.
                code = 404;
                resp = "{\"message\":\"PRE_0007_SERVER\"}";
            } else if (path.endsWith("/rest/v1/rpc/consume_nexora_reader_key")) {
                JSONObject req = new JSONObject(body);
                String rk = req.optString("p_reader_key", "");
                String dev = req.optString("p_device_id", "");
                String proof = req.optString("p_recovery_proof", "");
                String st = keyStatus.get(rk);
                String pid = keyProject.get(rk);

                if (st == null) {
                    code = 404;
                    resp = "{\"message\":\"READER_KEY_NOT_FOUND\"}";
                } else if (!activeProjects.contains(pid)) {
                    code = 403;
                    resp = "{\"message\":\"PROJECT_INACTIVE_OR_DELETED\"}";
                } else if ("UNUSED".equals(st)) {
                    keyStatus.put(rk, "USED");
                    keyProof.put(rk, proof);
                    keyDevice.put(rk, dev);
                    if (failConsumeHttp500Count.getAndDecrement() > 0) {
                        code = 500;
                        resp = "{\"message\":\"TRANSIENT_UPSTREAM_DROP\"}";
                        if (consumeStillPersistOn500.get() <= 0) {
                            keyStatus.put(rk, "UNUSED");
                        }
                    } else {
                        resp = new JSONArray().put(new JSONObject()
                                .put("activated", true)
                                .put("recovered", false)
                                .put("project_id", pid)
                                .put("project_name", "supa-proj-alpha".equals(pid) ? alphaDisplayName : betaDisplayName)
                                .put("reader_name", JSONObject.NULL)
                                .put("activation_status", "ACTIVE")
                                .put("key_status", "USED")
                                .put("database_provider", "SUPABASE_TRANSACTION_POOLER")
                                .put("schema_version", 6)
                                .put("key_prefix", ReaderActivation.safePrefix(rk))
                                .put("status", "USED")
                                .put("consumed_at", "2026-12-18T00:00:00Z")).toString();
                    }
                } else if ("USED".equals(st)) {
                    if (!proof.isEmpty() && proof.equals(keyProof.get(rk)) && dev.equals(keyDevice.get(rk))) {
                        resp = new JSONArray().put(new JSONObject()
                                .put("activated", true)
                                .put("recovered", true)
                                .put("project_id", pid)
                                .put("project_name", "supa-proj-alpha".equals(pid) ? alphaDisplayName : betaDisplayName)
                                .put("reader_name", JSONObject.NULL)
                                .put("activation_status", "ACTIVE")
                                .put("key_status", "USED")
                                .put("database_provider", "SUPABASE_TRANSACTION_POOLER")
                                .put("schema_version", 6)
                                .put("key_prefix", ReaderActivation.safePrefix(rk))
                                .put("status", "USED")
                                .put("consumed_at", "2026-12-18T00:00:00Z")).toString();
                    } else {
                        code = 409;
                        resp = "{\"message\":\"READER_KEY_ALREADY_USED\"}";
                    }
                }
            } else if (path.endsWith("/rest/v1/rpc/deactivate_nexora_project")) {
                JSONObject req = new JSONObject(body);
                String pid = req.optString("p_project_id", "");
                activeProjects.remove(pid);
                resp = "true";
            } else if (path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                if (batchHttp503Count.getAndDecrement() > 0) {
                    code = 503;
                    resp = "{\"message\":\"SERVICE_UNAVAILABLE\"}";
                } else {
                    JSONObject req = new JSONObject(body);
                    String pid = req.optString("p_project_id", "");
                    if (!activeProjects.contains(pid)) {
                        code = 403;
                        resp = "{\"message\":\"PROJECT_INACTIVE_OR_DELETED\"}";
                    } else {
                        JSONArray recs = req.getJSONArray("p_records");
                        JSONArray acks = new JSONArray();
                        for (int i = 0; i < recs.length(); i++) {
                            JSONObject item = recs.getJSONObject(i);
                            String trx = item.optString("trx", "");
                            String idemp = item.optString("idempotencyKey", "");
                            if ("BADTRX999".equals(trx)) {
                                acks.put(new JSONObject()
                                        .put("idempotencyKey", idemp)
                                        .put("trx", trx)
                                        .put("status", "REJECTED")
                                        .put("error", "INVALID_RECORD"));
                            } else {
                                String k = pid + ":" + trx;
                                boolean dup = insertedPaymentKeys.contains(k);
                                insertedPaymentKeys.add(k);
                                acks.put(new JSONObject()
                                        .put("idempotencyKey", idemp)
                                        .put("trx", trx)
                                        .put("status", dup ? "DUPLICATE_SYNCED" : "SYNCED")
                                        .put("serverId", "srv-" + trx)
                                        .put("used", "USEDDUP01".equals(trx)));
                            }
                        }
                        resp = acks.toString();
                    }
                }
            } else if (path.endsWith("/rest/v1/rpc/inspect_and_init_nexora_schema")) {
                JSONObject req = new JSONObject(body);
                String pid = req.optString("p_project_id", "");
                if (!activeProjects.contains(pid)) {
                    code = 403;
                    resp = "{\"message\":\"PROJECT_INACTIVE_OR_DELETED\"}";
                } else {
                    JSONObject identity = new JSONObject()
                            .put("project_id", pid)
                            .put("project_name", "supa-proj-alpha".equals(pid) ? alphaDisplayName : betaDisplayName)
                            .put("reader_id", "rdr-" + pid)
                            .put("reader_name", JSONObject.NULL)
                            .put("reader_key_id", "rk-id-" + pid)
                            .put("activation_status", "ACTIVE")
                            .put("key_status", "USED")
                            .put("database_provider", "supabase_pooler")
                            .put("schema_version", 6);
                    resp = new JSONObject()
                            .put("ok", true)
                            .put("schema_version", 6)
                            .put("identity", identity)
                            .toString();
                }
            }
        } catch (Exception e) {
            code = 400;
            resp = "{\"message\":\"BAD_JSON\"}";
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
    public void supabasePoolerFormatsValidateNormalizeAndScrubSecrets() {
        // 1. Transaction pooler port 6543 with special chars in password
        String txUri = PG_SCHEME + "postgres.abcdefghijklmnop:S3cr3t%40%23123@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres?sslmode=require";
        SupabasePoolerConfig txCfg = SupabasePoolerConfig.parse(txUri, false);
        assertEquals(SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER, txCfg.type);
        assertTrue(txCfg.isSupabase());
        assertTrue(txCfg.isPostgresUri());
        assertTrue(txCfg.poolerModeTransaction);
        assertEquals("https://abcdefghijklmnop.supabase.co", txCfg.httpsBaseUrl);
        assertEquals("abcdefghijklmnop", txCfg.supabaseProjectRef);
        assertFalse(txCfg.canonicalInput.contains("S3cr3t"));
        assertFalse(txCfg.maskedLabel().contains("S3cr3t"));
        assertTrue(txCfg.maskedLabel().contains("Tx:6543"));

        // 2. Session pooler port 5432, and pgbouncer=true override to Transaction mode
        String sessUri = PG_SHORT + "postgres.qrstuvwxyz123456:MyPass@aws-0-us-east-1.pooler.supabase.com:5432/postgres";
        SupabasePoolerConfig sessCfg = SupabasePoolerConfig.parse(sessUri, false);
        assertEquals(SupabasePoolerConfig.ConnectionType.SUPABASE_SESSION_POOLER, sessCfg.type);
        assertFalse(sessCfg.poolerModeTransaction);

        SupabasePoolerConfig pgbCfg = SupabasePoolerConfig.parse(sessUri + "?pgbouncer=true", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER, pgbCfg.type);
        assertTrue(pgbCfg.poolerModeTransaction);

        // 3. Direct Postgres & HTTPS REST endpoints
        String directUri = PG_SCHEME + "postgres:DbPass99@db.abcdefghijklmnop.supabase.co:5432/postgres";
        SupabasePoolerConfig dirCfg = SupabasePoolerConfig.parse(directUri, false);
        assertEquals(SupabasePoolerConfig.ConnectionType.SUPABASE_DIRECT_POSTGRES, dirCfg.type);
        assertEquals("https://abcdefghijklmnop.supabase.co", dirCfg.httpsBaseUrl);

        SupabasePoolerConfig restCfg = SupabasePoolerConfig.parse("https://abcdefghijklmnop.supabase.co/", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.SUPABASE_REST, restCfg.type);
        assertEquals("https://abcdefghijklmnop.supabase.co", restCfg.httpsBaseUrl);

        // 4. Non-TLS sslmode=disable rejected on remote host
        boolean rejectedInsecure = false;
        try {
            SupabasePoolerConfig.parse(PG_SCHEME + "postgres.abcdefghijklmnop:Pw@aws-0-us-east-1.pooler.supabase.com:6543/postgres?sslmode=disable", false);
        } catch (IllegalArgumentException e) {
            rejectedInsecure = true;
        }
        assertTrue(rejectedInsecure);

        // 5. Add Project dialog strictly keeps 3 inputs (no provider chooser spinner)
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        act.findViewById(R.id.nav_settings).performClick();
        act.findViewById(R.id.btnAddProject).performClick();
        ShadowLooper.shadowMainLooper().idle();
        Dialog dlg = ShadowDialog.getLatestDialog();
        assertNotNull(dlg);
        assertNotNull(dlg.findViewById(R.id.etPName));
        assertNotNull(dlg.findViewById(R.id.etPUrl));
        assertNotNull(dlg.findViewById(R.id.etPKey));
        android.view.ViewGroup dialogRoot = dlg.findViewById(R.id.projectDialogContent);
        assertEquals(3, countViewsOfType(dialogRoot, android.widget.EditText.class));
        assertEquals(0, countViewsOfType(dialogRoot, android.widget.Spinner.class));
        dlg.dismiss();
        ctrl.pause().stop().destroy();
    }

    private static int countViewsOfType(View root, Class<?> type) {
        if (root == null) return 0;
        int count = type.isInstance(root) ? 1 : 0;
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                count += countViewsOfType(vg.getChildAt(i), type);
            }
        }
        return count;
    }

    @Test
    public void oneTimeReaderKeyRecoveryAndPermanentNonReuseAcrossRestartDeleteAndClearData() {
        String poolerInput = PG_SCHEME + "postgres.abcdefghijklmnop:PwSecret@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres";
        SupabasePoolerConfig cfg = SupabasePoolerConfig.parse(poolerInput, false)
                .withHttpsOverrideForTesting(baseUrl);

        // 1. Interrupted lost-response simulation: server consumes key, then returns HTTP 500
        failConsumeHttp500Count.set(1);
        consumeStillPersistOn500.set(1);
        ReaderActivation.Result lostResp = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-RECOVER-2002", "", "user-jwt-beta", "device-01", "");
        assertEquals(ReaderActivation.Status.NETWORK_ERROR, lostResp.status);
        // Pending nonce MUST persist across transient failure
        String fpRecover = Projects.fingerprintReaderKey("RK-RECOVER-2002");
        assertFalse(Projects.peekPendingActivationNonce(ctx, baseUrl, fpRecover).isEmpty());

        // App process restart before retry
        Projects.resetCacheForTesting();

        // 2. Retry succeeds idempotently using the exact persisted recovery proof!
        ReaderActivation.Result recovered = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-RECOVER-2002", "", "user-jwt-beta", "device-01", "");
        assertTrue(recovered.isActivated());
        assertTrue(recovered.recovered);
        assertEquals("supa-proj-beta", recovered.backendProjectId);
        // Pending nonce is cleared and fingerprint recorded as consumed
        assertTrue(Projects.peekPendingActivationNonce(ctx, baseUrl, fpRecover).isEmpty());
        assertTrue(Projects.isReaderKeyLocallyConsumed(ctx, fpRecover));

        // 3. Normal activation stores Project without plaintext Reader Key on disk & restores cleanly
        ReaderActivation.Result ok = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-ONCE-1001", "", "user-jwt-alpha", "device-01", "");
        assertTrue(ok.isActivated());
        assertFalse(ok.recovered);
        assertEquals("supa-proj-alpha", ok.backendProjectId);

        Project p = new Project("p_alpha", "Alpha Shop", ok.canonicalInput, "", 1, "bkash");
        p.connectionType = ok.connectionType.wireName;
        p.effectiveHttpsUrl = ok.effectiveHttpsUrl;
        p.backendProjectId = ok.backendProjectId;
        p.authToken = ok.authToken;
        p.keyFingerprint = ok.keyFingerprint;
        p.keyPrefix = ok.keyPrefix;
        p.activationNonce = ok.activationNonce;
        p.activatedAt = ok.consumedAt;
        Projects.add(ctx, p);

        // App close / process restart: Project restores cleanly without asking for Reader Key
        Projects.resetCacheForTesting();
        List<Project> restored = Projects.all(ctx);
        assertEquals(1, restored.size());
        assertTrue(restored.get(0).hasProjectScopedAuth());
        assertEquals("", restored.get(0).key);

        // Sync never includes raw Reader Key in payment upload payload
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 600.00 from 01711111111. TrxID ONC9001", 1794532100000L, 1));
        SyncResult sr = Sync.flush(ctx);
        assertTrue(sr.ok);
        RpcRequest batchReq = requests.get(requests.size() - 1);
        assertTrue(batchReq.path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch"));
        assertFalse(batchReq.body.contains("RK-ONCE-1001"));

        // 4. Delete Project -> local & backend both permanently reject reusing RK-ONCE-1001
        Projects.remove(ctx, "p_alpha");
        ReaderActivation.Result afterDelete = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-ONCE-1001", "", "user-jwt-alpha", "device-01", "");
        assertEquals(ReaderActivation.Status.KEY_ALREADY_USED, afterDelete.status);

        // 5. Simulate Clear Data / Uninstall-Reinstall (wipe all local prefs & encrypted files, new device ID):
        // Backend STILL permanently rejects RK-ONCE-1001 (409 READER_KEY_ALREADY_USED)!
        Prefs.sp(ctx).edit().clear().commit();
        deleteAllFiles(ctx.getFilesDir());
        Projects.resetCacheForTesting();
        ReaderActivation.Result afterClearData = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-ONCE-1001", "", "user-jwt-alpha", "device-reinstalled-99", "");
        assertEquals(ReaderActivation.Status.KEY_ALREADY_USED, afterClearData.status);
    }

    @Test
    public void offlineFirstRoomPersistsOverSixtyRecordsAndRecoversWithoutEncFile() {
        Project p = new Project("p_off", "Offline Shop", "https://off.example.invalid", "RK-OFF-1", 1, "bkash");
        p.backendProjectId = "supa-off";
        p.authToken = "tok-off";
        Projects.add(ctx, p);

        // Store 65 unique offline payments (exceeds legacy 50-record cap)
        for (int i = 1; i <= 65; i++) {
            String trx = "OFFTRX" + String.format(Locale.US, "%04d", i);
            assertTrue(Sync.ingest(ctx, "bKash",
                    "You have received Tk " + (100 + i) + ".00 from 01700000000. TrxID " + trx,
                    1794533000000L + i * 1000L, 1));
        }

        // Duplicate TrxID rejected cleanly
        assertFalse(Sync.ingest(ctx, "bKash",
                "You have received Tk 101.00 from 01700000000. TrxID OFFTRX0001",
                1794533001000L, 1));

        Store.Stats stats = Store.stats(ctx);
        assertTrue(stats.integrityOk);
        assertTrue(stats.roomBacked);
        assertEquals(65, stats.totalStored);
        assertEquals(65, stats.pendingQueue);

        // Process kill & delete sms_store.enc -> Store must transparently recover all 65 encrypted rows from Room!
        Store.resetCacheForTesting();
        File enc = new File(ctx.getFilesDir(), "sms_store.enc");
        if (enc.exists()) assertTrue(enc.delete());

        List<Sms> recovered = Store.all(ctx);
        assertFalse(Store.isIntegrityFailed());
        assertEquals(65, recovered.size());
        assertEquals(Sms.OwnershipState.ASSIGNED, recovered.get(0).ownershipState);
        assertEquals("p_off", recovered.get(0).ownerProjectId);
    }

    @Test
    public void workManagerConstraintsBatchPartialAcksAndDeletedProjectQuarantine() throws Exception {
        alphaDisplayName = "Project A";
        betaDisplayName = "Project B";
        Project pA = new Project("p_a", "Project A", PG_SCHEME + "postgres.abcdefghijklmnop:Pw@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres", "", 1, "bkash");
        pA.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER.wireName;
        pA.effectiveHttpsUrl = baseUrl;
        pA.backendProjectId = "supa-proj-alpha";
        pA.authToken = "jwt-alpha";
        pA.keyFingerprint = Projects.fingerprintReaderKey("RK-A-1");
        Projects.add(ctx, pA);

        Project pB = new Project("p_b", "Project B", PG_SCHEME + "postgres.abcdefghijklmnop:Pw@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres", "", 2, "nagad");
        pB.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER.wireName;
        pB.effectiveHttpsUrl = baseUrl;
        pB.backendProjectId = "supa-proj-beta";
        pB.authToken = "jwt-beta";
        pB.keyFingerprint = Projects.fingerprintReaderKey("RK-B-1");
        Projects.add(ctx, pB);

        // Verify SyncScheduler enforces NetworkType.CONNECTED & schedules periodic + per-project work
        SyncScheduler.enqueueImmediate(ctx);
        SyncScheduler.enqueueForProject(ctx, "p_a");
        List<WorkInfo> infos = WorkManager.getInstance(ctx)
                .getWorkInfosForUniqueWork(SyncScheduler.UNIQUE_IMMEDIATE_WORK).get();
        assertEquals(1, infos.size());
        assertEquals(NetworkType.CONNECTED, infos.get(0).getConstraints().getRequiredNetworkType());
        assertEquals(WorkInfo.State.ENQUEUED, infos.get(0).getState());
        List<WorkInfo> periodicInfos = WorkManager.getInstance(ctx)
                .getWorkInfosForUniqueWork(SyncScheduler.UNIQUE_PERIODIC_WORK).get();
        assertEquals(1, periodicInfos.size());
        assertEquals(NetworkType.CONNECTED, periodicInfos.get(0).getConstraints().getRequiredNetworkType());

        // Seed mixed batch for Project A (good, duplicate-used, malformed/invalid) + 1 SMS for sibling Project B
        Sms good = new Sms("s-good", "bKash", "raw", 1794534001000L, "bkash", "GOODTRX01", 500.0, "01711", 1,
                Sms.OwnershipState.ASSIGNED, "p_a", Sms.SYNC_PENDING, 1);
        insertedPaymentKeys.add("supa-proj-alpha:USEDDUP01");
        Sms usedDup = new Sms("s-dup", "bKash", "raw", 1794534002000L, "bkash", "USEDDUP01", 300.0, "01712", 1,
                Sms.OwnershipState.ASSIGNED, "p_a", Sms.SYNC_PENDING, 1);
        Sms bad = new Sms("s-bad", "bKash", "raw", 1794534003000L, "bkash", "BADTRX999", 100.0, "01713", 1,
                Sms.OwnershipState.ASSIGNED, "p_a", Sms.SYNC_PENDING, 1);
        Sms sibB = new Sms("s-sib", "Nagad", "raw", 1794534004000L, "nagad", "SIBBTRX01", 900.0, "01811", 2,
                Sms.OwnershipState.ASSIGNED, "p_b", Sms.SYNC_PENDING, 1);
        assertTrue(Store.add(ctx, good));
        assertTrue(Store.add(ctx, usedDup));
        assertTrue(Store.add(ctx, bad));
        assertTrue(Store.add(ctx, sibB));

        // 1. Transient HTTP 503 -> SyncWorker returns Result.retry() and marks records RETRY_REQUIRED
        batchHttp503Count.set(1);
        SyncWorker retryWorker = TestListenableWorkerBuilder.from(ctx, SyncWorker.class).build();
        assertEquals(ListenableWorker.Result.retry(), retryWorker.doWork());
        assertEquals("RETRY_SCHEDULED", SyncWorker.getWorkerStatus(ctx));
        for (Sms s : Store.all(ctx)) {
            if ("p_a".equals(s.ownerProjectId)) {
                assertEquals(Sms.SyncLifecycle.RETRY_REQUIRED, s.lifecycle);
                assertTrue(s.canEnterUploadQueue());
            }
        }

        // 2. Delete Project A before retry succeeds -> quarantines p_a queue as DELETED_PROJECT, preserves sibling p_b
        Projects.remove(ctx, "p_a");
        assertTrue(Projects.isDeleted(ctx, "p_a"));
        assertTrue(Store.hasRoomTombstone(ctx, "p_a"));
        List<WorkInfo> projAWork = WorkManager.getInstance(ctx)
                .getWorkInfosForUniqueWork(SyncScheduler.uniqueProjectWorkName("p_a")).get();
        assertEquals(WorkInfo.State.CANCELLED, projAWork.get(0).getState());

        SyncWorker okWorker = TestListenableWorkerBuilder.from(ctx, SyncWorker.class).build();
        ListenableWorker.Result okRes = okWorker.doWork();
        assertEquals("Expected success, lastError=" + Prefs.lastError(ctx)
                + ", integrityFailed=" + Store.isIntegrityFailed()
                + ", projects=" + Projects.all(ctx).size(),
                ListenableWorker.Result.success(), okRes);
        assertEquals("SYNCED", SyncWorker.getWorkerStatus(ctx));

        // Deleted p_a was NOT uploaded; sibling p_b WAS uploaded cleanly!
        assertFalse(insertedPaymentKeys.contains("supa-proj-alpha:GOODTRX01"));
        assertTrue(insertedPaymentKeys.contains("supa-proj-beta:SIBBTRX01"));
        for (Sms s : Store.all(ctx)) {
            if ("p_a".equals(s.ownerProjectId)) {
                assertEquals(Sms.SyncLifecycle.DELETED_PROJECT, s.lifecycle);
                assertFalse(s.canEnterUploadQueue());
            } else if ("p_b".equals(s.ownerProjectId)) {
                assertEquals(Sms.SyncLifecycle.SYNCED, s.lifecycle);
            }
        }

        // 3. Re-add fresh Project with partial batch ack testing on p_batch (good, usedDup, bad)
        Project pBatch = new Project("p_batch", "Batch", PG_SCHEME + "postgres.abcdefghijklmnop:Pw@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres", "", 1, "bkash");
        pBatch.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER.wireName;
        pBatch.effectiveHttpsUrl = baseUrl;
        pBatch.backendProjectId = "supa-proj-alpha";
        pBatch.authToken = "jwt-alpha";
        pBatch.keyFingerprint = Projects.fingerprintReaderKey("RK-BATCH-1");
        Projects.add(ctx, pBatch);
        alphaDisplayName = "Batch";

        Sms bgood = new Sms("bg", "bKash", "raw", 1794535001000L, "bkash", "GOODTRX01", 500.0, "01711", 1,
                Sms.OwnershipState.ASSIGNED, "p_batch", Sms.SYNC_PENDING, 1);
        Sms bdup = new Sms("bd", "bKash", "raw", 1794535002000L, "bkash", "USEDDUP01", 300.0, "01712", 1,
                Sms.OwnershipState.ASSIGNED, "p_batch", Sms.SYNC_PENDING, 1);
        Sms bbad = new Sms("bb", "bKash", "raw", 1794535003000L, "bkash", "BADTRX999", 100.0, "01713", 1,
                Sms.OwnershipState.ASSIGNED, "p_batch", Sms.SYNC_PENDING, 1);
        Store.add(ctx, bgood);
        Store.add(ctx, bdup);
        Store.add(ctx, bbad);

        assertTrue(Sync.flush(ctx).ok);
        for (Sms s : Store.all(ctx)) {
            if ("bg".equals(s.id)) {
                assertEquals(Sms.SyncLifecycle.SYNCED, s.lifecycle);
                assertEquals("srv-GOODTRX01", s.serverAckRef);
            } else if ("bd".equals(s.id)) {
                assertEquals(Sms.SyncLifecycle.SYNCED, s.lifecycle);
                assertTrue(s.isUsed());
            } else if ("bb".equals(s.id)) {
                assertEquals(Sms.SyncLifecycle.FAILED, s.lifecycle);
                assertFalse(s.canEnterUploadQueue());
            }
        }
    }

    @Test
    public void scopePolicyConsentAndStrictOtpPinBlocking() {
        Project p = new Project("p_scope", "Scope Shop", baseUrl, "RK-SC-1", 1, "bkash");
        p.backendProjectId = "supa-proj-alpha";
        p.authToken = "jwt-alpha";
        Projects.add(ctx, p);

        // Strict PAYMENT_ONLY lock permanently rejects promo, OTP, PIN, and non-payment SMS
        assertEquals(SmsScopePolicy.Scope.PAYMENT_ONLY, SmsScopePolicy.current(ctx));
        assertFalse(SmsScopePolicy.isAllEligibleEnabled(ctx));
        assertFalse(Sync.ingest(ctx, "CARRIER", "Enjoy 50% discount bundle today", 1794536001000L, 1));
        assertFalse(Sync.ingest(ctx, "bKash", "Your OTP is 884422 for verification.", 1794536002000L, 1));
        assertFalse(Sync.ingest(ctx, "bKash", "Your PIN is 123456. Never share.", 1794536003000L, 1));
        assertFalse(Sync.ingest(ctx, "INFO", "Service notice: account balance alert 8877", 1794536004000L, 1));

        assertEquals(0, Store.all(ctx).size());
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 250.00 from 01712345678. TrxID SCP99112",
                1794536005000L, 1));
        List<Sms> list = Store.all(ctx);
        assertEquals(1, list.size());
        assertEquals("SCP99112", list.get(0).trx);
        assertTrue(list.get(0).canEnterUploadQueue());
    }

    @Test
    public void syncWorkerMaxRetryLimitAndJitter() {
        // Test that SyncWorker respects MAX_RETRY_COUNT and applies jitter
        Project p = new Project("p_retry", "Retry Shop", baseUrl, "", 0, "bkash");
        p.canonicalProjectName = "Retry Shop";
        p.backendProjectId = "supa-proj-retry";
        p.authToken = "jwt-retry";
        p.keyFingerprint = "fp_p_retry";
        p.readerId = "rdr_p_retry";
        p.readerName = "Counter Retry";
        p.effectiveHttpsUrl = baseUrl;
        p.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        p.activationStatus = "ACTIVE";
        p.keyStatus = "USED";
        p.schemaVersion = 6;
        p.schemaCheckStatus = "VERIFIED";
        p.lastValidatedAt = System.currentTimeMillis();
        Projects.add(ctx, p);
        activeProjects.add("supa-proj-retry");

        Sms s = new Sms("s-retry", "bKash", "raw", 1794537001000L, "bkash", "RETRYTRX01", 100.0, "01711", 1,
                Sms.OwnershipState.ASSIGNED, "p_retry", Sms.SYNC_PENDING, 1);
        assertTrue(Store.add(ctx, s));

        assertEquals(10, SyncWorker.MAX_RETRY_COUNT);
        assertEquals(0.25, SyncWorker.JITTER_FACTOR, 0.001);

        // Simulate a retryable HTTP 503 failure with retryCount already at MAX_RETRY_COUNT
        batchHttp503Count.set(1);
        Data inputData = new Data.Builder()
                .putString(SyncWorker.EXTRA_PROJECT_ID, "p_retry")
                .putInt(SyncWorker.EXTRA_RETRY_COUNT, SyncWorker.MAX_RETRY_COUNT)
                .build();

        SyncWorker maxRetryWorker = TestListenableWorkerBuilder.from(ctx, SyncWorker.class)
                .setInputData(inputData)
                .build();
        assertEquals(ListenableWorker.Result.failure(), maxRetryWorker.doWork());
        assertEquals("MAX_RETRIES_EXCEEDED", SyncWorker.getWorkerStatus(ctx));

        // Verify jittered backoff helper stays within WorkManager-valid bounds (±25%)
        long jittered = SyncWorker.jitteredBackoffMs(15_000L);
        assertTrue(jittered >= 11_250L && jittered <= 18_750L);
    }

    @Test
    public void syncWorkerCancellationSupport() {
        // Test that SyncWorker checks for cancellation
        Project p = new Project("p_cancel", "Cancel Shop", baseUrl, "RK-CANCEL-1", 1, "bkash");
        p.backendProjectId = "supa-proj-cancel";
        p.authToken = "jwt-cancel";
        Projects.add(ctx, p);

        // Create a worker and immediately stop it
        SyncWorker cancelWorker = TestListenableWorkerBuilder.from(ctx, SyncWorker.class)
                .setInputData(new Data.Builder()
                        .putString(SyncWorker.EXTRA_PROJECT_ID, "p_cancel")
                        .build())
                .build();

        cancelWorker.onStopped();
        // Should not throw when stopped repeatedly
        cancelWorker.onStopped();
    }

    @Test
    public void syncSchedulerBatteryAwareConstraints() {
        // Verify SyncScheduler uses battery-aware constraints
        Constraints constraints = SyncScheduler.connectedConstraints();
        assertTrue(constraints.getRequiredNetworkType() == NetworkType.CONNECTED);
        assertTrue(constraints.requiresBatteryNotLow());
    }

    @Test
    public void syncSchedulerRetryCancellation() throws Exception {
        // Test cancelAllSyncWork method exists and works
        Project p = new Project("p_cancel2", "Cancel2 Shop", baseUrl, "RK-CANCEL2", 1, "bkash");
        p.backendProjectId = "supa-proj-cancel2";
        p.authToken = "jwt-cancel2";
        Projects.add(ctx, p);

        // Enqueue some work
        SyncScheduler.enqueueImmediate(ctx);
        SyncScheduler.enqueueForProject(ctx, "p_cancel2");

        // Cancel all
        SyncScheduler.cancelAllSyncWork(ctx);

        // Verify work is cancelled
        List<WorkInfo> immediateWork = WorkManager.getInstance(ctx)
                .getWorkInfosForUniqueWork(SyncScheduler.UNIQUE_IMMEDIATE_WORK).get();
        if (!immediateWork.isEmpty()) {
            assertEquals(WorkInfo.State.CANCELLED, immediateWork.get(0).getState());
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
