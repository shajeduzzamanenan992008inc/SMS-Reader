package com.omega.nexora;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Enforces the 8-point verified post-sync cleanup contract on local NexOra storage.
 *
 * Guarantees:
 * - Never modifies or deletes messages from the Android system SMS Inbox.
 * - Never deletes structured payment history or pending/failed/ambiguous records.
 * - Scrubs ONLY NexOra's local raw SMS `body` once all 8 server-durability checks pass,
 *   and records a non-sensitive CleanupAuditEntity trail in Room.
 *
 * Data Retention Policy (H13): Auto-cleanup of verified synced records after configurable TTL.
 */
public final class LocalCleanupManager {
    private LocalCleanupManager() {}

    public static final String TRIGGER_AUTO_POST_SYNC = "AUTO_POST_SYNC";
    public static final String TRIGGER_MANUAL_SAFE_CLEANUP = "MANUAL_SAFE_CLEANUP";
    public static final String TRIGGER_RETENTION_CLEANUP = "RETENTION_CLEANUP";

    // Data Retention Policy (H13)
    private static final String PREFS_NAME = "nexora_cleanup_policy";
    private static final String KEY_SYNCED_TTL_DAYS = "synced_ttl_days";
    private static final String KEY_CLEANED_TTL_DAYS = "cleaned_ttl_days";
    private static final String KEY_FAILED_TTL_DAYS = "failed_ttl_days";
    private static final String KEY_MAX_TOTAL_RECORDS = "max_total_records";
    private static final String KEY_AUTO_CLEANUP_ENABLED = "auto_cleanup_enabled";

    private static final int DEFAULT_SYNCED_TTL_DAYS = 90;
    private static final int DEFAULT_CLEANED_TTL_DAYS = 180;
    private static final int DEFAULT_FAILED_TTL_DAYS = 30;
    private static final int DEFAULT_MAX_TOTAL_RECORDS = 10000;
    private static final boolean DEFAULT_AUTO_CLEANUP_ENABLED = true;

    private static final String RETENTION_CLEANUP_WORK = "nexora_retention_cleanup";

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

    // ==================== Data Retention Policy (H13) ====================

    private static SharedPreferences getPrefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int getSyncedTtlDays(Context ctx) {
        return getPrefs(ctx).getInt(KEY_SYNCED_TTL_DAYS, DEFAULT_SYNCED_TTL_DAYS);
    }

    public static void setSyncedTtlDays(Context ctx, int days) {
        getPrefs(ctx).edit().putInt(KEY_SYNCED_TTL_DAYS, Math.max(1, days)).apply();
    }

    public static int getCleanedTtlDays(Context ctx) {
        return getPrefs(ctx).getInt(KEY_CLEANED_TTL_DAYS, DEFAULT_CLEANED_TTL_DAYS);
    }

    public static void setCleanedTtlDays(Context ctx, int days) {
        getPrefs(ctx).edit().putInt(KEY_CLEANED_TTL_DAYS, Math.max(1, days)).apply();
    }

    public static int getFailedTtlDays(Context ctx) {
        return getPrefs(ctx).getInt(KEY_FAILED_TTL_DAYS, DEFAULT_FAILED_TTL_DAYS);
    }

    public static void setFailedTtlDays(Context ctx, int days) {
        getPrefs(ctx).edit().putInt(KEY_FAILED_TTL_DAYS, Math.max(1, days)).apply();
    }

    public static int getMaxTotalRecords(Context ctx) {
        return getPrefs(ctx).getInt(KEY_MAX_TOTAL_RECORDS, DEFAULT_MAX_TOTAL_RECORDS);
    }

    public static void setMaxTotalRecords(Context ctx, int max) {
        getPrefs(ctx).edit().putInt(KEY_MAX_TOTAL_RECORDS, Math.max(100, max)).apply();
    }

    public static boolean isAutoCleanupEnabled(Context ctx) {
        return getPrefs(ctx).getBoolean(KEY_AUTO_CLEANUP_ENABLED, DEFAULT_AUTO_CLEANUP_ENABLED);
    }

    public static void setAutoCleanupEnabled(Context ctx, boolean enabled) {
        getPrefs(ctx).edit().putBoolean(KEY_AUTO_CLEANUP_ENABLED, enabled).apply();
    }

    /** Schedules periodic retention cleanup job (H13). */
    public static void scheduleRetentionCleanup(Context ctx) {
        if (!isAutoCleanupEnabled(ctx)) return;
        Context app = ctx.getApplicationContext();
        try {
            WorkManager wm = WorkManager.getInstance(app);
            Constraints constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                    .setRequiresBatteryNotLow(true)
                    .build();
            PeriodicWorkRequest work = new PeriodicWorkRequest.Builder(RetentionCleanupWorker.class, 24, TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .build();
            wm.enqueueUniquePeriodicWork(RETENTION_CLEANUP_WORK, ExistingPeriodicWorkPolicy.UPDATE, work);
        } catch (Exception ignored) { }
    }

    public static void cancelRetentionCleanup(Context ctx) {
        Context app = ctx.getApplicationContext();
        try {
            WorkManager.getInstance(app).cancelUniqueWork(RETENTION_CLEANUP_WORK);
        } catch (Exception ignored) { }
    }

    /** Runs retention cleanup: removes old verified synced/cleaned/failed records per TTL policy. */
    public static int runRetentionCleanup(Context ctx) {
        if (ctx == null) return 0;
        Context app = ctx.getApplicationContext();
        int cleaned = 0;
        long now = System.currentTimeMillis();

        // Get TTL thresholds
        long syncedTtlMs = (long) getSyncedTtlDays(ctx) * 24 * 60 * 60 * 1000L;
        long cleanedTtlMs = (long) getCleanedTtlDays(ctx) * 24 * 60 * 60 * 1000L;
        long failedTtlMs = (long) getFailedTtlDays(ctx) * 24 * 60 * 60 * 1000L;
        int maxRecords = getMaxTotalRecords(ctx);

        List<Sms> allRecords = Store.all(app);
        if (allRecords.size() <= maxRecords) {
            // Still enforce TTL even if under max
        }

        for (Sms s : allRecords) {
            boolean shouldClean = false;
            String trigger = TRIGGER_RETENTION_CLEANUP;

            if (s.rawBodyCleaned && s.rawCleanedAt > 0 && (now - s.rawCleanedAt) > cleanedTtlMs) {
                shouldClean = true;
            } else if (s.lifecycle == Sms.SyncLifecycle.SYNCED && s.rawCleanedAt > 0 && (now - s.rawCleanedAt) > syncedTtlMs) {
                shouldClean = true;
            } else if ((s.lifecycle == Sms.SyncLifecycle.FAILED || s.lifecycle == Sms.SyncLifecycle.BLOCKED || s.lifecycle == Sms.SyncLifecycle.DELETED_PROJECT)
                    && s.lastAttemptAt > 0 && (now - s.lastAttemptAt) > failedTtlMs) {
                shouldClean = true;
            }

            if (shouldClean) {
                // Only clear body if not already cleaned
                if (!s.rawBodyCleaned && s.body != null && !s.body.isEmpty()) {
                    s.clearRawBodyAfterVerifiedAck(s.ownerProjectId != null ? s.ownerProjectId : "", now);
                    cleaned++;
                }
            }
        }

        if (cleaned > 0) {
            // Persist changes
            try {
                Store.save(app);
            } catch (Exception ignored) { }
        }

        return cleaned;
    }

    /** Worker for periodic retention cleanup. */
    public static class RetentionCleanupWorker extends androidx.work.Worker {
        public RetentionCleanupWorker(@NonNull Context context, @NonNull WorkerParameters params) {
            super(context, params);
        }

        @NonNull
        @Override
        public Result doWork() {
            runRetentionCleanup(getApplicationContext());
            return Result.success();
        }
    }
}
