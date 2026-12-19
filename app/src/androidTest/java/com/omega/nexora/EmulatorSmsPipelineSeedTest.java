package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.List;

/**
 * Orchestrated helper for the GitHub Actions Android Emulator E2E workflow.
 * Excluded from batch `connectedDebugAndroidTest` via runner `notClass`; invoked individually
 * around real OS `adb emu sms send` broadcasts so state persists across steps:
 *   1. seedIsolatedTestProject
 *   2. adb emu sms send (8 synthetic messages -> real SmsReceiver.onReceive() with PendingResult)
 *   3. verifyReceivedSmsPersistenceAndRedaction
 *   4. verifyUnknownSimAndAmbiguousSmsRouting
 *   5. cleanupIsolatedTestProject
 *
 * Uses strictly an isolated, non-production test project with NO authToken/deviceCredential
 * so BackendAuthorization remains fail-closed (SYNC_AUTHORIZATION_BLOCKED) and zero outbound
 * network writes can occur.
 */
@RunWith(AndroidJUnit4.class)
public class EmulatorSmsPipelineSeedTest {

    static final String SEEDED_PROJECT_ID = "avd_e2e_single_proj";
    private static final String SEEDED_PROJECT_NAME = "AVD Isolated E2E";
    private static final String SYNTH_URL = "https://isolated.example.invalid/api/v1";
    private static final String SYNTH_KEY = "NX-AVD-E2E-0000-0000";

    private static void clearState(Context ctx) {
        Prefs.sp(ctx).edit().clear().commit();
        new File(ctx.getFilesDir(), "sms_store.enc").delete();
        new File(ctx.getFilesDir(), "sms_store.enc.tmp").delete();
        new File(ctx.getFilesDir(), "project_creds.enc").delete();
        new File(ctx.getFilesDir(), "project_creds.enc.tmp").delete();
        Projects.resetCacheForTesting();
        Store.resetCacheForTesting();
        NexoraDatabase.closeAndResetForTesting(ctx, true);
    }

    @Test
    public void seedIsolatedTestProject() {
        Context ctx = ApplicationProvider.getApplicationContext();
        clearState(ctx);

        Project p = new Project(SEEDED_PROJECT_ID, SEEDED_PROJECT_NAME, SYNTH_URL, SYNTH_KEY, 0, "");
        p.backendProjectId = SEEDED_PROJECT_ID;
        p.active = true;
        // Intentionally NO authToken / deviceCredential: outbound sync MUST remain fail-closed.
        Projects.add(ctx, p);

        Projects.resetCacheForTesting();
        Project reloaded = Projects.findById(ctx, SEEDED_PROJECT_ID);
        assertNotNull("Isolated test project must persist in encrypted vault", reloaded);
        assertTrue(Projects.hasAny(ctx));
        assertEquals(BackendAuthorization.AuthStatus.SYNC_AUTHORIZATION_BLOCKED,
                BackendAuthorization.evaluate(reloaded));
        assertFalse("Seeded test project without auth session must never upload",
                BackendAuthorization.canUploadSms(reloaded));
    }

    @Test
    public void verifyReceivedSmsPersistenceAndRedaction() throws Exception {
        Context ctx = ApplicationProvider.getApplicationContext();

        // Force genuine disk + Android Keystore AES-256-GCM reload
        Projects.resetCacheForTesting();
        Store.resetCacheForTesting();

        Project p = Projects.findById(ctx, SEEDED_PROJECT_ID);
        assertNotNull("Isolated test project must still exist after OS SMS injection", p);
        assertFalse("Seeded test project must remain fail-closed for outbound sync",
                BackendAuthorization.canUploadSms(p));

        List<Sms> persisted = Store.all(ctx);
        assertEquals("Exactly 3 valid synthetic payments must persist (personal/OTP/PIN rejected)",
                3, persisted.size());

        List<SmsEntity> roomRows = NexoraDatabase.getInstance(ctx).smsDao().getAllOrdered();
        assertEquals("Room table must contain exactly the same 3 payment rows", 3, roomRows.size());

        boolean sawBkash = false, sawNagad = false, sawRocket = false;
        for (Sms s : persisted) {
            assertEquals("Each valid payment must be ASSIGNED", Sms.OwnershipState.ASSIGNED, s.ownershipState);
            assertEquals("Each valid payment must belong solely to seeded project",
                    SEEDED_PROJECT_ID, s.ownerProjectId);
            assertEquals("Single-owner routing candidateCount must be 1", 1, s.candidateCount);
            assertEquals("CREDIT", s.direction);

            String seal = IntegritySeal.compute(SEEDED_PROJECT_ID, s.trx, s.method, s.amount, s.time);
            JSONObject outbound = PaymentPayload.buildProjectScoped(s, SEEDED_PROJECT_ID, seal);
            PaymentPayload.assertNoForbiddenKeys(outbound);
            String payloadStr = outbound.toString();
            assertFalse("Raw SMS body text must never appear in outbound payload",
                    payloadStr.contains("You have received") || payloadStr.contains("Money Received"));
            assertFalse("Sensitive OTP/PIN/personal tokens must never appear in outbound payload",
                    payloadStr.contains("482913") || payloadStr.contains("1234") || payloadStr.contains("coffee"));

            if ("BK9AVD0001".equals(s.trx)) {
                sawBkash = true;
                assertEquals("bkash", s.method);
                assertEquals(150.0, s.amount, 0.001);
            } else if ("NG9AVD0002".equals(s.trx)) {
                sawNagad = true;
                assertEquals("nagad", s.method);
                assertEquals(250.0, s.amount, 0.001);
            } else if ("RK9AVD0003".equals(s.trx)) {
                sawRocket = true;
                assertEquals("rocket", s.method);
                assertEquals(350.0, s.amount, 0.001);
            }
        }
        assertTrue("Expected all 3 synthetic payments (bKash, Nagad, Rocket)",
                sawBkash && sawNagad && sawRocket);
    }

    @Test
    public void verifyUnknownSimAndAmbiguousSmsRouting() {
        Context ctx = ApplicationProvider.getApplicationContext();
        Project sim1 = Projects.findById(ctx, SEEDED_PROJECT_ID);
        assertNotNull(sim1);
        Projects.update(ctx, sim1.id, p -> p.slot = 1);
        Project sim2 = new Project("avd_e2e_sim2", "AVD SIM 2", SYNTH_URL, SYNTH_KEY, 2, "");
        sim2.backendProjectId = sim2.id;
        Projects.add(ctx, sim2);

        String unknownBody = "You have received Tk 75.00 from 01700000007. TrxID UK9AVD0001";
        android.content.Intent unknownIntent =
                SmsReceiverInstrumentationTest.build3gppSmsIntent("bKash", unknownBody);
        SmsReceiver.IncomingSms unknownIncoming = SmsReceiver.fromIntent(ctx, unknownIntent);
        assertNotNull("Receiver must decode a payment PDU with no SIM attribution extras", unknownIncoming);
        assertNull("Receiver must preserve missing SIM attribution as unknown",
                unknownIncoming.slot);
        assertTrue(Sync.ingest(ctx, unknownIncoming.address, unknownIncoming.body,
                unknownIncoming.receivedAt, unknownIncoming.slot));
        Sms unknown = findByTrx(Store.all(ctx), "UK9AVD0001");
        assertNotNull(unknown);
        assertEquals(Sms.OwnershipState.UNASSIGNED, unknown.ownershipState);
        assertEquals("", unknown.ownerProjectId);
        assertFalse(unknown.canEnterUploadQueue());

        Project sim1Duplicate = new Project(
                "avd_e2e_sim1_duplicate", "AVD SIM 1 Duplicate", SYNTH_URL, SYNTH_KEY, 1, "bkash");
        sim1Duplicate.backendProjectId = sim1Duplicate.id;
        Projects.add(ctx, sim1Duplicate);
        String ambiguousBody = "You have received Tk 80.00 from 01700000008. TrxID AM9AVD0001";
        assertTrue(Sync.ingest(ctx, "bKash", ambiguousBody, System.currentTimeMillis(), 1));
        Sms ambiguous = findByTrx(Store.all(ctx), "AM9AVD0001");
        assertNotNull(ambiguous);
        assertEquals(Sms.OwnershipState.AMBIGUOUS, ambiguous.ownershipState);
        assertEquals(2, ambiguous.candidateCount);
        assertFalse(ambiguous.canEnterUploadQueue());

        assertFalse("All seeded projects intentionally lack upload authorization",
                BackendAuthorization.canUploadSms(Projects.findById(ctx, SEEDED_PROJECT_ID)));
        assertEquals("Three broadcast payments plus two safe local routing cases",
                5, Store.all(ctx).size());
        assertEquals(5, NexoraDatabase.getInstance(ctx).smsDao().getAllOrdered().size());
    }

    private static Sms findByTrx(List<Sms> messages, String trx) {
        for (Sms sms : messages) {
            if (trx.equals(sms.trx)) return sms;
        }
        return null;
    }

    @Test
    public void cleanupIsolatedTestProject() {
        Context ctx = ApplicationProvider.getApplicationContext();
        clearState(ctx);
        assertFalse(Projects.hasAny(ctx));
        assertEquals(0, Store.all(ctx).size());
    }
}
