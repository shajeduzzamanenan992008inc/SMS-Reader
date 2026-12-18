package com.omega.nexora;

import android.content.Context;

import java.util.UUID;

/**
 * Enforces the 8-point verified post-sync cleanup contract on local NexOra storage.
 *
 * Guarantees:
 * - Never modifies or deletes messages from the Android system SMS Inbox.
 * - Never deletes structured payment history or pending/failed/ambiguous records.
 * - Scrubs ONLY NexOra's local raw SMS `body` once all 8 server-durability checks pass,
 *   and records a non-sensitive CleanupAuditEntity trail in Room.
 */
public final class LocalCleanupManager {
    private LocalCleanupManager() {}

    public static final String TRIGGER_AUTO_POST_SYNC = "AUTO_POST_SYNC";
    public static final String TRIGGER_MANUAL_SAFE_CLEANUP = "MANUAL_SAFE_CLEANUP";

    public static boolean isEligibleForVerifiedCleanup(Context ctx, Sms s, String expectedProjectId) {
        if (ctx == null || s == null || expectedProjectId == null || expectedProjectId.trim().isEmpty()) {
            return false;
        }
        String pid = expectedProjectId.trim();
        // 1. Verified owner project match
        if (!s.isAssignedTo(pid)) return false;
        // 2. Owner project exists and is not deleted
        if (Projects.isDeleted(ctx, pid) || Projects.findById(ctx, pid) == null) return false;
        // 3. Valid payment transaction ID
        if (!SmsParser.isValidTrxId(s.trx)) return false;
        // 4. Terminal synced lifecycle
        if (s.lifecycle != Sms.SyncLifecycle.SYNCED || !s.isUploaded()) return false;
        // 5. Durable server persistence confirmed
        if (!s.durableConfirmed) return false;
        // 6. Non-empty server acknowledgment reference
        if (s.serverAckRef == null || s.serverAckRef.trim().isEmpty()) return false;
        // 7. Not pending, syncing, retryable, failed, blocked, ambiguous, unassigned, or deleted_project
        if (s.canEnterUploadQueue()
                || (s.lastSyncError != null && !s.lastSyncError.trim().isEmpty())
                || s.ownershipState != Sms.OwnershipState.ASSIGNED) {
            return false;
        }
        // 8. Local raw SMS body still present and not yet cleaned
        return !s.rawBodyCleaned && s.body != null && !s.body.isEmpty();
    }

    static boolean cleanVerifiedRecord(Context ctx, Sms s, String expectedProjectId, String triggerMode) {
        if (!isEligibleForVerifiedCleanup(ctx, s, expectedProjectId)) {
            return false;
        }
        long now = System.currentTimeMillis();
        s.clearRawBodyAfterVerifiedAck(expectedProjectId.trim(), now);
        try {
            CleanupAuditEntity audit = new CleanupAuditEntity();
            audit.id = UUID.randomUUID().toString();
            audit.smsId = s.id;
            audit.projectId = expectedProjectId.trim();
            audit.trx = s.trx;
            audit.serverAckRef = s.serverAckRef;
            audit.triggerMode = triggerMode != null ? triggerMode : TRIGGER_AUTO_POST_SYNC;
            audit.cleanedAt = now;
            NexoraDatabase.getInstance(ctx).smsDao().insertCleanupAudit(audit);
        } catch (Exception ignored) { }
        return true;
    }
}
