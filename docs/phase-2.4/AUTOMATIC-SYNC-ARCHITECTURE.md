# Automatic Synchronization Architecture

**Core Guarantee:** Offline SMS records automatically synchronize when network connectivity is present via `WorkManager`, without blocking foreground UX, leaking raw SMS text, or duplicating transactions across retries.

---

## 1. End-to-End Sync Pipeline

1. **Trigger Sources**:
   - **Live SMS**: `SmsReceiver.onReceive` acquires a background executor via `goAsync()` -> calls `Sync.handle(ctx, address, body, slot)` -> persists to Room/Store first (`Sync.ingest`), enqueues `SyncScheduler.enqueueImmediate(ctx)`, and attempts immediate flush if `Sync.LOCK` is available.
   - **App Launch / Foreground / Manual Tap**: `MainActivity` starts `KeepAliveService` (if enabled), invokes `SyncScheduler.ensurePeriodicScheduled(ctx)`, and triggers background sync / `Sync Now` (`btnSyncNow`).
   - **Device Reboot / Process Recovery**: `BootReceiver` restarts `KeepAliveService` and re-ensures periodic WorkManager synchronization after `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`.
   - **Pending Queue Retry**: Whenever `SyncScheduler` schedules work, `WorkManager` enforces `NetworkType.CONNECTED` and `BackoffPolicy.EXPONENTIAL` (15s immediate / 30s periodic).

2. **WorkManager Scheduling (`SyncScheduler.java`, `SyncWorker.java`)**:
   - `UNIQUE_IMMEDIATE_WORK` (`ExistingWorkPolicy.APPEND_OR_REPLACE`) with connected constraint + exponential backoff.
   - `uniqueProjectWorkName(pid)` + `projectTag(pid)` allow deterministic cancellation (`SyncScheduler.cancelProjectWork`) upon project deletion.
   - `UNIQUE_PERIODIC_WORK` (15-minute interval, `ExistingPeriodicWorkPolicy.UPDATE`) recovers missed broadcasts and polls `used` reconciliation.
   - `SyncWorker.doWork()` checks deleted-project input data, empty projects (`IDLE`), and `Store.stats(app).integrityOk` (`Result.failure()` if tampered) before executing `Sync.flush(app)`:
     - `res.ok` -> `SYNCED` + `Result.success()`
     - `AUTH_BLOCKED` / `REAUTH_REQUIRED` / `RELEASE_CERTIFICATE_NOT_CONFIGURED` -> `AUTH_BLOCKED` + `Result.failure()`
     - Transient network / `5xx` failure -> `RETRY_SCHEDULED` + `Result.retry()`

3. **Thread-Safe Serialization & Batch Upload (`Sync.java`)**:
   - `Sync.flush(ctx)` acquires `ReentrantLock LOCK` cleanly; `Sync.handle` uses `LOCK.tryLock()` -> `flushLocked(ctx)` with `finally { LOCK.unlock(); }`.
   - For **Supabase** backends (`Project.isSupabaseBackend()`), `syncSupabaseProjectBatch` uploads chunks of up to **40** eligible SMS per call to `POST /rest/v1/rpc/ingest_nexora_payments_batch`:
     - Marks chunk `SYNCING` -> calls `Api.putProjectScopedBatchSupabase(...)` -> parses per-item JSON acknowledgments:
       - `SYNCED` / `DUPLICATE_SYNCED` -> `markUploadedForOwner(p.id, serverId)` (and `markUsedForOwner` if server reports `used: true`).
       - `REJECTED` with `INVALID_RECORD` / `FORBIDDEN_FIELD` -> `markFailedForOwner` (terminal `FAILED`, excluded from retries).
       - Missing ack or retryable error -> `markRetryRequiredForOwner`.
     - HTTP `400`/`404`/`422` -> marks chunk `FAILED` before propagating `HttpError`.
     - `IOException` / `5xx` -> marks chunk `RETRY_REQUIRED` so WorkManager resumes seamlessly on reconnect.
   - For **Firebase RTDB** backends, `Sync.syncAuthorizedProject` enforces `BackendAuthorization.canUploadSms(p)`, marks items `SYNCING` -> `Api.putProjectScopedPayment` (with `if-match: null_etag`) -> `SYNCED`, reconciles `/used` status, and sends authenticated project heartbeat (never legacy root `/readers/`).

---

## 2. Sync Scope Policy & Privacy Filtering (`SmsScopePolicy.java`, `SmsRedactor.java`)

- **Default (`PAYMENT_ONLY`)**: Only verified incoming credit payment SMS (`bKash`, `Nagad`, `Rocket`) matching `SmsParser.isValidForQueue` are stored. Promos, debits, and OTP/PIN messages are discarded before persistence.
- **Explicit Consent (`ALL_ELIGIBLE_SMS`)**: Enabled only via user Settings confirmation dialog (`rowSmsScope` -> `confirmExpandedScope`), storing explicit consent state & timestamp in `Prefs`.
  - Incoming non-payment service messages are redacted (`SmsRedactor.redactPreview`), assigned `OwnershipState.UNASSIGNED` and `SyncLifecycle.UNASSIGNED`, stored locally for on-device visibility, and **never** queued for remote upload.
  - Sensitive OTP, PIN, verification code, password, CVV, and login alert messages are **always** blocked (`CAT_SENSITIVE_BLOCKED`, preview replaced with `[REDACTED_SENSITIVE_AUTH_MESSAGE]`, `SyncLifecycle.BLOCKED`) and guaranteed never to leave the device.
- **Outbound Sanitization**: Every outbound payment JSON passes `PaymentPayload.buildProjectScoped(...)` + `PaymentPayload.assertNoForbiddenKeys(...)`, transmitting strictly structured fields (`trx`, `method`, `amount`, `receivedAt`, `used`, `projectId`, `integritySeal`, `direction`, `timeDisplay`, `sender`, `idempotencyKey`, `category`, `sourceDeviceId`) and **zero** raw SMS body text.
