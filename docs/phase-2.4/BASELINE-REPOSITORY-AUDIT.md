# Phase 2.4 Baseline Repository Audit

**Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader` (`NexOra-SMS-Reader`, branch `main`)  
**Package:** `com.omega.nexora`  
**Founder & Builder:** Shajeduzzaman Enan  
**Scope:** End-to-end source, database schema, build, and localization audit for Phase 2.4 (One-Time Reader Key + Supabase Pooler + Offline-First Room Storage + Automatic WorkManager Sync + Project Lifecycle).

---

## 1. Environment & Tooling Reality Check

| Check | Command | Observed State |
|---|---|---|
| **Git Workspace** | `git status --short` | `.git` directory is absent in this AI Studio container snapshot; local workspace inspection runs cleanly with `bash scripts/security-gate.sh --skip-git`. |
| **Separate Key-Gen Repo** | `NexOra-Database-key-Gen` | Confirmed absent and untouched per non-modification rule. |
| **Gradle / Android Toolchain** | `./gradlew` | Gradle 9.3.1, AGP, Java 17 target compatibility, `compileSdk 36`, `targetSdk 36`, `minSdk 24`, Room `2.7.0`, WorkManager `2.10.0`, Robolectric `4.16.1`. |
| **PostgreSQL Execution** | `node scripts/test-supabase-pglite.mjs` | Real compiled PostgreSQL 19.0 (PGlite `0.6.0`) ephemeral `/tmp` engine available for executing all SQL migrations cleanly offline. |
| **Firebase Rules Emulator** | `bash scripts/run-firebase-emulator-ci.sh` | Live local Firebase RTDB emulator available for rules verification. |
| **Physical Android Device / Live Supabase Cloud** | `adb devices` | **0** physical devices/emulators attached; live Supabase Cloud project credentials and live user OAuth sessions are not configured in container (`NOT VERIFIED LIVE`). |

---

## 2. Baseline Findings & Defects Closed During Phase 2.4 Hardening

Before edits, the repository already contained partial Phase 2.4 primitives (`NexoraDatabase`, `SmsEntity`, `ProjectTombstoneEntity`, `SupabasePoolerConfig`, `ReaderActivation`, `SyncScheduler`, `SyncWorker`, `SmsScopePolicy`, `SmsRedactor`, and `supabase/migrations/202612170005_nexora_one_time_reader_keys_and_batch_sync.sql`). Deep source audit identified the following real implementation gaps fixed in this pass:

1. **Localization Build & Parity Blocker (750 Missing Keys + Escaped `\x27` Literals)**:
   - Baseline `node scripts/validate-localization.mjs` failed with **750 errors**: all 25 new Phase 2.4 string keys (`label_db_telemetry_title` through `state_deleted_project`) existed only in `values/strings.xml` and were missing from all 30 localized `values-*/strings.xml` packs.
   - `values-fr/strings.xml` and `values-it/strings.xml` also contained literal `\x27` sequences (and initial updates in `values-tr`, `values-nl` risked the same) instead of valid Android XML `\'`.
   - **Fixed**: Added accurate, native translations for all 25 keys across all 30 languages and normalized all `\x27` escapes to `\'`.
2. **Broken Lost-Response Recovery Nonce Persistence (`Projects.java`, `ReaderActivation.java`)**:
   - `ReaderActivation.activateOneTimeProject` previously generated a fresh random `UUID` whenever `recoveryNonce` was empty, meaning network drops / HTTP `5xx` responses after server-side key consumption could not recover idempotently without user-supplied nonce plumbing.
   - **Fixed**: Added `PENDING_NONCES_PREF_KEY` (`pending_activation_nonces_v1`) persistence in `Projects` (`peekPendingActivationNonce`, `getOrCreatePendingActivationNonce`, `clearPendingActivationNonce` keyed by `sha256(endpointOrUrl + "|" + keyFingerprint)`). `ReaderActivation` reuses the persisted nonce across interrupted retries and clears it only upon activation success or permanent key rejection (`409 KEY_ALREADY_USED`, `KEY_REVOKED`, `PROJECT_INACTIVE`, `KEY_NOT_FOUND`), while bypassing local consumption block solely when an active pending recovery nonce is in flight.
3. **`Sync.handle` Lock Race & Missing `SYNCING`/`FAILED` Transitions (`Sync.java`, `Sms.java`, `Store.java`, `SmsDao.java`)**:
   - `Sync.handle` previously did `if (LOCK.tryLock()) { LOCK.unlock(); flush(ctx); }`, leaving a brief TOCTOU unlock window before `flush(ctx)`. Replaced with direct `if (LOCK.tryLock()) { try { flushLocked(ctx); } ... finally { LOCK.unlock(); } }`.
   - `Sync.flushLocked` lacked explicit `SecurityException` isolation in its per-project loop (allowing mid-flight project deletion/quarantine to abort sibling project syncs). Fixed so per-project exceptions only quarantine/report that project.
   - `Sms.markSyncingForOwner` and `Sms.markFailedForOwner` were added; `Sync` now marks outbound records `SYNCING` before RPC/HTTP calls, promotes server-rejected non-retryable records (`INVALID_RECORD`, `FORBIDDEN_FIELD`, HTTP `400`/`404`/`422`) to terminal `SyncLifecycle.FAILED` (preventing infinite retry loops), and marks transient failures `RETRY_REQUIRED`.
   - `Store.updateBatchForOwner` added for atomic single-write batch updates; `Store.quarantineDeletedProject` and `SmsDao.quarantineDeletedProject` widened to quarantine `RECEIVED`, `PENDING`, `SYNCING`, and `RETRY_REQUIRED` queues upon project deletion.
4. **Remote Project Deactivation Hook & Error Mapping (`MainActivity.java`)**:
   - Mapped `ReaderActivation.Status.PROJECT_INACTIVE` explicitly to `R.string.err_key_disabled` in `MainActivity`.
   - Updated `MainActivity.confirmDelete` to dispatch best-effort daemon `deactivate_nexora_project` RPC when deleting an authenticated Supabase project while always guaranteeing immediate offline local deletion + queue quarantine without restoring consumed Reader Keys.
5. **Migration `0005` Untested in Automated Scripts (`validate-supabase-migrations.mjs`, `test-supabase-pglite.mjs`)**:
   - Neither script checked or executed `202612170005_nexora_one_time_reader_keys_and_batch_sync.sql`.
   - **Fixed**: Added full static assertions and real PostgreSQL 19.0 PGlite execution coverage for migration `0005`.

---

## 3. Baseline Component & Architecture Inventory

| Layer | Key Files |
|---|---|
| **One-Time Activation & Auth** | `ReaderActivation.java`, `BackendAuthorization.java`, `Projects.java`, `Project.java`, `Prefs.java` |
| **Supabase Pooler Parsing & Network** | `SupabasePoolerConfig.java`, `Api.java`, `PaymentPayload.java`, `IntegritySeal.java`, `HttpError.java` |
| **Offline-First Room & Encrypted Store** | `NexoraDatabase.java`, `SmsEntity.java`, `ProjectTombstoneEntity.java`, `SmsDao.java`, `Store.java`, `Sms.java`, `AndroidKeyStoreCipher.java`, `app/schemas/com.omega.nexora.NexoraDatabase/1.json` |
| **Auto Sync, Intake & Filtering** | `Sync.java`, `SyncScheduler.java`, `SyncWorker.java`, `SmsReceiver.java`, `SmsInbox.java`, `BootReceiver.java`, `KeepAliveService.java`, `ProjectRouter.java`, `SmsParser.java`, `SmsScopePolicy.java`, `SmsRedactor.java` |
| **Backend SQL & Rules** | `supabase/migrations/202611230001..202612170005`, `firebase/database.rules.json` |
| **Verification Scripts & Tests** | `scripts/validate-supabase-migrations.mjs`, `scripts/test-supabase-pglite.mjs`, `scripts/validate-localization.mjs`, `scripts/security-gate.sh`, `scripts/run-firebase-emulator-ci.sh`, `app/src/test/java/com/omega/nexora/Phase24LifecycleAndSyncTest.java` |
