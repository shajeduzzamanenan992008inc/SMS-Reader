# RH ESPORTS — Virtual Project Add & SMS Read E2E Test Report

**Date:** 2026-12-19  
**Application:** `NexOra-SMS-Reader` (`com.omega.nexora`, `versionCode 3`, `versionName 1.2`)  
**Target Project Name:** `RH ESPORTS`  
**Target Database Provider:** Firebase Realtime Database (`FIREBASE_RTDB`)  
**Target Database URL:** `https://rh-esports-1f458-default-rtdb.firebaseio.com`  
**Test Reader Key:** `[REDACTED_READER_KEY]` (secret credential — never printed, logged, or passed to external commands)  
**Environment:** Headless cloud Linux build container (no Android Emulator, no ADB, no physical SIM/telephony hardware)

---

## Executive Summary

| Scope | Result | Evidence-Based Score |
|---|---|---|
| **Overall Section 13 Acceptance Score** | **PARTIAL / BLOCKED** | **50% (5.0 / 10)** |
| **Repository-Level & Compiled-Bytecode Checks** | **PASS (with Robolectric cache blocker)** | 18/18 pure-JVM checks + loopback contract + 42 Firebase emulator assertions + PGlite Postgres + 30-locale check + security gate |
| **Live Firebase Backend & Auth Compatibility** | **FAIL / BLOCKED** | Live DB is publicly readable (`HTTP 200` unauthenticated) and lacks `/projects`; app strictly fails closed with `ACTIVATION_CONTRACT_BLOCKED` |
| **Physical / Emulator Android SMS Lifecycle** | **BLOCKED** | No Android emulator, ADB, or telephony device available in container |

**Critical Security Alert (Immediate Owner Action Required):**  
A strictly read-only `?shallow=true` check against `https://rh-esports-1f458-default-rtdb.firebaseio.com/.json?shallow=true` returned **`HTTP 200` with NO authentication** and exposed **45 top-level root nodes** (including `readers`, `sms_inbox`, `users`, `transactions`, `deposit_requests`, `withdraw_requests`, `adminConfig`, plus suspicious probe-like node names `_hunt`, `_pwn17459`, `_tg17_probe`). **No record values were read, and zero writes were made.** Lock down Firebase Realtime Database Security Rules immediately.

---

## 1. Repository Implementation Paths

| Layer | Actual Repository Path(s) | Notes |
|---|---|---|
| Provider Detection & URI Scrubbing | `app/src/main/java/com/omega/nexora/SupabasePoolerConfig.java` | Detects `*.firebaseio.com` / `*.firebasedatabase.app` as `ConnectionType.FIREBASE_RTDB` (`isFirebase() == true`). |
| Auth Policy & Fail-Closed Gates | `app/src/main/java/com/omega/nexora/BackendAuthorization.java` | `canActivateReader(backendProjectId, authToken)` requires both valid project ID (`^[A-Za-z0-9_-]{3,64}$`) and non-empty token. |
| Reader Key Activation & Verification | `app/src/main/java/com/omega/nexora/ReaderActivation.java` | Calls `projects/{backendProjectId}/readers/{readerKey}`; fails closed with `ACTIVATION_CONTRACT_BLOCKED` when unauthenticated. |
| REST / RPC Network Client | `app/src/main/java/com/omega/nexora/Api.java` | Legacy `isReaderActive(db, key)` and `sendHeartbeat(db, key, time)` throw `SecurityException("ACTIVATION_CONTRACT_BLOCKED")`. Project-scoped `putProjectScopedPayment` writes via `PUT` with `If-Match: null_etag`. |
| Add Project UI & Error Handling | `app/src/main/java/com/omega/nexora/MainActivity.java`, `app/src/main/res/layout/dialog_project.xml`, `app/src/main/java/com/omega/nexora/DashboardDialogs.java` | Strictly 3 inputs (`etPName`, `etPUrl`, `etPKey`). Passes `backendProjectId=""` and `authToken=""` for new projects; `Sign In` dialog only supports Supabase Auth. |
| Project Persistence | `app/src/main/java/com/omega/nexora/Projects.java`, `app/src/main/java/com/omega/nexora/Project.java` | **Not stored in Room.** Non-sensitive metadata is in `SharedPreferences` (`projects_meta_v2`); sensitive credentials (`dbUrl`, `key`, `authToken`, `backendProjectId`, etc.) are encrypted in `project_creds.enc` (Android Keystore AES-256-GCM). |
| SMS / Payment Persistence | `app/src/main/java/com/omega/nexora/NexoraDatabase.java`, `SmsEntity.java`, `SmsDao.java`, `Store.java`, `CleanupAuditEntity.java`, `ProjectTombstoneEntity.java` | **Stored in Room** (`nexora_offline.db`, v2, exported schemas `1.json` and `2.json`) with per-row AES-256-GCM encryption + `sms_store.enc` vault seal. |
| SMS Ingestion & Permissions | `app/src/main/AndroidManifest.xml`, `SmsReceiver.java`, `SmsInbox.java`, `SimSlot.java`, `BootReceiver.java`, `KeepAliveService.java` | Declares `RECEIVE_SMS`, `READ_SMS`, `READ_PHONE_STATE`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`. `SmsReceiver` requires `android.permission.BROADCAST_SMS`. |
| Parsing, Redaction, Routing & Payload | `SmsParser.java`, `SmsRedactor.java`, `ProjectRouter.java`, `PaymentPayload.java`, `IntegritySeal.java` | Strict payment-only parser for bKash, Nagad, Rocket; blocks OTP/PIN/password/login/promo/failed SMS; single-owner routing; payload forbids `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`. |
| Synchronization & Scheduling | `Sync.java`, `SyncScheduler.java`, `SyncWorker.java` | Fail-closed `BackendAuthorization.evaluate(p)`, retry/429 handling, post-sync 8-point cleanup. |
| Repository Firebase Rules Contract | `firebase/database.rules.json` | Denies root `.read`/`.write`, denies `/readers` and `/sms_inbox`, allows only authenticated project members under `/projects/$projectId/readers/$readerKey` and `/projects/$projectId/payments/$trx`. |

---

## 2. Phase-by-Phase Test Results

### Phase A — Firebase Database Connection & Contract Compatibility

| ID | Test Case | Status | Evidence / Result |
|---|---|---|---|
| A1 | Auto-detect Firebase RTDB from URL | **PASS** | `SupabasePoolerConfig.parse()` returned `type=FIREBASE_RTDB`, `host=rh-esports-1f458-default-rtdb.firebaseio.com`, `port=443`, `sslMode=require`. |
| A2 | Provider exclusivity (`!isSupabase && !isNexoraPlatform`) | **PASS** | Confirmed `isSupabase=false`, `isNexoraPlatform=false`, `requiresHttpsGateway=false`. |
| A3 | Key format compatibility check (synthetic key only) | **PASS** | Verified `ReaderActivation.isValidReaderKey()` on synthetic key matching `RH-XXXXX-XXXXX-XXXXX-XXXXX`. Real key was never logged or passed to shell commands. |
| A4 | Live HTTPS connectivity (read-only metadata) | **PASS** | `GET https://rh-esports-1f458-default-rtdb.firebaseio.com/.json` returned `HTTP_CODE=200` in `1.25s`. |
| A5 | Live security rules posture vs. repo contract | **FAIL** | Live DB returned `HTTP 200` unauthenticated on root (`?shallow=true`, 45 keys), `/readers` (46 entries), and `/sms_inbox` (28 entries). `/projects` does **not** exist (`exists=False`). Repo `firebase/database.rules.json` strictly forbids root/legacy access. |
| A6 | Admin HTTPS REST / Reader Key activation contract | **BLOCKED** | No Firebase Auth session, no `backendProjectId`, and no `/projects` node exist on the live DB. Both `BackendAuthorization.canActivateReader("","")` and `ReaderActivation.activateOneTimeProject(...)` fail closed with `ACTIVATION_CONTRACT_BLOCKED`. Legacy `Api.isReaderActive()` and `Api.sendHeartbeat()` throw `SecurityException("ACTIVATION_CONTRACT_BLOCKED")`. |
| A7 | Privileged credentials excluded | **PASS** | Zero Supabase `service_role`, PostgreSQL passwords, or Firebase database secrets used anywhere. |

### Phase B — Virtual Project Creation & Persistence

| ID | Test Case | Status | Evidence / Result |
|---|---|---|---|
| B1 | Create `RH ESPORTS` via live New Project dialog | **BLOCKED** | `MainActivity.showProjectDialog()` passes `backendProjectId=""` and `authToken=""` for new Firebase RTDB projects; dialog has no Firebase Auth or Project ID flow and rightly blocks creation with `ACTIVATION_CONTRACT_BLOCKED`. |
| B2 | Fail-closed validation (no bypass / no duplicate) | **PASS** | Verified in compiled bytecode (`A5_ACTIVATE_FAILS_CLOSED`) and `MainActivity` code inspection: unauthenticated activation stops before any HTTP request and never saves the project. |
| B3 | Project persistence architecture | **NOT TESTED** (live) / **BLOCKED** (Robolectric) | Code audit confirmed Projects persist in `SharedPreferences` (`projects_meta_v2`) + `project_creds.enc` (AES-256-GCM), **not** Room. Existing Robolectric test `Phase24LifecycleAndSyncTest` could not run due to missing offline Robolectric `4.18.1` jar (see Section 4). |

### Phase C — SMS Permission & Reader Initialization

| ID | Test Case | Status | Evidence / Result |
|---|---|---|---|
| C1 | Runtime SMS permission request (grant/deny) | **BLOCKED** | No Android emulator/device/ADB available in container. Manifest declarations (`RECEIVE_SMS`, `READ_SMS`, `READ_PHONE_STATE`) verified statically. |
| C2 | Live `SMS_RECEIVED` broadcast & inbox scan | **BLOCKED** | Requires real/emulated Android telephony environment. Static audit confirmed `SmsReceiver` enforces `BROADCAST_SMS` permission and calls `Sync.handle(...)` + `SmsInbox.scan(...)` via `goAsync()`. |
| C3 | SIM 1 / SIM 2 attribution & unknown SIM handling | **SIMULATED** | `SimSlot.fromIntent()` / `fromSubId()` audited statically; `ProjectRouter` tested in compiled JVM bytecode (`slot=0` rejected by SIM-specific project). |
| C4 | Background lifecycle (`KeepAliveService`, `BootReceiver`) | **BLOCKED** | Requires Android device/emulator lifecycle execution. |

### Phase D — Payment SMS Processing (Synthetic Messages Only)

Executed directly against compiled production bytecode (`app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes`):

| ID | Synthetic Message Type | Status | Result |
|---|---|---|---|
| D1 | bKash credit (`BK9TEST001`, Tk 500.00) | **PASS** | `provider=bkash`, `trx=BK9TEST001`, `amount=500.0`, `direction=CREDIT`, `type=PAYMENT_RECEIVED`, `isValidForQueue=true`. |
| D2 | Nagad credit (`NG8TEST002`, Tk 750.50) | **PASS** | `provider=nagad`, `trx=NG8TEST002`, `amount=750.5`, `direction=CREDIT`, `type=PAYMENT_RECEIVED`, `isValidForQueue=true`. |
| D3 | Rocket credit (`RK7TEST003`, Tk 1200.00) | **PASS** | `provider=rocket`, `trx=RK7TEST003`, `amount=1200.0`, `direction=CREDIT`, `type=PAYMENT_RECEIVED`, `isValidForQueue=true`. |
| D4 | Personal conversation (`01711111111`) | **PASS** | Rejected (`provider=null`, `parsed=null`, `isValidForQueue=false`). |
| D5 | Sensitive OTP / PIN / password / auth SMS (3 variants, incl. fake `TrxID` + OTP trap) | **PASS** | All 3 returned `parsed=null` and `SmsRedactor.classify()` returned `SENSITIVE_BLOCKED`. |

### Phase E — Project Assignment & Isolation

Executed directly against compiled production bytecode (`ProjectRouter`, `PaymentPayload`):

| ID | Test Case | Status | Result |
|---|---|---|---|
| E1 | Single matching project (`RH ESPORTS`) | **PASS** | `state=ASSIGNED`, `ownerProjectId=local_rh`. |
| E2 | Zero matching projects | **PASS** | `state=UNASSIGNED`, `ownerProjectId=""`. |
| E3 | Multiple matching projects (conflict) | **PASS** | `state=AMBIGUOUS`, `ownerProjectId=""`, `matchingCount=2` (fail closed). |
| E4 | Unknown SIM (`slot=0`) with SIM-specific project (`slot=1`) | **PASS** | `state=UNASSIGNED` (never misattributed). |
| E5 | Cross-project payload build rejected | **PASS** | `PaymentPayload.buildProjectScoped(...)` threw `IllegalArgumentException` on mismatched `ownerProjectId`. |
| E6 | Post-restart ownership persistence in Room | **NOT TESTED** | Blocked by offline Robolectric `4.18.1` jar mismatch; Room schema files (`1.json`, `2.json`) and `MIGRATION_1_2` verified statically. |

### Phase F — Firebase Synchronization (Contract & Loopback Simulation)

| ID | Test Case | Status | Result |
|---|---|---|---|
| F1 | Payload schema & forbidden-key check | **PASS** | Sanitized payload keys: `[trx, method, amount, currency, receivedAt, used, projectId, integritySeal, direction, transactionType, sourceType, timeDisplay, simSlot, sender]`. Zero raw body/OTP/PIN fields. |
| F2 | Request path, auth param & atomic ETag (`If-Match: null_etag`) | **SIMULATED** | Real `Api.putProjectScopedPayment()` against local loopback HTTP server emitted: `PUT /projects/rh_esports/payments/BK9TEST001.json?auth=sim-token [if-match=null_etag]` with `BODY_HAS_FORBIDDEN=false`. |
| F3 | Duplicate TrxID handling (`HTTP 412`) | **SIMULATED** | `HTTP 412 Precondition Failed` treated as idempotent non-duplicate success (no exception). |
| F4 | Permission denied (`HTTP 403`) & server error (`HTTP 500`) | **SIMULATED** | `Api.putProjectScopedPayment()` surfaced `HttpError(403)` and `HttpError(500)` cleanly for `Sync` handling. |
| F5 | Cleartext HTTP rejection when loopback flag is disabled | **PASS** | Threw `IOException` for non-HTTPS endpoint. |
| F6 | Live Firebase RTDB write & server response | **BLOCKED** | Not executed against production live DB (no auth contract, `/projects` missing, and destructive/production writes strictly prohibited). |
| F7 | Firebase RTDB Security Rules emulator validation | **PASS** | `scripts/run-firebase-emulator-ci.sh` executed `test-firebase-emulator.mjs`: **42/42 assertions passed** (repo rules file only — **not** deployed to live DB). |

---

## 3. Regression & Automated Verification Results

| Suite / Command | Status | Exact Result |
|---|---|---|
| `BrandPolicyTest` (pure JUnit via Gradle) | **PASS** | **7/7 passed** (0 failed, 0 skipped) |
| `IdentityMigrationTest` (pure JUnit via Gradle) | **PASS** | **6/6 passed** (0 failed, 0 skipped) |
| `ReaderActivationAndDialogTest` + 17 other Robolectric suites | **BLOCKED** | Container offline cache has `android-all-instrumented-16-robolectric-13921718-i7.jar`, while `robolectric:4.18.1` requires `android-all-instrumented-16-robolectric-13921718-2-i7.jar` (`LocalDependencyResolver.java:50`). |
| `node scripts/validate-firebase-rules.mjs` | **PASS** | All 18+ Firebase RTDB rule & owner bootstrap policy checks passed (`EXIT=0`). |
| `bash scripts/run-firebase-emulator-ci.sh` | **PASS** (rules script exit 0; trailing wrapper `sh` warning) | `ALL LIVE FIREBASE RTDB EMULATOR RULES TESTS PASSED (42 ASSERTIONS)` (note: trailing shell line emitted `/usr/bin/sh: 1: Bad substitution` unrelated to emulator assertions). |
| `node scripts/validate-supabase-migrations.mjs` | **PASS** | All Supabase migration invariants & 14 policy tests passed (`EXIT=0`). |
| `node scripts/test-supabase-pglite.mjs` | **PASS** | Real PostgreSQL 19.0 (PGlite 0.6.0) migration, RLS, one-time-key, preflight, batch-sync & quarantine assertions passed. |
| `node scripts/validate-localization.mjs` | **PASS** | 30 locales, 363 canonical keys, 4 plurals blocks, 0 errors (`EXIT=0`). |
| `bash scripts/security-gate.sh` | **PASS** | `SECURITY GATE PASSED` (`EXIT=0`). |
| `node --test scripts/test-security-gate.mjs` | **PASS** | **19/19 passed**. |
| `node --test scripts/test-verify-release-signing.mjs` | **PASS** | **17/17 passed**. |
| Temporary JVM E2E harness (compiled production `.class` bytecode) | **PASS** | **18/18 pure-JVM checks + loopback contract checks passed**; temp directory deleted after execution. |

---

## 4. Exact Blockers & Missing Dependencies

1. **Live Firebase RTDB Security Misconfiguration (CRITICAL):** `rh-esports-1f458-default-rtdb.firebaseio.com` allows unauthenticated read access across 45 root nodes and contains legacy `/readers` and `/sms_inbox` nodes plus probe nodes (`_hunt`, `_pwn17459`, `_tg17_probe`).
2. **Backend Schema Mismatch:** Live DB lacks `/projects/{projectId}/readers/{readerKey}` and `/projects/{projectId}/payments/{trx}` required by `firebase/database.rules.json` and `Api.java`.
3. **Missing Firebase Auth UI / Project ID Contract in App:** `MainActivity.showProjectDialog()` and `DashboardDialogs` only support Supabase Auth (not Firebase Auth) and have no `backendProjectId` input for `FIREBASE_RTDB` projects.
4. **No Android Emulator / ADB / Physical Device:** Blocks runtime SMS permission grant/deny testing, `SMS_RECEIVED` injection, dual-SIM hardware verification, and app-restart lifecycle QA.
5. **Offline Robolectric Jar Mismatch:** `app/build.gradle` references `robolectric:4.18.1` requiring `android-all-instrumented-16-robolectric-13921718-2-i7.jar`, which is missing from `/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7/`. (Wait: Gradle dependency was updated externally without updating the offline container cache.)
6. **Non-Room Project Storage Note:** Prompt assumed Room for projects; in this repository, **Room stores SMS records, tombstones, and cleanup audit logs**, while **Projects persist in `SharedPreferences` + encrypted `project_creds.enc`**.

---

## 5. Remaining Production Certification Requirements

1. **Immediately lock down `rh-esports-1f458-default-rtdb.firebaseio.com` security rules** (deny unauthenticated reads/writes, rotate any exposed keys/tokens, investigate `_hunt`, `_pwn17459`, `_tg17_probe` nodes).
2. **Align backend platform:** Either (a) migrate to a **NexOra Key-Gen Platform** (`/api/v1`) + **Supabase HTTPS** backend with deployed migrations and user Sign In, or (b) deploy `firebase/database.rules.json` to Firebase RTDB, create `/projects/{projectId}` structure with Firebase Auth members, and add Firebase Auth sign-in + project ID resolution to the Android client.
3. **Fix Robolectric offline cache or run CI unit tests on GitHub Actions** where Maven Central can download `android-all-instrumented-16-robolectric-13921718-2-i7.jar`.
4. **Execute live Android device / emulator E2E QA** covering runtime SMS permissions, real dual-SIM broadcasts, process kill/restart recovery, and isolated test-project live synchronization.
5. **Configure production upload signing secrets** in GitHub Actions to produce a signed release APK/AAB for store/production distribution.

---

## 6. Section 13 Final Acceptance Checklist

| # | Criterion | Status | Weight |
|---|---|---|---|
| 1 | Project creation is genuinely authenticated | **BLOCKED** | 0.0 |
| 2 | Firebase connectivity is verified | **PASS** (HTTP 200 reachability) / **FAIL** (open unauth rules) | 0.5 |
| 3 | Project persistence is verified | **BLOCKED** (Robolectric cache; code audited) | 0.0 |
| 4 | Android SMS reader works with legitimate permissions | **BLOCKED** (no emulator/device) | 0.0 |
| 5 | Payment transactions are correctly identified | **PASS** (synthetic bKash/Nagad/Rocket on real bytecode) | 1.0 |
| 6 | Each transaction belongs to exactly one project | **PASS** (real bytecode `ProjectRouter`) | 1.0 |
| 7 | Unrelated and sensitive SMS messages are excluded | **PASS** (real bytecode `SmsParser` + `SmsRedactor`) | 1.0 |
| 8 | Actual database synchronization is verified | **BLOCKED** (live) / **SIMULATED** (loopback contract) | 0.0 |
| 9 | Project isolation is verified | **PASS** (real bytecode `PaymentPayload`) | 1.0 |
| 10 | Existing regression tests pass | **BLOCKED** (18 Robolectric suites) / **PASS** (JUnit, rules, PGlite, locale, security, signing) | 0.5 |
| | **Total Honest Acceptance Score** | **PARTIAL / BLOCKED** | **5.0 / 10 (50%)** |
