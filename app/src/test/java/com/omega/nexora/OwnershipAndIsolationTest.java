package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

/**
 * Verifies strict single-project SMS ownership, unknown-SIM isolation,
 * cross-project mutation guards, and legacy multi-target fail-closed migration.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class OwnershipAndIsolationTest {

    private static Project project(String id, int slot, String methods, boolean active) {
        Project p = new Project(id, "Project " + id, "https://example.invalid", "rk_" + id, slot, methods);
        p.active = active;
        return p;
    }

    @Test
    public void singleMatchingEligibleProjectAssignsSoleOwner() {
        Project alpha = project("proj_a", 1, "bkash", true);
        Project beta = project("proj_b", 2, "bkash", true);

        ProjectRouter.RoutingDecision decision = ProjectRouter.route("bkash", 1, Arrays.asList(alpha, beta));
        assertEquals(Sms.OwnershipState.ASSIGNED, decision.state);
        assertEquals("proj_a", decision.ownerProjectId);
        assertEquals(1, decision.matchingCount);

        Sms sms = new Sms("id1", "bKash", "received", 1700000000000L, "bkash",
                "TRX1001", 500.0, "01712345678", 1, decision.state, decision.ownerProjectId, Sms.SYNC_PENDING, decision.matchingCount);
        assertTrue(sms.canEnterUploadQueue());
        assertTrue(sms.isAssignedTo("proj_a"));
        assertFalse(sms.isAssignedTo("proj_b"));
    }

    @Test
    public void zeroMatchingProjectsMarkUnassignedAndBlockQueue() {
        Project alpha = project("proj_a", 1, "nagad", true);

        ProjectRouter.RoutingDecision decision = ProjectRouter.route("bkash", 1, Collections.singletonList(alpha));
        assertEquals(Sms.OwnershipState.UNASSIGNED, decision.state);
        assertEquals("", decision.ownerProjectId);
        assertEquals(0, decision.matchingCount);

        Sms sms = new Sms("id2", "bKash", "received", 1700000000000L, "bkash",
                "TRX1002", 500.0, "01712345678", 1, decision.state, decision.ownerProjectId, Sms.SYNC_PENDING, decision.matchingCount);
        assertFalse(sms.canEnterUploadQueue());
    }

    @Test
    public void multipleMatchingProjectsMarkAmbiguousAndNeverUpload() {
        Project alpha = project("proj_a", 0, "bkash", true);
        Project beta = project("proj_b", 1, "", true);

        ProjectRouter.RoutingDecision decision = ProjectRouter.route("bkash", 1, Arrays.asList(alpha, beta));
        assertEquals(Sms.OwnershipState.AMBIGUOUS, decision.state);
        assertEquals("", decision.ownerProjectId);
        assertEquals(2, decision.matchingCount);

        Sms sms = new Sms("id3", "bKash", "received", 1700000000000L, "bkash",
                "TRX1003", 500.0, "01712345678", 1, decision.state, decision.ownerProjectId, Sms.SYNC_PENDING, decision.matchingCount);
        assertFalse(sms.canEnterUploadQueue());
    }

    @Test
    public void unknownSimNeverMatchesSimSpecificProject() {
        Project sim1 = project("proj_sim1", 1, "", true);
        Project sim2 = project("proj_sim2", 2, "", true);

        assertFalse(sim1.accepts("bkash", 0));
        assertFalse(sim2.accepts("bkash", 0));
        assertTrue(sim1.accepts("bkash", 1));
        assertFalse(sim1.accepts("bkash", 2));

        ProjectRouter.RoutingDecision decision = ProjectRouter.route("bkash", 0, Arrays.asList(sim1, sim2));
        assertEquals(Sms.OwnershipState.UNASSIGNED, decision.state);
        assertEquals("", decision.ownerProjectId);

        Project anySim = project("proj_any", 0, "", true);
        assertTrue(anySim.accepts("bkash", 0));
    }

    @Test
    public void crossProjectMutationsAndAcknowledgementsFailClosed() {
        Sms sms = new Sms("id4", "bKash", "received", 1700000000000L, "bkash",
                "TRX1004", 250.0, "01712345678", 1, Sms.OwnershipState.ASSIGNED, "proj_a", Sms.SYNC_PENDING, 1);

        assertThrows(SecurityException.class, () -> sms.markUploadedForOwner("proj_b"));
        assertThrows(SecurityException.class, () -> sms.markUsedForOwner("proj_b"));
        assertThrows(SecurityException.class, () -> sms.markAuthBlockedForOwner("proj_b"));
        assertEquals(Sms.SYNC_PENDING, sms.syncState);

        sms.markUploadedForOwner("proj_a");
        assertTrue(sms.isUploaded());
        assertFalse(sms.isUsed());

        sms.markUsedForOwner("proj_a");
        assertTrue(sms.isUsed());
        assertFalse(sms.isAssignedTo("proj_b"));
    }

    @Test
    public void assignedWithoutOwnerFailsClosedToLegacyUnverified() {
        Sms sms = new Sms("id5", "bKash", "received", 1700000000000L, "bkash",
                "TRX1005", 100.0, "01712345678", 1, Sms.OwnershipState.ASSIGNED, "", Sms.SYNC_PENDING, 1);
        assertEquals(Sms.OwnershipState.LEGACY_UNVERIFIED, sms.ownershipState);
        assertEquals("", sms.ownerProjectId);
        assertFalse(sms.canEnterUploadQueue());
    }

    @Test
    public void legacyMultiTargetAndCrossBlockedRecordsMigrateToLegacyUnverified() throws Exception {
        JSONObject multiTarget = new JSONObject()
                .put("id", "legacy_multi")
                .put("address", "bKash")
                .put("body", "hidden")
                .put("time", 1700000000000L)
                .put("method", "bkash")
                .put("trx", "LEGTRX1")
                .put("amount", 900.0)
                .put("from", "01712345678")
                .put("slot", 1)
                .put("targets", new JSONObject().put("proj_a", 1).put("proj_b", 0));

        Sms migratedMulti = Sms.fromJson(multiTarget);
        assertEquals(Sms.OwnershipState.LEGACY_UNVERIFIED, migratedMulti.ownershipState);
        assertEquals("", migratedMulti.ownerProjectId);
        assertEquals(2, migratedMulti.candidateCount);
        assertFalse(migratedMulti.canEnterUploadQueue());

        JSONObject legacyCrossBlocked = new JSONObject()
                .put("id", "legacy_blocked")
                .put("address", "bKash")
                .put("body", "hidden")
                .put("time", 1700000000000L)
                .put("method", "bkash")
                .put("trx", "LEGTRX2")
                .put("amount", 400.0)
                .put("from", "01712345678")
                .put("slot", 1)
                .put("targets", new JSONObject().put("proj_a", 3));

        Sms migratedBlocked = Sms.fromJson(legacyCrossBlocked);
        assertEquals(Sms.OwnershipState.LEGACY_UNVERIFIED, migratedBlocked.ownershipState);
        assertFalse(migratedBlocked.canEnterUploadQueue());

        JSONObject soleUploaded = new JSONObject()
                .put("id", "legacy_sole")
                .put("address", "bKash")
                .put("body", "hidden")
                .put("time", 1700000000000L)
                .put("method", "bkash")
                .put("trx", "LEGTRX3")
                .put("amount", 750.0)
                .put("from", "01712345678")
                .put("slot", 1)
                .put("targets", new JSONObject().put("proj_a", 2));

        Sms migratedSole = Sms.fromJson(soleUploaded);
        assertEquals(Sms.OwnershipState.ASSIGNED, migratedSole.ownershipState);
        assertEquals("proj_a", migratedSole.ownerProjectId);
        assertEquals(Sms.SYNC_USED, migratedSole.syncState);
        assertTrue(migratedSole.isUsed());
    }
}
