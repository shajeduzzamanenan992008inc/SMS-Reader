package com.omega.nexora;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.BackoffPolicy;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.concurrent.TimeUnit;

/**
 * WorkManager background worker responsible for automatic offline-to-online SMS synchronization
 * with exponential backoff and strict deleted-project tombstone checks.
 */
public class SyncWorker extends Worker {

    public static final String EXTRA_PROJECT_ID = "extra_project_id";
    public static final String PREF_WORKER_STATE = "sync_worker_state";
    public static final String EXTRA_RETRY_COUNT = "extra_retry_count";
    private static final int MAX_RETRY_COUNT = 10;
    private static final double JITTER_FACTOR = 0.25; // ±25% jitter

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        // Check for cancellation
        if (isStopped()) {
            setWorkerStatus(getApplicationContext(), "CANCELLED");
            return Result.failure();
        }

        Context app = getApplicationContext();
        String targetProjectId = getInputData().getString(EXTRA_PROJECT_ID);
        int retryCount = getInputData().getInt(EXTRA_RETRY_COUNT, 0);

        if (targetProjectId != null && !targetProjectId.trim().isEmpty()) {
            if (Projects.isDeleted(app, targetProjectId)) {
                Store.quarantineDeletedProject(app, targetProjectId);
                return Result.success();
            }
        }

        if (!Projects.hasAny(app)) {
            setWorkerStatus(app, "IDLE");
            return Result.success();
        }

        Store.Stats before = Store.stats(app);
        if (!before.integrityOk) {
            setWorkerStatus(app, "INTEGRITY_BLOCKED");
            return Result.failure();
        }

        setWorkerStatus(app, "SYNCING");
        SyncResult res = Sync.flush(app);
        if (res.ok) {
            setWorkerStatus(app, "SYNCED");
            return Result.success();
        }

        String msg = res.message != null ? res.message : "";
        // Non-retryable errors: fail permanently
        if (msg.contains(BackendAuthorization.CODE_BLOCKED)
                || msg.contains(BackendAuthorization.CODE_REAUTH_REQUIRED)
                || msg.contains(BackendAuthorization.CODE_INSTALLATION_REVOKED)
                || msg.contains(BackendAuthorization.CODE_PERMISSION_DENIED)
                || msg.contains("PROJECT_ARCHIVED")
                || msg.contains("PROJECT_EXPIRED")
                || msg.contains("UNAUTHORIZED")
                || msg.contains(Brand.CODE_RELEASE_CERT_MISSING)) {
            setWorkerStatus(app, "AUTH_BLOCKED");
            return Result.failure();
        }

        // Check max retry count
        if (retryCount >= MAX_RETRY_COUNT) {
            setWorkerStatus(app, "MAX_RETRIES_EXCEEDED");
            return Result.failure();
        }

        // Add jitter to backoff: ±25%
        long baseBackoffMs = 15_000L; // 15 seconds base
        long jitterMs = (long) (baseBackoffMs * JITTER_FACTOR * (Math.random() * 2 - 1));
        long backoffMs = Math.max(5_000L, baseBackoffMs + jitterMs); // Min 5 seconds

        setWorkerStatus(app, "RETRY_SCHEDULED");
        return Result.retry().setBackoffCriteria(BackoffPolicy.EXPONENTIAL, backoffMs, TimeUnit.MILLISECONDS);
    }

    static void setWorkerStatus(Context c, String state) {
        Prefs.sp(c).edit().putString(PREF_WORKER_STATE, state != null ? state : "IDLE").apply();
    }

    static String getWorkerStatus(Context c) {
        return Prefs.sp(c).getString(PREF_WORKER_STATE, "IDLE");
    }
}
