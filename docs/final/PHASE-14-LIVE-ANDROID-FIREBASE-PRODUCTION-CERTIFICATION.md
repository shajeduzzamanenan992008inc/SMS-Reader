# PHASE 14 — Live Android Device Certification & Production Firebase Sync Enablement

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader.git` (target branch: `main`)  
**Scope:** Firebase-first runtime verification, RTDB security rules validation, token-exchange contract, and production readiness audit. No Supabase modifications, commits, pushes, releases, or production Firebase writes/deployments were performed.

---

## Status Legend

- `IMPLEMENTED` — Present in application/repository source code.
- `UNIT-TESTED` — Verified via local JVM/Robolectric tests or Node/emulator test suites executed in this turn.
- `EMULATOR-VERIFIED` — Executed against a live Android Virtual Device (AVD) or Firebase Emulator (explicitly distinguished below).
- `PHYSICAL-DEVICE-VERIFIED` — Executed on a real physical Android handset (including Dual-SIM where noted).
- `PRODUCTION-BACKEND-VERIFIED` — Verified end-to-end against live production Firebase Auth/RTDB and token-exchange services.
- `NOT RUN` — Could not execute in this environment due to missing runtime capability (AVD/KVM/device).
- `BLOCKED` — Cannot proceed without external server-side capability, secrets, or explicit owner approval.
- `OWNER ACTION REQUIRED` — Requires explicit owner implementation, approval, secret configuration, or physical-device QA.

---

## 1. Repository Baseline & HEAD

| Item | Observed Value |
|---|---|
| Local `.git` metadata | **Absent (`NO_DOT_GIT`)** — workspace contains no `.git` directory; `git rev-parse HEAD` cannot be computed locally. |
| Last documented remote HEAD | `2e413a10bf54ae258476f4d68e5417b1c6176d91` (per `docs/final/PHASE-13-FIREBASE-SYNC-DELETE-TYPOGRAPHY-SIGNIN-REMOVAL.md`; not independently re-verified via Git). |
| App Identity | `NexOra-SMS-Reader` (`com.omega.nexora`), `versionCode=3`, `versionName="1.2"` |
| Android SDK Config | `minSdk=24`, `targetSdk=36`, `compileSdk=36`, Java `17` source/target, Gradle `9.9.4` |
| Host Toolchain | OpenJDK `21.0.13.1`, Node `v22.24.0`, Firebase CLI `15.38.1`, `ANDROID_SDK_ROOT=/opt/android/sdk` (`ANDROID_HOME` unset) |
| Release Cert Pinning (`Brand.CERT`) | Empty (`""`) — release builds fail closed with `RELEASE_CERTIFICATE_NOT_CONFIGURED`. |
| Worktree Composition | Contains Phase 13 Firebase-first files (`FirebaseProjectAdd.java`, `PrivacyDisclosures.java`, `Phase13RemediationTest.java`) plus existing Phase 2.7 Universal Key-Gen integration code and `Phase27UniversalReaderKeyTest.java`. |
| Firebase Scope Compliance | **Confirmed** — zero Supabase files modified; zero production Firebase writes or rule deployments performed. |

---

## 2. Phase 13 Regression Status

| Area | Status | Notes |
|---|---|---|
| Firebase fail-closed `AUTH_BLOCKED` on unauthenticated direct add | `UNIT-TESTED` | Verified in `Phase13RemediationTest` and `FirebaseProjectAddTest` (15 tests). Zero outbound HTTP writes without project-scoped auth. |
| Authorized project-scoped RTDB upload pipeline (`PUT .../payments/{trx}.json`, `GET .../used.json`, `PUT .../readers/{key}/lastSeen.json`) | `UNIT-TESTED` | Verified against local loopback mock RTDB server in `Phase13RemediationTest`. |
| `401` (`REAUTH_REQUIRED`) vs `403` (`PERMISSION_DENIED`) differentiation | `UNIT-TESTED` | `401` marks `requiresReauth = true` and clears token; `403` preserves token and sets `PERMISSION_DENIED`. |
| Visible Project Delete button & quarantine / no resurrection | `UNIT-TESTED` | Verified >=48dp touch target, confirmation dialog, cancellation preservation, tombstone quarantine, and multi-project isolation. |
| Transactions typography & zero letter spacing | `UNIT-TESTED` | Verified light/dark themes, recycled ViewHolders, tabular numerals, and non-Orbitron heading/amount rendering. |
| Removal of Sign-In UI, dialogs, and unused strings | `UNIT-TESTED` | Zero matching IDs, `showSupabaseAuthDialog`, or removed string keys; all 30 locales pass validator. |
| Full JVM + Robolectric test suite | `UNIT-TESTED` | **22/22 suites, 145/145 tests PASS, 0 failures, 0 errors, 0 skipped.** |
| Phase 13 Lint Report Discrepancy | `IMPLEMENTED` | **Audit finding:** `app/build/reports/lint-results-debug.xml` reports **0 errors, 145 `Warning` entries** (Phase 13 report stated "0 warnings, 145 `none` informational entries"). None are build-breaking errors; see Section 11 for breakdown. |
| Debug APK Hash Difference vs Phase 13 | `IMPLEMENTED` | Current `app-debug.apk` SHA-256 (`a184f269...`) differs from Phase 13's recorded hash (`4ec8ab89...`) because the workspace includes subsequent snapshot/Phase 2.7 files. |

---

## 3. Backend Token-Exchange Contract (Missing Server-Side Capability)

### Current Gap
- No server-side Firebase Reader Key activation or Firebase Auth token-exchange endpoint exists in this repository.
- `firebase/bootstrap/provisionProjectOwner.mjs` only implements **initial project owner bootstrap** (verifying a caller's Firebase ID token via Admin SDK and atomically writing `/projects/{projectId}/ownerUid` and `/projects/{projectId}/members/{uid} = "owner"`). It does **not** activate Reader Keys or issue reader-scoped Firebase credentials.
- Direct Firebase Project Add (`FirebaseProjectAdd.addProject()`) calls `GET {dbUrl}/readers/{readerKey}.json`, which is permanently blocked (`".read": false, ".write": false`) under hardened `firebase/database.rules.json` and does not yield `backendProjectId` or `authToken`.
- **Android must never** bundle Firebase Admin SDK credentials, service-account private keys, or custom-token signing secrets, and must never bypass `BackendAuthorization.evaluate()`.

### Required Server-Side Capability & API Contract (`BLOCKED` / `OWNER ACTION REQUIRED`)

Implement and deploy a trusted HTTPS backend (e.g., Firebase Cloud Functions / Cloud Run service with Firebase Admin SDK) exposing:

#### 1. `POST /api/v1/firebase/reader/activate`
- **Auth:** Reader Key proof + device binding (never client-supplied UID or project owner flag).
- **Request JSON:**
  ```json
  {
    "reader_key": "<REDACTED_READER_KEY>",
    "device_id": "<stable-app-installation-uuid>",
    "project_name": "<optional-expected-project-name>",
    "idempotency_nonce": "<uuid-v4>"
  }
  ```
- **Server-Side Mandatory Checks (Atomic Transaction):**
  1. Rate-limit by IP, device ID, and key fingerprint (return `429` + `Retry-After`).
  2. Validate `reader_key` format, lookup hash (do not store raw key in logs), verify `status == "UNUSED"` / `active == true`, not revoked, and not expired.
  3. Verify owning `project_id` exists, is active/unarchived/unexpired, and matches `project_name` when supplied (`PROJECT_NAME_MISMATCH` otherwise).
  4. Enforce single-use/device binding and replay protection using `idempotency_nonce` (same key + same nonce + same `device_id` returns idempotent recovery; different `device_id` returns `409 ACTIVE_INSTALLATION_EXISTS` or `READER_KEY_ALREADY_USED`).
  5. Provision/reuse a dedicated Firebase Auth UID strictly scoped to this `(project_id, device_id)` binding, write `/projects/{project_id}/members/{uid} = "reader"`, and ensure `/projects/{project_id}/readers/{reader_id}/active = true` (server-only write).
  6. Issue a short-lived **Firebase Custom Token** (or exchanged **ID Token** + **Refresh Token** with TTL `<= 3600s` for ID token).
- **Success Response (`200 OK`):**
  ```json
  {
    "status": "activated",
    "project_id": "proj_example_001",
    "project_name": "Example Shop",
    "reader_id": "rdr_example_001",
    "reader_name": "Counter Phone",
    "uid": "<firebase-reader-uid>",
    "custom_token": "<short-lived-custom-token>",
    "id_token": "<optional-short-lived-id-token>",
    "expires_at": "2026-12-20T08:00:00Z",
    "key_status": "USED",
    "activation_status": "ACTIVE"
  }
  ```
  *Note: If the Android client exchanges `custom_token` via Firebase Auth `signInWithCustomToken`, it keeps tokens fresh without ever storing Admin credentials.*
- **Error Responses (Redacted — never echo raw keys, tokens, or stack traces):**
  - `400`: `INVALID_READER_KEY_FORMAT`, `DEVICE_ID_REQUIRED`
  - `401`: `INVALID_KEY`, `KEY_EXPIRED`, `KEY_REVOKED`, `UNAUTHORIZED`
  - `403`: `PERMISSION_DENIED`, `PROJECT_NAME_MISMATCH`, `PROJECT_INACTIVE`, `PROJECT_ARCHIVED`, `PROJECT_EXPIRED`
  - `404`: `KEY_NOT_FOUND`
  - `409`: `READER_KEY_ALREADY_USED`, `ACTIVE_INSTALLATION_EXISTS`
  - `429`: `RATE_LIMITED` (with `Retry-After` header)

#### 2. `POST /api/v1/firebase/reader/refresh` & `POST /api/v1/firebase/reader/revoke`
- **Refresh:** Verifies current device binding + `readers/{reader_id}/active === true` + key not revoked/expired + `members/{uid} === "reader"`, then issues a fresh short-lived ID/custom token.
- **Revoke (Owner/Admin or Device Unlink):** Atomically sets `readers/{reader_id}/active = false`, deletes `members/{uid}`, calls `admin.auth().revokeRefreshTokens(uid)`, and records an audit event without SMS contents.

#### 3. Required Backend Acceptance Tests (Before Production Enablement)
1. Valid unused key activates exactly once, writes `members/{uid} = "reader"`, and enables RTDB write solely under `/projects/{project_id}/payments/`.
2. Replaying the same key with a different `device_id` fails closed (`409`).
3. Replaying the same key with matching `idempotency_nonce` and `device_id` recovers idempotently without granting access to another project.
4. Expired, revoked, or archived-project keys fail closed (`401`/`403`) and cannot mint tokens.
5. Token minted for Project A receives `401`/`403` when reading/writing Project B.
6. After server-side revocation (`active = false`, `members/{uid}` removed, refresh tokens revoked), subsequent writes and heartbeats fail closed.
7. Rate limiting returns `429` with `Retry-After` and zero token issuance.

---

## 4. Firebase RTDB Security Rules Review

**File Reviewed:** `firebase/database.rules.json` (79 lines)  
**Config File:** `firebase/firebase.json` (`database.rules = "database.rules.json"`)  
**Status:** Static policy validator `PASS`; Live Firebase RTDB Emulator (`firebase-database-emulator-v4.11.2.jar`, CLI `15.38.1`, project `demo-nexora`) **`42/42 ASSERTIONS PASSED`**; Production deployment **`BLOCKED` / `OWNER ACTION REQUIRED`**.

### Rule-by-Rule Assessment
| Control | Result | Evidence / Notes |
|---|---|---|
| Default deny root (`/.read`, `/.write`) | PASS | Both explicitly `false`. |
| Legacy `/sms_inbox` and `/readers` disabled | PASS | Both explicitly `".read": false, ".write": false`. |
| `ownerUid` immutable from clients | PASS | `".write": false`. |
| Owner bootstrap protection | PASS | Clients cannot self-assign `owner` on unprovisioned projects; readers cannot self-promote; owners cannot delete self. |
| Role-based project isolation (`members/{uid}`) | PASS | Reads require membership (`owner`/`reader`/`viewer`); payment writes and heartbeats require `owner` or `reader`. |
| Single-project binding (`newData.projectId === $projectId`) | PASS | Enforced on create and monotonic `used` update. |
| Payment schema & allowlist (`$other: false`) | PASS | All 19 keys emitted by `PaymentPayload.buildProjectScoped()` match allowlisted keys (`trx`, `method`, `amount`, `currency`, `receivedAt`, `used`, `projectId`, `integritySeal`, `direction`, `transactionType`, `sourceType`, `timeDisplay`, `simSlot`, `sender`, `receiverNumber`, `accountNumber`, `balance`, `transactionAt`, `originalTimezone`). |
| Sensitive field blocking | PASS | Explicit `!newData.hasChild(...)` blocks for `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`; unlisted keys rejected via `$other: false`. |
| Amount & state monotonicity | PASS | Requires `amount > 0 && amount <= 100000000`, initial `used === false`, updates only allow `used: false -> true` with immutable core fields. |
| Reader `active` flag server-only | PASS | `readers/$readerKey/active` has `".write": false`; `lastSeen` write requires `active === true` and number or string `<= 32` chars (`Sync.fmt()` produces 19-char string). |
| **Observation 1 — Reader Expiry Enforcement** | NOTE | Rules check `readers/$readerKey/active === true`, not an `expiresAt` timestamp. Backend must immediately flip `active = false` and remove `members/{uid}` on key expiry/revocation. |
| **Observation 2 — Heartbeat Path Hygiene** | NOTE | `Sync.java` currently sends `PUT /projects/{backendProjectId}/readers/{p.key}/lastSeen.json` using the raw `p.key` as the `$readerKey` path segment. Consider migrating the RTDB node key to opaque `readerId` or SHA-256 `keyFingerprint` in a future schema revision so keys never appear in HTTP request paths/access logs. |
| **Observation 3 — `currency` Length Bound** | NOTE | Rules validate `currency` length `3..8`; `PaymentPayload` checks `>= 3` (defaults `"BDT"`). Hardening upper bound check in `PaymentPayload` is optional low-risk hygiene. |

---

## 5. Android Emulator Test Evidence

### Host Environment Check
- `ANDROID_SDK_ROOT=/opt/android/sdk` (`platform-tools/adb` present; `cmdline-tools` present).
- `emulator` binary: **`MISSING`**
- `/dev/kvm`: **`No such file or directory`** (no hardware virtualization in container).
- `adb devices`: **Empty** (`List of devices attached` — no virtual or physical devices connected).
- Existing instrumentation sources compiled cleanly into `app-debug-androidTest.apk`:
  - `app/src/androidTest/java/com/omega/nexora/MainActivityInstrumentationTest.java`
  - `app/src/androidTest/java/com/omega/nexora/SmsReceiverInstrumentationTest.java`
  - `app/src/androidTest/java/com/omega/nexora/EmulatorSmsPipelineSeedTest.java`

### 16-Scenario Android Emulator Matrix
| # | Scenario | Status | Notes / Reproducible Command |
|---|---|---|---|
| 1 | Cold install & launch (`com.omega.nexora`) | `NOT RUN` | No AVD/KVM. Covered by `.github/workflows/android-emulator-e2e.yml`. |
| 2 | Crash-free startup & Add Project trigger | `NOT RUN` | `MainActivityInstrumentationTest#mainActivity_launchesCleanlyAndExposesAddProjectTrigger` |
| 3 | Sign-In UI absent across login & settings | `NOT RUN` | `UNIT-TESTED` via Robolectric; needs visual AVD confirmation. |
| 4 | Runtime `RECEIVE_SMS` / `READ_SMS` grant & denial handling | `NOT RUN` | Workflow grants via `adb shell pm grant`; denial flow requires interactive AVD/device check. |
| 5 | Synthetic bKash credit SMS broadcast via `adb emu sms send` | `NOT RUN` | Workflow step 6. |
| 6 | Synthetic Nagad credit SMS broadcast | `NOT RUN` | Workflow step 6. |
| 7 | Synthetic Rocket (`16216`) credit SMS broadcast | `NOT RUN` | Workflow step 6. |
| 8 | Personal SMS rejected before storage/sync | `NOT RUN` | Workflow step 6 & `EmulatorSmsPipelineSeedTest`. |
| 9 | OTP SMS rejected before storage/sync | `NOT RUN` | Workflow step 6 & `EmulatorSmsPipelineSeedTest`. |
| 10 | PIN/password reset SMS rejected before storage/sync | `NOT RUN` | Workflow step 6 & `EmulatorSmsPipelineSeedTest`. |
| 11 | Duplicate `TrxID` idempotency | `NOT RUN` | Workflow step 6 & `SmsReceiverInstrumentationTest`. |
| 12 | Conflicting/ambiguous direction rejected | `NOT RUN` | Workflow step 6. |
| 13 | Unknown SIM attribution stored `UNASSIGNED` (never guessed) | `NOT RUN` | `EmulatorSmsPipelineSeedTest#verifyUnknownSimAndAmbiguousSmsRouting`. |
| 14 | Ambiguous multi-project routing marked `AMBIGUOUS` (blocked) | `NOT RUN` | `EmulatorSmsPipelineSeedTest#verifyUnknownSimAndAmbiguousSmsRouting`. |
| 15 | Visible Project Delete button & post-delete quarantine | `NOT RUN` | `UNIT-TESTED` via Robolectric; needs AVD visual/tap run. |
| 16 | Transactions typography & RTL/locale switch on device | `NOT RUN` | `UNIT-TESTED` via Robolectric; needs AVD screenshot verification. |

### Reproducible Commands (Run on KVM-Capable Linux Host or GitHub Actions)
```bash
# Option A: Trigger existing GitHub Actions workflow (api_level: 34 or 36)
gh workflow run android-emulator-e2e.yml -f api_level=34

# Option B: Local KVM-enabled emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.notClass=com.omega.nexora.EmulatorSmsPipelineSeedTest
adb shell pm grant com.omega.nexora android.permission.RECEIVE_SMS
adb shell pm grant com.omega.nexora android.permission.READ_SMS
adb shell am instrument -w -e class com.omega.nexora.EmulatorSmsPipelineSeedTest#seedIsolatedTestProject \
  com.omega.nexora.test/androidx.test.runner.AndroidJUnitRunner
adb emu sms send bKash "You have received Tk 150.00 from 01700000001. TrxID BK9AVD0001 at 19/12/2026 10:00"
adb shell am instrument -w -e class com.omega.nexora.EmulatorSmsPipelineSeedTest#verifyReceivedSmsPersistenceAndRedaction \
  com.omega.nexora.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.omega.nexora.EmulatorSmsPipelineSeedTest#cleanupIsolatedTestProject \
  com.omega.nexora.test/androidx.test.runner.AndroidJUnitRunner
```

---

## 6. Physical & Dual-SIM Device Test Matrix (`OWNER DEVICE TEST REQUIRED`)

No physical handset is connected in this container. All rows below require real device QA before production sign-off using **synthetic/test** SMS messages and a **staging** Firebase project (never live personal SMS, OTP, PIN, or production credentials in logs/screenshots).

| Test Area | Required Coverage | Status |
|---|---|---|
| Android OS Compatibility | Android 12 (API 31), 13 (API 33), 14 (API 34), 15/16 (API 35/36) | `OWNER ACTION REQUIRED` |
| SMS Permissions & Disclosure | Prominent disclosure dialog -> deny -> graceful degraded state -> grant -> resume | `OWNER ACTION REQUIRED` |
| Dual-SIM Attribution | Real carrier SMS on SIM 1 (`slot=1`), SIM 2 (`slot=2`), and missing `sub_id` fallback (`UNASSIGNED`) | `OWNER ACTION REQUIRED` |
| Offline-to-Online Recovery | Airplane mode during payment SMS -> reconnect -> WorkManager `SyncWorker` flushes idempotently | `OWNER ACTION REQUIRED` |
| Force-Stop & Cold Restart | Force-stop app -> relaunch -> encrypted `project_creds.enc` & Room rows remain intact | `OWNER ACTION REQUIRED` |
| OEM Battery Optimization | Samsung / Xiaomi / Infinix / Tecno aggressive background kill + `KeepAliveService` notification + `SmsInbox.scan()` catch-up | `OWNER ACTION REQUIRED` |
| Deletion During Pending Sync | Delete Project A while offline queue has pending items -> reconnect -> zero uploads for A, Project B unaffected | `OWNER ACTION REQUIRED` |
| Reboot Recovery | Reboot handset with active project -> `BootReceiver` reschedules `SyncScheduler` periodic/immediate work | `OWNER ACTION REQUIRED` |
| Typography, Light/Dark & RTL | English, Bangla, Arabic (`ar`) RTL, font scale 1.3x, recycled list scroll on Transactions screen | `OWNER ACTION REQUIRED` |

---

## 7. Production Firebase Sync Readiness Pipeline

| Stage | Component | Status | Evidence / Blocker |
|---|---|---|---|
| 1. Payment SMS Ingestion | `SmsReceiver` + `SmsInbox` | `IMPLEMENTED` / `UNIT-TESTED` | PDU decoding & guard tests pass; live OS broadcast pending AVD/device run. |
| 2. Classification (`PAYMENT_ONLY`) | `SmsParser` + `SmsRedactor` | `UNIT-TESTED` | Rejects OTP, PIN, auth codes, personal chat, failed/reversed, promo, and ambiguous direction. |
| 3. Local Encrypted Database | `Store` + `NexoraDatabase` (Room) + `Projects` (AES-256-GCM) | `UNIT-TESTED` | Encrypted at rest; metadata SharedPreferences contains zero keys/URLs/tokens. |
| 4. Single-Owner Project Assignment | `ProjectRouter` | `UNIT-TESTED` | `ASSIGNED` / `UNASSIGNED` / `AMBIGUOUS` routing verified; zero cross-project bleed. |
| 5. Backend Authorization Gate | `BackendAuthorization` | `UNIT-TESTED` | Strictly fail-closed (`SYNC_AUTHORIZATION_BLOCKED` when `backendProjectId` or scoped auth is absent). |
| 6. Firebase Authentication | **Missing Token-Exchange Endpoint** | **`BLOCKED`** | No server-side Reader Key -> Firebase Auth custom/ID token endpoint exists in repo. |
| 7. Firebase RTDB Write & Rules | `Api.putProjectScopedPayment` + `firebase/database.rules.json` | `EMULATOR-VERIFIED` (Rules) / **`BLOCKED`** (Prod) | 42/42 assertions pass on local Firebase Emulator (`demo-nexora`); production RTDB rules not deployed without explicit owner approval. |
| 8. Sync Confirmation & Cleanup | `Sync` + `LocalCleanupManager` | `UNIT-TESTED` | Verified against mock RTDB server (`SYNC_UPLOADED` -> `GET used` -> `SYNC_USED` + `lastSeen` heartbeat + 8-point raw body cleanup). |

---

## 8. Security, Privacy & Localization Results

| Check | Result | Details |
|---|---|---|
| Static Security Gate (`scripts/security-gate.sh --skip-git`) | **PASS** | `--skip-git` used because `.git` is absent. Manifest permission allowlist, `allowBackup="false"`, `usesCleartextTraffic="false"`, no raw SMS body refs in network/payload classes, no `Log.*`, encryption & isolation checks all clean. |
| Security Gate Self-Tests (`scripts/test-security-gate.mjs`) | **PASS (19/19)** | All 19 positive/negative tests pass (including `--require-git` tests on synthetic fixtures). |
| Debug APK Signing (`scripts/verify-release-signing.sh --allow-debug`) | **PASS** | `SIGNING_STATUS=DEBUG_SIGNING_VERIFIED` (APK Signature Scheme v2, `CN=Android Debug`, cert SHA-256 matches `debug.keystore`). |
| Release Signing Script Tests (`scripts/test-verify-release-signing.mjs`) | **PASS (17/17)** | Verifies rejection of unsigned/debuggable/mismatched/secret-containing release archives. |
| Localization Validation (`scripts/validate-localization.mjs`) | **PASS** | 338 canonical keys, 4 plurals blocks, 30 target locales, 180 allowlisted loanword notices, 0 errors. |
| Secret Scanning (`app/`, `firebase/`, `docs/`) | **PASS** | **0** matches for Google API keys (`AIza...`), PEM private keys, `firebase-adminsdk-*@` emails, or JWTs (`eyJ...`). **0** `service_role` occurrences in `app/` or `firebase/` (prose-only references in `docs/`). **0** Reader Key pattern matches in `app/src/main/` or `firebase/`. |

---

## 9. Build Artifacts & SHA-256 Hashes

| Artifact | Size | SHA-256 | Signer Cert SHA-256 |
|---|---|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `8.9M` | `a184f2696bc0d55ad03af9f2aa0b420f7e36de25855ff522bc3e48b2db6210d6` | `5e5f3816343a462ce572fad10c2c1dc7822c5e841c5b10698e0c2a2066b1d7c0` (`CN=Android Debug`, v2 verified) |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `390K` | `4ef2eda2c4cd975184823cc90fca546f7b4324c54c5ca7494fe6a96a70afd146` | Debug instrumentation test APK |

---

## 10. Commands Executed

| Command | Exit Code | Outcome |
|---|---|---|
| `node scripts/validate-firebase-rules.mjs` | `0` | `ALL 18+ FIREBASE RTDB RULE & SERVER-SIDE OWNER BOOTSTRAP POLICY CHECKS PASSED` |
| `node scripts/validate-localization.mjs` | `0` | `PASS: All 30 language packs, plurals, placeholders, RTL tags, and UI layouts validated with 0 errors.` |
| `bash scripts/security-gate.sh --skip-git` | `0` | `SECURITY GATE PASSED` |
| `node --test scripts/test-security-gate.mjs` | `0` | `19/19 pass` |
| `node --test scripts/test-verify-release-signing.mjs` | `0` | `17/17 pass` |
| `bash scripts/run-firebase-emulator-ci.sh` | `0` | `ALL LIVE FIREBASE RTDB EMULATOR RULES TESTS PASSED (42 ASSERTIONS)` (`firebase-database-emulator-v4.11.2.jar`, CLI `15.38.1`) |
| `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --console=plain` (initial) | `1` | Failed in Robolectric `LocalDependencyResolver.java:50` — cached jar `16-robolectric-13921718-i7.jar` vs requested `16-robolectric-13921718-2-i7.jar`. |
| Same Gradle command with temp symlink dir via `JAVA_TOOL_OPTIONS="-Drobolectric.offline=true -Drobolectric.dependency.dir=$TMP_ROBO"` and `-Drobolectric.dependency.dir="$TMP_ROBO"` (cleaned up afterward) | `0` | **`BUILD SUCCESSFUL`** — 22/22 suites, 145/145 tests PASS, lintDebug 0 errors / 145 warnings, both debug APKs built. |
| `STORE_PASS=android bash scripts/verify-release-signing.sh --apk app/build/outputs/apk/debug/app-debug.apk --keystore debug.keystore --alias androiddebugkey --allow-debug` | `0` | `SIGNING_STATUS=DEBUG_SIGNING_VERIFIED` |
| `adb devices` | `0` | Empty list (no emulator/device attached). |
| Secret scan (`grep` across `app/`, `firebase/`, `docs/`) | `0` | 0 API keys, PEM keys, JWTs, service-account emails, or `service_role` in `app/`/`firebase/`. |

---

## 11. Failures, Discrepancies & Unresolved Blockers

1. **Missing Firebase Reader Token-Exchange Backend (`BLOCKED`):** No deployed server-side endpoint issues project-scoped `backendProjectId` + Firebase Auth `custom_token`/`id_token` bound to `members/{uid} = "reader"`. Live Firebase sync remains fail-closed (`AUTH_BLOCKED`).
2. **Production RTDB Rules Not Deployed (`BLOCKED` / Approval Required):** Hardened `firebase/database.rules.json` passed 42/42 live emulator checks, but deployment to production requires explicit owner approval.
3. **No Android Emulator / KVM in Container (`NOT RUN`):** `emulator` binary and `/dev/kvm` are missing; `adb devices` is empty. All 16 live AVD scenarios require a KVM host or GitHub Actions (`android-emulator-e2e.yml`).
4. **No Physical / Dual-SIM Device (`OWNER ACTION REQUIRED`):** Real carrier SMS, OEM background kill behavior, battery optimization, and Dual-SIM routing require physical handset QA.
5. **Local `.git` Directory Absent:** Exact working-tree HEAD commit hash and tracked-file git audit (`--require-git`) could not be run locally.
6. **Release Signing Not Configured:** `Brand.CERT` is empty and production upload keystore env vars (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) are absent (expected in non-release container).
7. **Lint Warnings Correction (145 warnings, 0 errors):** Full breakdown from `app/build/reports/lint-results-debug.sarif`:
   - `TypographyEllipsis`: 62, `UnusedResources`: 43, `ApplySharedPref`: 15, `NotifyDataSetChanged`: 4, `Autofill`: 4, `SetTextI18n`: 3, `PluralsCandidate`: 2, `Overdraw`: 2, `MonochromeLauncherIcon`: 2, `AppBundleLocaleChanges`: 1, `BatteryLife`: 1, `ObsoleteSdkInt`: 1, `UseCompoundDrawables`: 1, `NestedWeights`: 1, `UselessParent`: 1, `TooManyViews`: 1, `RtlSymmetry`: 1.
8. **Robolectric Offline Jar Filename Mismatch:** Pre-cached jar is `android-all-instrumented-16-robolectric-13921718-i7.jar`, while Robolectric `4.18.1` expects `...-13921718-2-i7.jar` (worked around cleanly via temporary symlink directory without modifying `app/build.gradle`).
9. **Heartbeat Path Hygiene Note:** Raw `p.key` is currently used as the `$readerKey` path segment on Firebase RTDB `lastSeen` heartbeats; recommend migrating to opaque `readerId` or SHA-256 `keyFingerprint` in a future schema revision.

---

## 12. Exact Owner Actions Required

1. **Deploy the Firebase Token-Exchange Backend:** Implement and deploy `POST /api/v1/firebase/reader/activate`, `/refresh`, and `/revoke` per Section 3 using Firebase Admin SDK strictly server-side; pass all 7 acceptance tests against a staging Firebase project.
2. **Approve & Deploy Hardened RTDB Rules:** After explicit review and backup, deploy `firebase/database.rules.json` to staging first, then production (`firebase deploy --only database --config firebase/firebase.json`), confirming legacy `/readers` and `/sms_inbox` are denied.
3. **Run Android Emulator E2E Workflow:** Execute `.github/workflows/android-emulator-e2e.yml` on GitHub Actions (API 34 and API 36) and attach artifacts (`avd-evidence/` screenshots, logcat, instrumentation XML) for live emulator sign-off.
4. **Execute Physical & Dual-SIM QA Matrix:** Complete all 9 checks in Section 6 on physical devices with synthetic test SMS messages and a staging Firebase project.
5. **Configure Production Release Signing (Before Play/Release Build):** Set release keystore secrets in CI, pin the release certificate SHA-256 in `Brand.CERT`, build `assembleRelease`/`bundleRelease`, and verify with `scripts/verify-release-signing.sh` (without `--allow-debug`).
6. **Optional Hygiene Follow-Up:** Schedule cleanup of the 145 non-fatal lint warnings and migrate the RTDB heartbeat path segment from raw `readerKey` to opaque `readerId` or `keyFingerprint`.

---

## 13. Final Certification Decision

**Decision:** **`PARTIALLY COMPLETE — BLOCKED FOR PRODUCTION SYNC & LIVE DEVICE CERTIFICATION`**

| Dimension | Certification Status |
|---|---|
| Source Implementation (Firebase fail-closed, delete, typography, no Sign-In) | `IMPLEMENTED` |
| JVM & Robolectric Regression Suite (22 suites, 145 tests) | `UNIT-TESTED` (`PASS`) |
| Static Security, Secret Scan, Signing Script & 30-Locale Checks | `UNIT-TESTED` (`PASS`) |
| Android Lint (`:app:lintDebug`) | `IMPLEMENTED` (`0 errors, 145 warnings`) |
| Debug APK & AndroidTest APK Builds | `IMPLEMENTED` (`PASS`, v2 debug signed) |
| Firebase RTDB Security Rules (Local Emulator, 42/42 assertions) | `EMULATOR-VERIFIED` (`PASS`) |
| Android Emulator Runtime (16 live AVD scenarios) | `NOT RUN` (no AVD/`/dev/kvm`/`emulator`) |
| Physical & Dual-SIM Handset Matrix | `OWNER ACTION REQUIRED` |
| Production Firebase Token-Exchange & Live Cloud Sync | `BLOCKED` / `OWNER ACTION REQUIRED` |

**Overall verdict:** The Android codebase is hardened, fail-closed, unit-tested, and passes live Firebase RTDB Emulator rules enforcement (`42/42`). **100% production certification cannot be granted** until the owner deploys the Firebase reader token-exchange backend, approves/deploys hardened production RTDB rules, runs the live Android Emulator E2E workflow, and completes physical/Dual-SIM device QA.
