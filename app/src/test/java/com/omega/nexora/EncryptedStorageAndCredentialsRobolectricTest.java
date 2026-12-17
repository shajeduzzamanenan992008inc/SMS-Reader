package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * End-to-end Robolectric verification of encrypted SMS storage, tamper fail-closed,
 * atomic crash recovery, legacy migration, and Keystore-backed project credential isolation.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class EncryptedStorageAndCredentialsRobolectricTest {

    private Context ctx;
    private AndroidKeyStoreCipher.EphemeralTestEngine smsEngine;
    private AndroidKeyStoreCipher.EphemeralTestEngine credsEngine;

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        smsEngine = new AndroidKeyStoreCipher.EphemeralTestEngine();
        credsEngine = new AndroidKeyStoreCipher.EphemeralTestEngine();
        Store.setCryptoEngineForTesting(smsEngine);
        Projects.setCryptoEngineForTesting(credsEngine);
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
    }

    @After
    public void tearDown() {
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
    }

    @Test
    public void smsStoreEncryptsAtRestWithNoPlaintextBodyAndDetectsTampering() throws Exception {
        String sensitiveBody = "You have received Tk 1500.00 from 01799998888. TrxID ENC12345. CANARY_PRIVATE_BODY";
        Sms sms = new Sms("sms_1", "bKash", sensitiveBody, 1700000001000L, "bkash",
                "ENC12345", 1500.0, "01799998888", 1, Sms.OwnershipState.ASSIGNED, "proj_alpha", Sms.SYNC_PENDING, 1);

        assertTrue(Store.add(ctx, sms));
        assertFalse(Store.isIntegrityFailed());

        File encFile = new File(ctx.getFilesDir(), "sms_store.enc");
        File legacyFile = new File(ctx.getFilesDir(), "sms_store.json");
        assertTrue(encFile.exists());
        assertFalse(legacyFile.exists());

        byte[] onDisk = readBytes(encFile);
        String rawDisk = new String(onDisk, StandardCharsets.ISO_8859_1);
        assertFalse(rawDisk.contains("CANARY_PRIVATE_BODY"));
        assertFalse(rawDisk.contains("01799998888"));
        assertFalse(rawDisk.contains("ENC12345"));

        // Fresh load decrypts cleanly
        Store.resetCacheForTesting();
        List<Sms> loaded = Store.all(ctx);
        assertEquals(1, loaded.size());
        assertEquals("ENC12345", loaded.get(0).trx);
        assertEquals("proj_alpha", loaded.get(0).ownerProjectId);

        // Flip 1 byte in ciphertext/tag and verify fail-closed tamper detection
        onDisk[onDisk.length - 1] ^= (byte) 0x5A;
        try (FileOutputStream os = new FileOutputStream(encFile)) {
            os.write(onDisk);
        }
        Store.resetCacheForTesting();
        List<Sms> tamperedRead = Store.all(ctx);
        assertTrue(Store.isIntegrityFailed());
        assertTrue(tamperedRead.isEmpty());
        assertFalse(Store.add(ctx, new Sms("sms_2", "bKash", "x", 1700000002000L, "bkash",
                "ENC99999", 10.0, "01711111111", 1, Sms.OwnershipState.ASSIGNED, "proj_alpha", Sms.SYNC_PENDING, 1)));
    }

    @Test
    public void smsStoreRecoversFromAtomicTempFileAfterCrash() throws Exception {
        Sms sms = new Sms("sms_rec", "Nagad", "You have received Tk 250.00 TrxID REC12345",
                1700000003000L, "nagad", "REC12345", 250.0, "01812345678", 1,
                Sms.OwnershipState.ASSIGNED, "proj_alpha", Sms.SYNC_PENDING, 1);
        assertTrue(Store.add(ctx, sms));

        File encFile = new File(ctx.getFilesDir(), "sms_store.enc");
        File tmpFile = new File(ctx.getFilesDir(), "sms_store.enc.tmp");
        assertTrue(encFile.renameTo(tmpFile));
        assertFalse(encFile.exists());

        Store.resetCacheForTesting();
        List<Sms> recovered = Store.all(ctx);
        assertFalse(Store.isIntegrityFailed());
        assertEquals(1, recovered.size());
        assertEquals("REC12345", recovered.get(0).trx);
        assertTrue(encFile.exists());
    }

    @Test
    public void smsStoreMigratesLegacyPlaintextJsonAndQuarantinesMultiTargetRecords() throws Exception {
        JSONArray legacy = new JSONArray();
        legacy.put(new JSONObject()
                .put("id", "leg_multi")
                .put("address", "bKash")
                .put("body", "You have received Tk 700.00 TrxID LEG9001")
                .put("time", 1700000004000L)
                .put("method", "bkash")
                .put("trx", "LEG9001")
                .put("amount", 700.0)
                .put("from", "01712345678")
                .put("slot", 1)
                .put("targets", new JSONObject().put("proj_a", 1).put("proj_b", 0)));
        legacy.put(new JSONObject()
                .put("id", "leg_single")
                .put("address", "Nagad")
                .put("body", "You have received Tk 300.00 TrxID LEG9002")
                .put("time", 1700000005000L)
                .put("method", "nagad")
                .put("trx", "LEG9002")
                .put("amount", 300.0)
                .put("from", "01812345678")
                .put("slot", 2)
                .put("targets", new JSONObject().put("proj_b", 1)));

        File legacyFile = new File(ctx.getFilesDir(), "sms_store.json");
        try (FileOutputStream os = new FileOutputStream(legacyFile)) {
            os.write(legacy.toString().getBytes(StandardCharsets.UTF_8));
        }

        Store.resetCacheForTesting();
        List<Sms> migrated = Store.all(ctx);
        assertFalse(Store.isIntegrityFailed());
        assertEquals(2, migrated.size());
        assertEquals(Sms.OwnershipState.LEGACY_UNVERIFIED, migrated.get(0).ownershipState);
        assertFalse(migrated.get(0).canEnterUploadQueue());
        assertEquals(Sms.OwnershipState.ASSIGNED, migrated.get(1).ownershipState);
        assertEquals("proj_b", migrated.get(1).ownerProjectId);

        assertTrue(new File(ctx.getFilesDir(), "sms_store.enc").exists());
        assertFalse(legacyFile.exists());
    }

    @Test
    public void smsStoreFailedMigrationPreservesLegacyFileAndBlocksSync() throws Exception {
        File legacyFile = new File(ctx.getFilesDir(), "sms_store.json");
        try (FileOutputStream os = new FileOutputStream(legacyFile)) {
            os.write("{corrupted_json".getBytes(StandardCharsets.UTF_8));
        }

        Store.resetCacheForTesting();
        List<Sms> out = Store.all(ctx);
        assertTrue(Store.isIntegrityFailed());
        assertTrue(out.isEmpty());
        assertTrue("Corrupted legacy store must not be silently deleted", legacyFile.exists());
    }

    @Test
    public void storeEnforcesOwnerScopedUpdateAndDelete() {
        Sms alphaSms = new Sms("id_alpha", "bKash", "received", 1700000006000L, "bkash",
                "OWN12345", 500.0, "01712345678", 1, Sms.OwnershipState.ASSIGNED, "proj_a", Sms.SYNC_PENDING, 1);
        assertTrue(Store.add(ctx, alphaSms));

        assertThrows(SecurityException.class,
                () -> Store.updateForOwner(ctx, "id_alpha", "proj_b", s -> s.markUsedForOwner("proj_b")));
        assertThrows(SecurityException.class,
                () -> Store.deleteForOwner(ctx, "id_alpha", "proj_b"));

        Store.updateForOwner(ctx, "id_alpha", "proj_a", s -> s.markUsedForOwner("proj_a"));
        assertTrue(Store.all(ctx).get(0).isUsed());
        assertTrue(Store.deleteForOwner(ctx, "id_alpha", "proj_a"));
        assertTrue(Store.all(ctx).isEmpty());
    }

    @Test
    public void projectCredentialsAreNeverStoredPlaintextAndFailClosedOnCorruption() throws Exception {
        String dbUrl = "https://nexora-secret-db.example.invalid";
        String readerKey = "rk-secret-value-9988";
        Project p = new Project("proj_1", "Merchant Alpha", dbUrl, readerKey, 1, "bkash");
        Projects.add(ctx, p);

        // SharedPreferences must only contain non-sensitive metadata
        SharedPreferences sp = Prefs.sp(ctx);
        assertFalse(sp.contains("projects"));
        String metaJson = sp.getString("projects_meta_v2", "");
        assertFalse(metaJson.isEmpty());
        assertFalse(metaJson.contains(dbUrl));
        assertFalse(metaJson.contains(readerKey));
        assertTrue(metaJson.contains("Merchant Alpha"));

        // Credential vault on disk must not contain plaintext URL or key
        File credsFile = new File(ctx.getFilesDir(), "project_creds.enc");
        assertTrue(credsFile.exists());
        String rawCreds = new String(readBytes(credsFile), StandardCharsets.ISO_8859_1);
        assertFalse(rawCreds.contains(dbUrl));
        assertFalse(rawCreds.contains(readerKey));

        // Masked endpoint never exposes full host or key
        String masked = p.maskedEndpoint();
        assertFalse(masked.contains("nexora-secret-db"));
        assertFalse(masked.contains(readerKey));

        // Reloading with matching key restores credentials
        Projects.resetCacheForTesting();
        List<Project> reloaded = Projects.all(ctx);
        assertEquals(1, reloaded.size());
        assertEquals(dbUrl, reloaded.get(0).dbUrl);
        assertEquals(readerKey, reloaded.get(0).key);
        assertFalse(reloaded.get(0).requiresReauth);

        // Swapping Keystore engine / corrupting key marks REAUTH_REQUIRED fail-closed
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        List<Project> unrecoverable = Projects.all(ctx);
        assertEquals(1, unrecoverable.size());
        assertTrue(unrecoverable.get(0).requiresReauth);
        assertEquals("", unrecoverable.get(0).dbUrl);
        assertEquals("", unrecoverable.get(0).key);
        assertEquals(BackendAuthorization.CODE_REAUTH_REQUIRED, unrecoverable.get(0).lastError);
    }

    @Test
    public void projectsMigratesLegacyPlaintextPreferencesToEncryptedVault() throws Exception {
        String legacyDb = "https://legacy-merchant.example.invalid";
        String legacyKey = "rk-legacy-1234";
        JSONArray arr = new JSONArray().put(new JSONObject()
                .put("id", "proj_leg")
                .put("name", "Legacy Store")
                .put("dbUrl", legacyDb)
                .put("key", legacyKey)
                .put("slot", 2)
                .put("methods", "nagad")
                .put("active", true));

        SharedPreferences sp = Prefs.sp(ctx);
        sp.edit().putString("projects", arr.toString()).commit();

        Projects.resetCacheForTesting();
        List<Project> migrated = Projects.all(ctx);
        assertEquals(1, migrated.size());
        assertEquals(legacyDb, migrated.get(0).dbUrl);
        assertEquals(legacyKey, migrated.get(0).key);
        assertFalse(migrated.get(0).requiresReauth);

        assertFalse(sp.contains("projects"));
        String meta = sp.getString("projects_meta_v2", "");
        assertFalse(meta.contains(legacyDb));
        assertFalse(meta.contains(legacyKey));
        assertTrue(new File(ctx.getFilesDir(), "project_creds.enc").exists());
    }

    private static byte[] readBytes(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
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
