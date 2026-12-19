# NexOra-SMS-Reader — Phase 10: Android Emulator Workflow, Instrumentation Suite & Runtime Certification

**Date:** 2026-12-19  
**Application:** `NexOra-SMS-Reader` (`com.omega.nexora`, `versionCode = 3`, `versionName = "1.2"`, `minSdk = 24`, `targetSdk = 36`)  
**Continues from:** `docs/final/PHASE-9-REMOTE-ANDROID-RUNTIME-VERIFICATION.md`

**Strict Rules Compliance:**
- Zero production Firebase writes or security-rule deployments.
- Zero credentials exposed (`[REDACTED_READER_KEY]` strictly redacted; zero secrets in workflow files).
- Zero fabricated workflow runs, zero fabricated screenshots, zero fake `SmsReceiver.onReceive()` execution claims.
- Zero changes to production app behavior (`app/src/main/**` untouched).
- Zero automatic git commits or pushes.

---

## Executive Summary — Honest Separate Completion Scores

| Track | Completion | Status | Summary |
| --- | ---: | --- | --- |
| **1. Repository Verification** | **98%** | **READY (PRE-CI)** | Added `app/src/androidTest/` instrumentation suite (`app-debug-androidTest.apk` built cleanly), added manual SHA-pinned workflow `.github/workflows/android-emulator-e2e.yml` (all 8 actions pinned to 40-char SHAs, policy checks PASS), `security-gate.sh` PASS, Robolectric 20/20 suites (123/123 tests) PASS (Phase 9), Firebase Emulator 42/42 assertions PASS (Phase 9), GitHub CI Run `#51` (`546ade1`) 4/4 jobs PASS. Remaining ~2%: Ruby YAML lint unavailable in this container (manual/GitHub parse pending) and live `connectedDebugAndroidTest` execution pending. |
| **2. Android Runtime** | **20%** | **BLOCKED (PENDING RUN)** | Both APKs compile and checksums are verified, **but the GitHub-hosted Android Emulator workflow has NOT executed yet** because this container has no `.git`, no `gh` CLI, and commits/pushes are prohibited. **No APK install, launch, UI capture, `adb emu sms send`, or live `SmsReceiver.onReceive()` execution occurred.** |
| **3. Production Security** | **35%** | **OPEN / NOT CERTIFIED** | Production Firebase RTDB exposure (21/21 unauthenticated paths from Phase 7 read-only audit), production rules deployment, manual revocation of `[REDACTED_READER_KEY]`, missing `ANDROID_UPLOAD_*` secrets, authenticated activation path decision, and `Brand.CERT` release pinning remain unresolved. **Production certification is NOT awarded.** |

---

## 1. Workflow Implementation

- **File created:** `.github/workflows/android-emulator-e2e.yml`
- **Workflow name:** `Android Virtual Device E2E`
- **Trigger:** Manual `workflow_dispatch` only (does not duplicate or alter `android-ci.yml`, `android-release.yml`, or `codeql.yml`).
- **Inputs:** `api_level` (`"34"` default or `"36"`, `x86_64`, `google_apis`).
- **Runner:** `ubuntu-24.04` (free on public GitHub repositories, KVM enabled and verified fail-fast before emulator boot).
- **Permissions:** Least-privilege top-level `permissions: contents: read`; zero release or production secrets referenced.
- **Pinned Actions (all 8 verified full 40-char commit SHAs):**
  - `actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1` (`v7.0.1`)
  - `actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880` (`v6.3.0`)
  - `actions/setup-node@8fccf151e3ba8038c300f83b40c8fd1e94f9c5ce` (`v7.2.0`)
  - `android-actions/setup-android@be39fa834029ff78f1a44aa3bb0819b8fc2bd8fd` (`v4.0.4`)
  - `gradle/actions/wrapper-validation@e8fca55a592a1b6a1217db26eec54c8faaf5aceb` (`v6.5.0`)
  - `gradle/actions/setup-gradle@e8fca55a592a1b6a1217db26eec54c8faaf5aceb` (`v6.5.0`)
  - `reactivecircus/android-emulator-runner@a421e43855164a8197daf9d8d40fe71c6996bb0d` (`v2.38.0`, verified via GitHub API)
  - `actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9` (`v7.0.2`)
- **Policy validation:** Python stdlib replica of `.github/scripts/validate_github_config.rb` rules passed across all 4 workflows (`ALL_WORKFLOW_POLICY_CHECKS_PASSED=true`; Ruby and PyYAML are not installed locally, so native Ruby YAML parse runs in GitHub Actions `static-gate`).

---

## 2. Actual Workflow Execution Status

- **Status:** **BLOCKED — NOT EXECUTED**
- **Reason:** This container has no `.git` repository, no `gh` CLI, and no GitHub write token; automatic commits and pushes are also prohibited.
- **Workflow Run URL:** _Pending owner trigger_
- **Run ID:** _Pending owner trigger_
- **Commit SHA:** _Pending owner commit containing Phase 10 files_

### Exact Manual Owner Instructions
1. Review and commit/push these Phase 10 files to `main` (or a feature branch if dispatching manually):
   - `.github/workflows/android-emulator-e2e.yml`
   - `app/build.gradle`
   - `app/src/androidTest/java/com/omega/nexora/SmsReceiverInstrumentationTest.java`
   - `app/src/androidTest/java/com/omega/nexora/MainActivityInstrumentationTest.java`
   - `docs/final/PHASE-10-ANDROID-RUNTIME-CERTIFICATION.md`
2. Open **GitHub → Actions → Android Virtual Device E2E → Run workflow**.
3. Keep `api_level` at `34` (or choose `36`) and click **Run workflow**.
4. After completion, download artifact **`nexora-avd-e2e-evidence`**, containing:
   - `avd-evidence/app-debug.apk.sha256`
   - `avd-evidence/android-release.txt`, `android-sdk.txt`, `package-info.txt`, `launch.txt`, `sms-permissions.txt`, `crash-check.txt`
   - `avd-evidence/01-launch.png`, `01-launch-ui.xml`, `02-after-sms.png`
   - `avd-evidence/logcat-redacted.txt`
   - `app/build/reports/androidTests/`, `app/build/outputs/androidTest-results/`, `app/build/reports/firebase/`

---

## 3. APK Build & Checksum Evidence (Verified Locally)

- **Command:** `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon --max-workers=1 --console=plain`
- **Result:** `BUILD SUCCESSFUL in 34s` (`GRADLE_EXIT=0`, 64 actionable tasks: 29 executed, 35 up-to-date)

| Artifact | Size | SHA-256 |
| --- | ---: | --- |
| `app/build/outputs/apk/debug/app-debug.apk` | `12M` | `74193e1994cbd4f4ebb178a47b1d075ec15389fd0a55b6d016e7230ed36b379f` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `386K` | `9c8fd5c02b56000fd12a8682c242118ca8d341cc79ce834c72dcd88a78e6c372` |

- `app/build.gradle` changes (strictly minimal): added `testInstrumentationRunner "androidx.test.runner.AndroidJUnitRunner"` and `androidTestImplementation` for `androidx.test:core:1.6.1`, `androidx.test:runner:1.6.2`, `androidx.test.ext:junit:1.2.1`. Existing SDK versions, signing configs, and offline Robolectric rules are untouched.

---

## 4. Android Emulator Configuration (Configured in Workflow, Not Yet Run)

- Action: `reactivecircus/android-emulator-runner@a421e43855164a8197daf9d8d40fe71c6996bb0d` (`v2.38.0`)
- API levels: `34` (default) or `36`
- Target / ABI / Profile: `google_apis` / `x86_64` / `pixel_6`
- Flags: `-no-snapshot-save -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim`, `disable-animations: true`

---

## 5. Installation, Launch & UI Evidence

| Check | Status | Notes |
| --- | --- | --- |
| Package installation (`adb install -r`) | **PENDING CI RUN** | Automated in `android-emulator-e2e.yml` |
| Package/version (`dumpsys package`) | **PENDING CI RUN** | Automated in `android-emulator-e2e.yml` |
| Launch (`am start -W`) | **PENDING CI RUN** | Automated in `android-emulator-e2e.yml` |
| UI screenshots (`01-launch.png`, `02-after-sms.png`) | **NONE YET** | Zero fabricated screenshots |
| Crash check (`logcat`) | **PENDING CI RUN** | Fails workflow on `FATAL EXCEPTION` or `AndroidRuntime` crash in `com.omega.nexora` |

---

## 6. Instrumentation Suite (`app/src/androidTest/`) — Compiled, Pending Emulator Execution

Two test classes created under `app/src/androidTest/java/com/omega/nexora/`:

1. **`SmsReceiverInstrumentationTest.java`** (6 tests):
   - `manifest_smsReceiverRequiresBroadcastSmsPermissionAndIsExported`: verifies exported `SmsReceiver`, `android.permission.BROADCAST_SMS`, and `SMS_RECEIVED` resolution via `PackageManager`.
   - `onReceive_guardPathsRejectNullWrongActionEmptyPdusAndNoProjects`: invokes `SmsReceiver.onReceive()` directly for null context, null intent, wrong action, empty PDUs, and missing projects (all safely exit before `goAsync()`).
   - `real3gppPduDecodingAndSixSyntheticScenarios_persistStrictlyPaymentsOnly`: builds real GSM 03.40 3GPP SMS-DELIVER PDUs, decodes via Android's `Telephony.Sms.Intents.getMessagesFromIntent()`, runs `Sync.ingest()`, forces genuine disk/Keystore reload (`Store.resetCacheForTesting()`), and asserts only `BK9TEST001` (150.00), `NG9TEST002` (250.00), and `RK9TEST003` (350.00) persist as `ASSIGNED` while personal, OTP, and PIN/password messages are excluded.
   - `duplicatePaymentEvent_isStoredExactlyOnce`: asserts duplicate TrxID rejection.
   - `multipleMatchingProjects_markAmbiguousAndFailClosed`: asserts 2 matching projects route to `AMBIGUOUS` with empty `ownerProjectId` and `canEnterUploadQueue() == false`.
   - `inboxScan_withoutCrashingUnderAnyPermissionState`: verifies graceful behavior when SMS permissions are absent or present.
2. **`MainActivityInstrumentationTest.java`** (2 tests):
   - `appIdentity_andDebugBrandValidity`: verifies `com.omega.nexora` package name and `Brand.valid(ctx)` on debug build.
   - `mainActivity_launchesCleanlyAndExposesAddProjectTrigger`: launches real `MainActivity` via `ActivityScenario`, verifies root/login/main containers exist, and clicks the visible Add Project button (`btnAddFirst` or `btnAddProject`).

> **Important Technical Audit Note (`SmsReceiver.java:26-39`):** Android prohibits non-system callers from broadcasting `android.provider.Telephony.SMS_RECEIVED` (requires `BROADCAST_SMS`), and `BroadcastReceiver.PendingResult` is package-private. Calling `new SmsReceiver().onReceive()` directly for a *valid* intent when a project exists causes `goAsync()` to return `null`, which would throw a `NullPointerException` on `pending.finish()` in the worker thread's `finally` block. Production code was **not** modified here per strict Phase 10 rules; therefore, **true OS-dispatched `SmsReceiver.onReceive()` execution with a non-null `PendingResult` is tested exclusively via `adb emu sms send` inside the GitHub Actions emulator workflow.**

---

## 7. Synthetic SMS Injection & Classification Matrix

| Case | Sender | Synthetic Message Type | Unit / Robolectric (Phase 9) | `androidTest` APK (Built, Pending Run) | `adb emu sms send` (Workflow Ready, Pending Run) |
| --- | --- | --- | --- | --- | --- |
| 1 | `bKash` | Payment (`BK9TEST001`, Tk 150.00) | PASS | PENDING CI RUN | PENDING CI RUN |
| 2 | `Nagad` | Payment (`NG9TEST002`, Tk 250.00) | PASS | PENDING CI RUN | PENDING CI RUN |
| 3 | `16216` | Payment (`RK9TEST003`, Tk 350.00) | PASS | PENDING CI RUN | PENDING CI RUN |
| 4 | `Friend` | Ordinary personal SMS | PASS (excluded) | PENDING CI RUN | PENDING CI RUN |
| 5 | `bKash` | OTP (`[REDACTED_OTP]` in logs) | PASS (excluded) | PENDING CI RUN | PENDING CI RUN |
| 6 | `bKash` | PIN / password (`[REDACTED_PIN]` in logs) | PASS (excluded) | PENDING CI RUN | PENDING CI RUN |

---

## 8. Project Add, Persistence & Isolated Firebase Synchronization

- **Isolated Firebase Emulator:** Configured inside `android-emulator-e2e.yml` via `./scripts/run-firebase-emulator-ci.sh` (`demo-nexora`, previously verified **42/42 assertions PASS** in Phase 9). Zero production Firebase URLs or writes.
- **Project activation contract:** Unchanged and strictly fail-closed (`ACTIVATION_CONTRACT_BLOCKED` without authenticated project-scoped activation session; `usesCleartextTraffic="false"` prevents plaintext HTTP bypasses). Authenticated app-to-Firebase-Emulator end-to-end sync remains **BLOCKED** pending an authenticated activation backend contract (Path A: Key-Gen `/api/v1` + Supabase HTTPS, or Path B: Firebase Admin Cloud Function + Firebase Auth client flow).
- **Local persistence verification:** Tested in `SmsReceiverInstrumentationTest` via real Room + Android Keystore AES-256-GCM reload (`Store.resetCacheForTesting()`), pending emulator execution.

---

## 9. Security Regression Results

- `bash scripts/security-gate.sh` → **`SECURITY GATE PASSED`** (Java source, manifest allowlist, secrets, logging, encryption, isolation, and raw SMS privacy checks clean).
- Static workflow policy validation across all 4 `.github/workflows/*.yml` files → **`ALL_WORKFLOW_POLICY_CHECKS_PASSED=true`** (`.github/workflows/android-emulator-e2e.yml`: 8 SHA-pinned actions, 0 errors).
- Prior verified Phase 9 baseline unchanged (`app/src/main/**` untouched): Robolectric 20/20 suites (123/123 tests PASS with `robolectric.offline=true`), Firebase RTDB Emulator 42/42 assertions PASS.

---

## 10. Remaining Production Security & Release Blockers (Unchanged by Emulator Testing)

1. **Firebase Production Rules Exposure (OPEN — CRITICAL):** 21/21 live RTDB paths returned HTTP 200 unauthenticated in Phase 7 read-only audit; hardened `firebase/database.rules.json` is NOT deployed to production. Requires owner backup, IOC review, and explicit deployment approval.
2. **Manual Reader Key Revocation (OPEN):** No automated rotation API exists in this repo; `[REDACTED_READER_KEY]` requires manual backend revocation by owner.
3. **Missing `ANDROID_UPLOAD_*` Secrets (OPEN):** GitHub Actions Release Run `#5` failed solely at `Validate release signing secrets exist`.
4. **Authenticated Activation Path (OPEN):** Client intentionally blocks unauthenticated Reader-Key-only project creation until owner provisions Path A or Path B backend.
5. **`Brand.CERT` Release Pinning (OPEN):** Still unconfigured until the production upload certificate exists.
6. **Code-audit hardening note:** `SmsReceiver.java` assumes non-null `goAsync()` `PendingResult` (always true for OS broadcasts; add a null-guard in a future approved maintenance change if direct test invocation is desired).
