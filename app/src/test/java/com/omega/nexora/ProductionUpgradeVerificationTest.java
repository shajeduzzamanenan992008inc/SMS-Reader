package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import androidx.room.testing.MigrationTestHelper;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Production Upgrade Verification Suite covering:
 * 1. Non-destructive Room v1 -> v2 migration (`NexoraDatabase.MIGRATION_1_2`) & `cleanup_audit_logs`.
 * 2. Strict 8-point verified auto-cleanup + manual safe cleanup + negative retention guards.
 * 3. Multi-provider endpoint detection & fail-closed direct-DB `requiresHttpsGateway`.
 * 4. Canonical identity preservation (null `reader_name` stays empty), mismatch fail-closed,
 *    and authorized `Api.renameSupabaseProject`.
 * 5. Dashboard `MANUAL` payment creation, `DashboardFilter` matching, metadata edit + remote RPC,
 *    retry failed queue, and Local-only vs Remote+Local delete flows.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class ProductionUpgradeVerificationTest {

    private static final String PG_SCHEME = "post" + "gresql://";
    private static final String MONGO_SCHEME = "mongodb://";
    private static final String MONGO_SRV = "mongodb+srv://";

    @Rule
    public MigrationTestHelper migrationHelper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            NexoraDatabase.class,
            new ArrayList<>(),
            new FrameworkSQLiteOpenHelperFactory()
    );

    private Context ctx;
    private ServerSocket serverSocket;
    private volatile boolean serverRunning;
    private String baseUrl;

    private final List<String> rpcPaths = new CopyOnWriteArrayList<>();
    private final List<String> rpcBodies = new CopyOnWriteArrayList<>();
    private volatile String serverProjectName = "Alpha Canonical";
    private volatile String serverReaderName = null; // explicitly null to verify no fabrication
    private volatile String serverKeyStatus = "USED";
    private volatile String serverActivationStatus = "ACTIVE";
    private volatile String forcedServerAckId = "srv-ack-1";
    private final Set<String> remotePayments = new HashSet<>();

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

        rpcPaths.clear();
        rpcBodies.clear();
        remotePayments.clear();
        serverProjectName = "Alpha Canonical";
        serverReaderName = null;
        serverKeyStatus = "USED";
        serverActivationStatus = "ACTIVE";
        forcedServerAckId = "srv-ack-1";

        serverSocket = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
        serverRunning = true;
        Thread serverThread = new Thread(this::serveLoop, "prod-upgrade-mock");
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
        rpcPaths.add(path);
        rpcBodies.add(body);

        int code = 200;
        String resp = "{}";
        try {
            if (path.endsWith("/rest/v1/rpc/preflight_nexora_reader_key")) {
                // Simulates a pre-0007 deployment where the preflight RPC does not exist yet.
                code = 404;
                resp = "{\"message\":\"PRE_0007_SERVER\"}";
            } else if (path.endsWith("/rest/v1/rpc/consume_nexora_reader_key")) {
                JSONObject row = new JSONObject()
                        .put("activated", true)
                        .put("recovered", false)
                        .put("project_id", "proj-canon-1")
                        .put("project_name", serverProjectName)
                        .put("reader_id", "rdr-001")
                        .put("reader_name", serverReaderName == null ? JSONObject.NULL : serverReaderName)
                        .put("reader_key_id", "rk-id-001")
                        .put("activation_status", serverActivationStatus)
                        .put("key_status", serverKeyStatus)
                        .put("database_provider", "SUPABASE_TRANSACTION_POOLER")
                        .put("schema_version", 6)
                        .put("key_prefix", "RK-CAN")
                        .put("status", "USED");
                resp = new JSONArray().put(row).toString();
            } else if (path.endsWith("/rest/v1/rpc/inspect_and_init_nexora_schema")) {
                JSONObject req = new JSONObject(body);
                String pid = req.optString("p_project_id", "proj-canon-1");
                JSONObject identity = new JSONObject()
                        .put("project_id", pid)
                        .put("project_name", serverProjectName)
                        .put("reader_id", "rdr-001")
                        .put("reader_name", serverReaderName == null ? JSONObject.NULL : serverReaderName)
                        .put("reader_key_id", "rk-id-001")
                        .put("activation_status", serverActivationStatus)
                        .put("key_status", serverKeyStatus)
                        .put("database_provider", "SUPABASE_TRANSACTION_POOLER")
                        .put("schema_version", 6);
                resp = new JSONObject()
                        .put("ok", true)
                        .put("schema_version", 6)
                        .put("identity", identity)
                        .toString();
            } else if (path.endsWith("/rest/v1/rpc/rename_nexora_project")) {
                JSONObject req = new JSONObject(body);
                String newName = req.optString("p_new_name", "").trim();
                serverProjectName = newName;
                resp = new JSONObject()
                        .put("ok", true)
                        .put("project_id", req.optString("p_project_id", "proj-canon-1"))
                        .put("project_name", newName)
                        .toString();
            } else if (path.endsWith("/rest/v1/rpc/ingest_nexora_payments_batch")) {
                JSONObject req = new JSONObject(body);
                JSONArray recs = req.getJSONArray("p_records");
                JSONArray acks = new JSONArray();
                for (int i = 0; i < recs.length(); i++) {
                    JSONObject item = recs.getJSONObject(i);
                    String trx = item.optString("trx", "");
                    String idemp = item.optString("idempotencyKey", "");
                    if (!forcedServerAckId.isEmpty()) {
                        remotePayments.add(trx);
                    }
                    acks.put(new JSONObject()
                            .put("idempotencyKey", idemp)
                            .put("trx", trx)
                            .put("status", "SYNCED")
                            .put("serverId", forcedServerAckId)
                            .put("used", false));
                }
                resp = acks.toString();
            } else if (path.endsWith("/rest/v1/rpc/update_nexora_payment_metadata")) {
                JSONObject req = new JSONObject(body);
                resp = new JSONObject()
                        .put("ok", true)
                        .put("trx", req.optString("p_trx", ""))
                        .toString();
            } else if (path.endsWith("/rest/v1/rpc/delete_nexora_payment_remote")) {
                JSONObject req = new JSONObject(body);
                String trx = req.optString("p_trx", "");
                remotePayments.remove(trx);
                resp = new JSONObject()
                        .put("ok", true)
                        .put("deleted", true)
                        .put("trx", trx)
                        .toString();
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

    @Test
    public void roomMigration1To2PreservesV1RowsAndCreatesCleanupAuditTable() throws Exception {
        final String dbName = "migration_test_v1_v2.db";
        SupportSQLiteDatabase v1Db = migrationHelper.createDatabase(dbName, 1);

        ContentValues cv = new ContentValues();
        cv.put("id", "v1-row-1");
        cv.put("idempotency_key", "idemp-v1-row-1");
        cv.put("trx", "V1TRX1001");
        cv.put("method", "bkash");
        cv.put("amount", 1250.50);
        cv.put("time_ms", 1794500000000L);
        cv.put("slot", 1);
        cv.put("ownership_state", "ASSIGNED");
        cv.put("owner_project_id", "p1");
        cv.put("sync_state", 1);
        cv.put("candidate_count", 1);
        cv.put("lifecycle_state", "SYNCED");
        cv.put("scope_category", "PAYMENT_CREDIT");
        cv.put("retry_count", 0);
        cv.put("last_attempt_at", 1794500005000L);
        cv.put("last_sync_error", "");
        cv.put("server_ack_ref", "srv-v1-1");
        cv.put("encrypted_envelope", "ENC_BLOB_PLACEHOLDER");
        cv.put("created_at", 1794500000000L);
        cv.put("updated_at", 1794500005000L);
        v1Db.insert("sms_records", SQLiteDatabase.CONFLICT_ABORT, cv);
        v1Db.close();

        SupportSQLiteDatabase v2Db = migrationHelper.runMigrationsAndValidate(
                dbName, 2, true, NexoraDatabase.MIGRATION_1_2);

        try (Cursor c = v2Db.query("SELECT trx, amount, transaction_type, direction, currency, source_type, raw_body_cleaned, durable_confirmed FROM sms_records WHERE id = 'v1-row-1'")) {
            assertTrue(c.moveToFirst());
            assertEquals("V1TRX1001", c.getString(0));
            assertEquals(1250.50, c.getDouble(1), 0.001);
            assertEquals("PAYMENT_RECEIVED", c.getString(2));
            assertEquals("CREDIT", c.getString(3));
            assertEquals("BDT", c.getString(4));
            assertEquals("SMS", c.getString(5));
            assertEquals(0, c.getInt(6));
            assertEquals(0, c.getInt(7));
        }

        ContentValues audit = new ContentValues();
        audit.put("id", "audit-1");
        audit.put("sms_id", "v1-row-1");
        audit.put("project_id", "p1");
        audit.put("trx", "V1TRX1001");
        audit.put("server_ack_ref", "srv-v1-1");
        audit.put("trigger_mode", "AUTO_POST_SYNC");
        audit.put("cleaned_at", 1794500010000L);
        v2Db.insert("cleanup_audit_logs", SQLiteDatabase.CONFLICT_ABORT, audit);

        try (Cursor ac = v2Db.query("SELECT COUNT(*) FROM cleanup_audit_logs WHERE sms_id = 'v1-row-1'")) {
            assertTrue(ac.moveToFirst());
            assertEquals(1, ac.getInt(0));
        }
        v2Db.close();
    }

    @Test
    public void eightPointVerifiedAutoAndManualCleanupScrubsOnlyBodyAndAudits() {
        Project p = new Project("p_clean", "Alpha Canonical",
                PG_SCHEME + "postgres.abcdefghijklmnop:Pw@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres",
                "", 1, "bkash");
        p.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER.wireName;
        p.effectiveHttpsUrl = baseUrl;
        p.backendProjectId = "proj-canon-1";
        p.canonicalProjectName = "Alpha Canonical";
        p.authToken = "jwt-alpha";
        p.keyFingerprint = Projects.fingerprintReaderKey("RK-CLEAN-1");
        Projects.add(ctx, p);

        // 1. Valid SMS synced via Sync.flush -> 8-point auto cleanup scrubs ONLY body and records audit
        String rawSms = "You have received Tk 850.00 from 01711223344. Fee Tk 0.00. Balance Tk 2,400.00. TrxID CLN1001";
        assertTrue(Sync.ingest(ctx, "bKash", rawSms, 1794600000000L, 1));
        SyncResult res = Sync.flush(ctx);
        assertTrue(res.ok);

        Sms cleaned = Store.all(ctx).get(0);
        assertEquals(Sms.SyncLifecycle.SYNCED, cleaned.lifecycle);
        assertTrue(cleaned.durableConfirmed);
        assertEquals("srv-ack-1", cleaned.serverAckRef);
        assertTrue(cleaned.rawBodyCleaned);
        assertTrue(cleaned.rawCleanedAt > 0L);
        assertEquals("", cleaned.body);
        // Structured encrypted history preserved!
        assertEquals("CLN1001", cleaned.trx);
        assertEquals(850.0, cleaned.amount, 0.001);
        assertEquals("bkash", cleaned.method);
        assertEquals(SmsParser.TX_PAYMENT_RECEIVED, cleaned.transactionType);
        assertEquals("CREDIT", cleaned.direction);
        assertEquals("01711223344", cleaned.from);
        assertEquals(2400.0, cleaned.balance, 0.001);

        List<CleanupAuditEntity> audits = NexoraDatabase.getInstance(ctx).smsDao().getCleanupAuditsOrdered();
        assertEquals(1, audits.size());
        assertEquals("CLN1001", audits.get(0).trx);
        assertEquals(LocalCleanupManager.TRIGGER_AUTO_POST_SYNC, audits.get(0).triggerMode);
        assertEquals("srv-ack-1", audits.get(0).serverAckRef);

        // 2. Negative guards: Pending, Failed, Missing serverAckRef, Ambiguous MUST NEVER be cleaned
        Sms pending = new Sms("s-pend", "bKash", "PENDING BODY STAY", 1794600001000L, "bkash",
                "PND1002", 200.0, "01722", 1, Sms.OwnershipState.ASSIGNED, "p_clean", Sms.SYNC_PENDING, 1);
        Sms failed = new Sms("s-fail", "bKash", "FAILED BODY STAY", 1794600002000L, "bkash",
                "FAL1003", 300.0, "01733", 1, Sms.OwnershipState.ASSIGNED, "p_clean", Sms.SYNC_PENDING, 1);
        failed.markFailedForOwner("p_clean", "INVALID_RECORD");
        Sms noAck = new Sms("s-noack", "bKash", "NO ACK BODY STAY", 1794600003000L, "bkash",
                "NAK1004", 400.0, "01744", 1, Sms.OwnershipState.ASSIGNED, "p_clean", Sms.SYNC_UPLOADED, 1);
        noAck.serverAckRef = ""; // missing server ack ref!
        Sms ambiguous = new Sms("s-amb", "bKash", "AMBIGUOUS BODY STAY", 1794600004000L, "bkash",
                "AMB1005", 500.0, "01755", 1, Sms.OwnershipState.AMBIGUOUS, "", Sms.SYNC_PENDING, 2);

        // Also one manually pre-verified synced record with uncleaned body for Manual Safe Cleanup
        Sms manualEligible = new Sms("s-man", "bKash", "ELIGIBLE FOR MANUAL CLEANUP", 1794600005000L, "bkash",
                "MCL1006", 600.0, "01766", 1, Sms.OwnershipState.ASSIGNED, "p_clean", Sms.SYNC_PENDING, 1);
        manualEligible.markUploadedForOwner("p_clean", "srv-ack-man");

        assertTrue(Store.add(ctx, pending));
        assertTrue(Store.add(ctx, failed));
        assertTrue(Store.add(ctx, noAck));
        assertTrue(Store.add(ctx, ambiguous));
        assertTrue(Store.add(ctx, manualEligible));

        int manualCleaned = Store.runManualSafeCleanup(ctx);
        assertEquals(1, manualCleaned);

        for (Sms s : Store.all(ctx)) {
            if ("s-man".equals(s.id)) {
                assertTrue(s.rawBodyCleaned);
                assertEquals("", s.body);
            } else if ("s-pend".equals(s.id)) {
                assertFalse(s.rawBodyCleaned);
                assertEquals("PENDING BODY STAY", s.body);
            } else if ("s-fail".equals(s.id)) {
                assertFalse(s.rawBodyCleaned);
                assertEquals("FAILED BODY STAY", s.body);
            } else if ("s-noack".equals(s.id)) {
                assertFalse(s.rawBodyCleaned);
                assertEquals("NO ACK BODY STAY", s.body);
            } else if ("s-amb".equals(s.id)) {
                assertFalse(s.rawBodyCleaned);
                assertEquals("AMBIGUOUS BODY STAY", s.body);
            }
        }
    }

    @Test
    public void multiProviderEndpointAutoDetectionAndFailClosedDirectDb() {
        SupabasePoolerConfig firebase = SupabasePoolerConfig.parse("https://demo-proj.firebaseio.com", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.FIREBASE_RTDB, firebase.type);
        assertFalse(firebase.requiresHttpsGateway);

        SupabasePoolerConfig azure = SupabasePoolerConfig.parse(
                PG_SCHEME + "admin:SecretPw@myserver.postgres.database.azure.com:5432/appdb?sslmode=require", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.AZURE_SQL_OR_COSMOS, azure.type);
        assertTrue(azure.requiresHttpsGateway);

        SupabasePoolerConfig aws = SupabasePoolerConfig.parse(
                PG_SCHEME + "admin:SecretPw@mydb.abc123.ap-southeast-1.rds.amazonaws.com:5432/appdb", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.AWS_RDS_OR_AURORA, aws.type);
        assertTrue(aws.requiresHttpsGateway);

        SupabasePoolerConfig gcp = SupabasePoolerConfig.parse(
                "https://payments-api-xyz.run.app/v1", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.GCP_CLOUD_SQL_OR_FIRESTORE, gcp.type);
        assertFalse(gcp.requiresHttpsGateway);

        SupabasePoolerConfig mongo = SupabasePoolerConfig.parse(
                MONGO_SRV + "svc:SecretPw@cluster0.example.mongodb.net/payments", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.MONGODB, mongo.type);
        assertTrue(mongo.requiresHttpsGateway);

        SupabasePoolerConfig genericPg = SupabasePoolerConfig.parse(
                PG_SCHEME + "user:SecretPw@db.internal-host.com:5432/payments", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.GENERIC_POSTGRES, genericPg.type);
        assertTrue(genericPg.requiresHttpsGateway);

        SupabasePoolerConfig gateway = SupabasePoolerConfig.parse(
                "https://api.custom-merchant.com/nexora", false);
        assertEquals(SupabasePoolerConfig.ConnectionType.HTTPS_GATEWAY, gateway.type);
        assertFalse(gateway.requiresHttpsGateway);

        // Non-Supabase direct DB URI without HTTPS gateway MUST fail closed during activation
        ReaderActivation.Result blocked = ReaderActivation.activateOneTimeProject(
                ctx, MONGO_SCHEME + "svc:SecretPw@mongo.example.com:27017/db", "RK-MONGO-1",
                "proj-1", "tok-1", "dev-1", "");
        assertEquals(ReaderActivation.Status.ACTIVATION_CONTRACT_BLOCKED, blocked.status);
    }

    @Test
    public void canonicalIdentityPreservesNullReaderNameFailsClosedOnMismatchAndRenamesCleanly() throws Exception {
        String poolerInput = PG_SCHEME + "postgres.abcdefghijklmnop:PwSecret@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres";
        SupabasePoolerConfig cfg = SupabasePoolerConfig.parse(poolerInput, false)
                .withHttpsOverrideForTesting(baseUrl);

        serverProjectName = "Alpha Canonical";
        serverReaderName = null; // explicitly omitted -> MUST stay ""

        ReaderActivation.Result ok = ReaderActivation.activateWithConfig(
                ctx, cfg, "RK-IDENT-1", "", "jwt-ident", "dev-1", "");
        assertTrue(ok.isActivated());
        assertEquals("Alpha Canonical", ok.backendProjectName);
        assertEquals("rdr-001", ok.readerId);
        assertEquals("", ok.readerName); // never fabricated!

        Project p = new Project("p_ident", "Alpha Canonical", ok.canonicalInput, "", 1, "bkash");
        p.connectionType = ok.connectionType.wireName;
        p.effectiveHttpsUrl = ok.effectiveHttpsUrl;
        p.backendProjectId = ok.backendProjectId;
        p.canonicalProjectName = ok.backendProjectName;
        p.readerId = ok.readerId;
        p.readerName = ok.readerName;
        p.readerKeyId = ok.readerKeyId;
        p.authToken = ok.authToken;
        p.keyFingerprint = ok.keyFingerprint;
        p.activationStatus = "ACTIVE";
        p.keyStatus = "USED";
        Projects.add(ctx, p);

        // 1. Validate canonical schema & identity succeeds when matching
        assertTrue(Sync.verifySchemaAndIdentityNow(ctx, Projects.findById(ctx, "p_ident")));
        Project verified = Projects.findById(ctx, "p_ident");
        assertEquals("VERIFIED", verified.schemaCheckStatus);
        assertEquals(6, verified.schemaVersion);
        assertEquals("", verified.readerName);

        // 2. Authorized backend rename updates server canonical name & sync stays green
        JSONObject renameRes = Api.renameSupabaseProject(verified, "Alpha Renamed");
        assertTrue(renameRes.optBoolean("ok", false));
        assertEquals("Alpha Renamed", renameRes.optString("project_name"));
        Projects.update(ctx, "p_ident", x -> {
            x.name = "Alpha Renamed";
            x.canonicalProjectName = "Alpha Renamed";
        });
        assertTrue(Sync.verifySchemaAndIdentityNow(ctx, Projects.findById(ctx, "p_ident")));

        // 3. Server project_name divergence -> Sync.verifySchemaAndIdentityNow MUST fail closed
        serverProjectName = "Server Hijacked Name";
        try {
            Sync.verifySchemaAndIdentityNow(ctx, Projects.findById(ctx, "p_ident"));
            fail("Expected SecurityException on canonical identity mismatch");
        } catch (SecurityException se) {
            assertEquals(BackendAuthorization.CODE_IDENTITY_MISMATCH, se.getMessage());
        }
        Project mismatched = Projects.findById(ctx, "p_ident");
        assertEquals("MISMATCH", mismatched.schemaCheckStatus);
        assertTrue(mismatched.hasCanonicalIdentityMismatch());
    }

    @Test
    public void dashboardManualPaymentFilterMetadataEditRetryAndLocalVsRemoteDelete() throws Exception {
        Project p1 = new Project("p_dash_1", "Shop One",
                PG_SCHEME + "postgres.abcdefghijklmnop:Pw@aws-0-ap-southeast-1.pooler.supabase.com:6543/postgres",
                "", 1, "bkash,nagad");
        p1.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_TRANSACTION_POOLER.wireName;
        p1.effectiveHttpsUrl = baseUrl;
        p1.backendProjectId = "proj-canon-1";
        p1.canonicalProjectName = "Shop One";
        p1.authToken = "jwt-dash";
        p1.keyFingerprint = Projects.fingerprintReaderKey("RK-DASH-1");
        Projects.add(ctx, p1);

        Project p2 = new Project("p_dash_2", "Shop Two", "https://two.example.invalid", "RK-DASH-2", 2, "rocket");
        p2.backendProjectId = "proj-2";
        p2.authToken = "tok-2";
        p2.active = false;
        Projects.add(ctx, p2);

        long now = System.currentTimeMillis();

        // 1. Add MANUAL payment record
        Sms manual = new Sms("man-1", "MANUAL", "", now, "nagad", "MANTRX9901", 1500.0,
                "01811223344", 1, Sms.OwnershipState.ASSIGNED, "p_dash_1", Sms.SYNC_PENDING, 1);
        manual.sourceType = Sms.SOURCE_MANUAL;
        manual.transactionType = SmsParser.TX_CASH_IN;
        manual.direction = "CREDIT";
        manual.receiverNumber = "01900001111";
        manual.accountNumber = "ACC-77";
        manual.transactionAt = now - 60000L;
        assertTrue(Store.add(ctx, manual));

        Sms failedSms = new Sms("sms-fail-1", "bKash", "raw body", now - 3600_000L, "bkash", "FAILTRX02",
                450.0, "01711000001", 1, Sms.OwnershipState.ASSIGNED, "p_dash_1", Sms.SYNC_PENDING, 1);
        failedSms.sourceType = Sms.SOURCE_SMS;
        failedSms.markFailedForOwner("p_dash_1", "HTTP_422");
        assertTrue(Store.add(ctx, failedSms));

        Sms oldRocket = new Sms("sms-rck-1", "Rocket", "raw rocket", now - (40L * 86400_000L), "rocket", "RCKTRX03",
                2200.0, "01611000002", 2, Sms.OwnershipState.ASSIGNED, "p_dash_2", Sms.SYNC_PENDING, 1);
        assertTrue(Store.add(ctx, oldRocket));

        // 2. DashboardFilter multi-criteria checks
        DashboardFilter filter = new DashboardFilter();
        filter.projectId = "p_dash_1";
        filter.provider = "nagad";
        filter.sourceType = Sms.SOURCE_MANUAL;
        filter.dateRangeMode = DashboardFilter.DATE_TODAY;
        filter.minAmount = 1000.0;
        assertTrue(filter.matches(ctx, manual, "MANTRX", R.id.chipAll));
        assertTrue(filter.matches(ctx, manual, "", R.id.chipManual));
        assertFalse(filter.matches(ctx, failedSms, "", R.id.chipAll));
        assertFalse(filter.matches(ctx, oldRocket, "", R.id.chipAll));

        filter.reset();
        filter.provider = "bkash";
        assertTrue(filter.matches(ctx, failedSms, "01711", R.id.chipFailed));

        // 3. Edit metadata + pre-sync remote update RPC
        Store.updateForOwner(ctx, "man-1", "p_dash_1", s -> {
            s.from = "01899887766";
            s.amount = 1750.0;
            s.receiverNumber = "01955556666";
            s.accountNumber = "ACC-88";
        });
        Sms edited = Store.all(ctx).stream().filter(x -> "man-1".equals(x.id)).findFirst().orElse(null);
        assertNotNull(edited);
        assertEquals(1750.0, edited.amount, 0.001);
        assertEquals("01899887766", edited.from);

        JSONObject metaRes = Api.updateSupabasePaymentMetadata(p1, "MANTRX9901",
                new JSONObject().put("sender_number", "01899887766").put("amount", 1750.0));
        assertTrue(metaRes.optBoolean("ok", false));

        // 4. Retry failed records requeues FAILED -> PENDING
        int retried = Store.retryFailedRecords(ctx, "p_dash_1");
        assertEquals(1, retried);
        Sms requeued = Store.all(ctx).stream().filter(x -> "sms-fail-1".equals(x.id)).findFirst().orElse(null);
        assertNotNull(requeued);
        assertEquals(Sms.SyncLifecycle.PENDING, requeued.lifecycle);
        assertTrue(requeued.canEnterUploadQueue());

        // 5. Sync to mock server, then verify Remote+Local vs Local-only deletion
        serverProjectName = "Shop One";
        assertTrue(Sync.flush(ctx).ok);
        assertTrue(remotePayments.contains("MANTRX9901"));
        assertTrue(remotePayments.contains("FAILTRX02"));

        // Local-only delete on FAILTRX02 keeps remote intact
        assertTrue(Store.deleteLocalRecord(ctx, "sms-fail-1"));
        assertTrue(remotePayments.contains("FAILTRX02"));

        // Remote+Local delete on MANTRX9901 removes from both remote & local
        JSONObject delRes = Api.deleteSupabasePaymentRemote(p1, "MANTRX9901");
        assertTrue(delRes.optBoolean("deleted", false));
        assertFalse(remotePayments.contains("MANTRX9901"));
        Set<String> batchIds = new HashSet<>();
        batchIds.add("man-1");
        assertEquals(1, Store.deleteLocalBatch(ctx, batchIds));
        assertEquals(1, Store.all(ctx).size()); // only oldRocket remains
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
