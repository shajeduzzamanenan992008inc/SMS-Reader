package com.omega.nexora;

import android.content.Context;

import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Schedules WorkManager network-constrained background synchronization jobs and cancels
 * per-project jobs deterministically upon Project deletion.
 */
public final class SyncScheduler {
    private SyncScheduler() {}

    public static final String UNIQUE_IMMEDIATE_WORK = "nexora_auto_sync_immediate";
    public static final String UNIQUE_PERIODIC_WORK = "nexora_auto_sync_periodic";

    public static String projectTag(String projectId) {
        return "nexora_sync_project_" + (projectId != null ? projectId.trim() : "");
    }

    public static String uniqueProjectWorkName(String projectId) {
        return "nexora_sync_project_work_" + (projectId != null ? projectId.trim() : "");
    }

    public static Constraints connectedConstraints() {
        return new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build();
    }

    public static void enqueueImmediate(Context c) {
        enqueueImmediate(c, 0);
    }

    public static void enqueueImmediate(Context c, int retryCount) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        List<Project> active = Projects.all(app);
        if (active.isEmpty()) return;

        try {
            OneTimeWorkRequest.Builder req = new OneTimeWorkRequest.Builder(SyncWorker.class)
                    .setConstraints(connectedConstraints())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, SyncWorker.jitteredBackoffMs(15_000L), TimeUnit.MILLISECONDS)
                    .setInputData(new Data.Builder().putInt(SyncWorker.EXTRA_RETRY_COUNT, retryCount).build())
                    .addTag("nexora_sync_global");
            for (Project p : active) {
                if (p.active && !Projects.isDeleted(app, p.id)) {
                    req.addTag(projectTag(p.id));
                }
            }
            WorkManager.getInstance(app).enqueueUniqueWork(
                    UNIQUE_IMMEDIATE_WORK,
                    ExistingWorkPolicy.APPEND_OR_REPLACE,
                    req.build()
            );
            ensurePeriodicScheduled(app);
        } catch (Exception ignored) { }
    }

    public static void enqueueForProject(Context c, String projectId) {
        enqueueForProject(c, projectId, 0);
    }

    public static void enqueueForProject(Context c, String projectId, int retryCount) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return;
        Context app = c.getApplicationContext();
        String pid = projectId.trim();
        if (Projects.isDeleted(app, pid)) return;

        try {
            OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(SyncWorker.class)
                    .setConstraints(connectedConstraints())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, SyncWorker.jitteredBackoffMs(15_000L), TimeUnit.MILLISECONDS)
                    .setInputData(new Data.Builder()
                            .putString(SyncWorker.EXTRA_PROJECT_ID, pid)
                            .putInt(SyncWorker.EXTRA_RETRY_COUNT, retryCount)
                            .build())
                    .addTag(projectTag(pid))
                    .build();
            WorkManager.getInstance(app).enqueueUniqueWork(
                    uniqueProjectWorkName(pid),
                    ExistingWorkPolicy.REPLACE,
                    req
            );
            ensurePeriodicScheduled(app);
        } catch (Exception ignored) { }
    }

    public static void ensurePeriodicScheduled(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        try {
            WorkManager wm = WorkManager.getInstance(app);
            if (!Projects.hasAny(app)) {
                wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK);
                wm.cancelUniqueWork(UNIQUE_IMMEDIATE_WORK);
                return;
            }
            PeriodicWorkRequest periodic = new PeriodicWorkRequest.Builder(SyncWorker.class, 15, TimeUnit.MINUTES)
                    .setConstraints(connectedConstraints())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .addTag("nexora_sync_periodic")
                    .build();
            wm.enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_WORK,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    periodic
            );
        } catch (Exception ignored) { }
    }

    public static void cancelProjectWork(Context c, String projectId) {
        if (c == null || projectId == null || projectId.trim().isEmpty()) return;
        Context app = c.getApplicationContext();
        String pid = projectId.trim();
        try {
            WorkManager wm = WorkManager.getInstance(app);
            wm.cancelUniqueWork(uniqueProjectWorkName(pid));
            wm.cancelAllWorkByTag(projectTag(pid));
            if (!Projects.hasAny(app)) {
                wm.cancelUniqueWork(UNIQUE_IMMEDIATE_WORK);
                wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK);
            }
        } catch (Exception ignored) { }
    }

    /** Cancels all sync work for retry cancellation (E7). */
    public static void cancelAllSyncWork(Context c) {
        if (c == null) return;
        Context app = c.getApplicationContext();
        try {
            WorkManager wm = WorkManager.getInstance(app);
            wm.cancelUniqueWork(UNIQUE_IMMEDIATE_WORK);
            wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK);
            for (Project p : Projects.all(app)) {
                wm.cancelUniqueWork(uniqueProjectWorkName(p.id));
                wm.cancelAllWorkByTag(projectTag(p.id));
            }
        } catch (Exception ignored) { }
    }
}
