# NexOra-SMS-Reader — Phase 9: Remote Android Emulator & Complete Runtime Verification

**Date:** 2026-12-19  
**Application:** `NexOra-SMS-Reader` (`com.omega.nexora`, `versionCode = 3`, `versionName = "1.2"`, `minSdk = 24`, `targetSdk = 36`)  
**Repository:** `shajeduzzamanenan992008inc/SMS-Reader` (public, default branch `main`)  
**Continues from:**
- `docs/final/PHASE-8-PRODUCTION-SECURITY-CLOSURE.md`
- `docs/final/PHASE-8-VIRTUAL-ANDROID-E2E-TEST-REPORT.md`

**Strict Rules Compliance:**
- Zero production Firebase writes or rule deployments performed.
- Zero credentials exposed (`[REDACTED_READER_KEY]` strictly redacted).
- Zero fabricated screenshots or fabricated Android runtime/emulator results.
- Zero paid cloud services introduced.
- Zero modifications to `app/build.gradle`, offline Robolectric guards, workflows, or app source code.
- Zero git commits or pushes performed (no `.git` directory or `gh` CLI present in this environment).

---

## Executive Summary — Honest Completion Scores

| Track | Completion | Status | Summary |
| --- | ---: | --- | --- |
| **Repository Automated Tests** | **95%** | **MOSTLY PASS** | **All 18 previously blocked Robolectric suites recovered and executed cleanly** with `robolectric.offline=true` enforced: **20/20 suites, 123/123 tests PASS, 0 failed, 0 errors, 0 skipped**. Firebase RTDB Emulator re-verified (**42/42 assertions PASS**). GitHub Actions `Android CI` Run `#51` (`546ade1`) **SUCCESS**. Gap (~5%): no direct `SmsReceiver.onReceive` test and no `app/src/androidTest/` instrumentation suite. |
| **Android Runtime Verification** | **20%** | **BLOCKED (2/10)** | Debug APK verified (`SHA-256` confirmed). No local or reachable remote emulator can be booted/controlled from this container (gVisor, no `/dev/kvm`, no `emulator`/system image, no `.git`/`gh` token to push/dispatch a GitHub Actions emulator workflow). **No APK install, launch, UI navigation, SMS injection, `SmsReceiver` execution, or emulator screenshots occurred.** |
| **Production Security Closure** | **35%** | **OPEN / BLOCKED** | Hardened ruleset and server-side bootstrap verified locally (42/42 assertions) and repo security gate passes. Live production Firebase RTDB exposure (21/21 unauthenticated paths from Phase 7 read-only audit), production rules deployment, `[REDACTED_READER_KEY]` revocation, upload keystore secrets, and `Brand.CERT` release pinning remain open pending owner action. |

---

## Task 1 — Remote Emulator Infrastructure Discovery

### Local Container Probe (Verified Directly)

| Capability | Result | Details |
| --- | --- | --- |
| OS / Kernel | `Linux localhost 4.19.0-gvisor x86_64` | Sandboxed gVisor runtime |
| CPU / RAM / Disk | 4 vCPU, 12 GiB RAM (6.7 GiB available), 251G free | Sufficient for Gradle & Firebase Emulator; **cannot run KVM** |
| `/dev/kvm` / `/dev/vhost-net` | **MISSING** | No hardware virtualization exposed |
| `emulator` binary | **MISSING** | `/opt/android/sdk/emulator` does not exist |
| Android system images | **MISSING** | `/opt/android/sdk/system-images` does not exist |
| Installed SDK components | `build-tools` (`36.0.0`, `37.0.0`), `platforms` (`android-36`, `android-36.1`, `android-37.0`), `platform-tools` (`adb`), `cmdline-tools` (`avdmanager`, `sdkmanager`) | Build-only SDK |
| `docker` / `podman` / `qemu-system-x86_64` | **MISSING** | No nested container or software VM binary |
| `adb devices -l` / `avdmanager list avd` | Empty / None | No connected device or AVD |
| `git` / `.git` / `gh` CLI | `git` present, **`.git` MISSING, `gh` MISSING** | Cannot commit, push, or trigger GitHub Actions from container |
| Outbound HTTPS (read-only verified) | **REACHABLE (HTTP 200)** | `repo.maven.apache.org`, `dl.google.com`, `api.github.com` |
| Connected cloud device services | **NONE** | No Firebase Test Lab / BrowserStack / Sauce Labs env vars or config |

### Candidate Remote Emulator Platforms Evaluated (Free-First)

| Option | Cost | Usable Now From This Container? | Findings |
| --- | --- | --- | --- |
| **1. GitHub Actions hosted Linux runners** | **FREE** (public repo: `private: False`) | **NOT from this container** (no `.git`, no `gh`, no auth token; no commits/pushes allowed). **YES for owner via GitHub.** | Active workflows verified read-only via GitHub API. Free GitHub-hosted Linux runners (`ubuntu-24.04` / `ubuntu-latest`) provide KVM for `reactivecircus/android-emulator-runner`. No emulator job exists yet in `.github/workflows/`. |
| **2. Android Emulator through CI** | **FREE** (same GitHub Actions quota) | **No (requires workflow push/dispatch by owner)** | `.github/workflows/android-ci.yml` currently runs unit tests, lint, debug APK, R8, Firebase Emulator, and PGlite — zero Android Emulator steps. |
| **3. Gradle Managed Virtual Devices (GMD)** | **FREE** (runs on host/CI) | **No** | `grep` confirmed zero `managedDevices`, zero `testInstrumentationRunner`, and zero `app/src/androidTest/` source directory in `app/build.gradle`. Also still requires KVM + emulator + system image on the host. |
| **4. Existing connected Android testing services** | N/A | **No** | None configured in repository or environment. Paid cloud device farms excluded per scope. |
| **5. Existing repository automation workflows** | **FREE** | **Read-only verified** | Three active workflows on `shajeduzzamanenan992008inc/SMS-Reader`: `android-ci.yml`, `android-release.yml`, `codeql.yml`. |

### Live GitHub Actions Status (Read-Only API Check)

| Workflow | Run | Commit | Result | Key Observation |
| --- | --- | --- | --- | --- |
| `Android CI` (`android-ci.yml`) | `#51` (`id=50505057613`) | `546ade1` | **SUCCESS** | All 4 jobs passed on `ubuntu-26.04`; unexpired artifacts `nexora-ci-reports` (`9,094,001` bytes) and `nexora-ci-backend-reports` (`2,547` bytes). |
| `CodeQL Advanced` (`codeql.yml`) | `#38` | `546ade1` | **SUCCESS** | Passed on `main`. |
| `Android Signed Release Build` (`android-release.yml`) | `#5` (`id=50505171727`) | `546ade1` | **FAILURE** | Failed exclusively at `Validate release signing secrets exist` (dispatched with default `signed_release` without the four `ANDROID_UPLOAD_*` secrets). |

---

## Task 2 — Android Runtime Execution Evidence

| Runtime Check | Status | Evidence / Exact Blocker |
| --- | --- | --- |
| Remote emulator platform | **NOT EXECUTED** | Best free target is GitHub Actions (`ubuntu-24.04` with `/dev/kvm`); cannot be pushed/dispatched from this container (no `.git`, no `gh`, no push allowed). |
| Android API level (emulator) | **NOT EXECUTED** | Recommended free CI target: API `34` or `36` (`x86_64`, `google_apis`). |
| Verified debug APK path | **PASS** | `app/build/outputs/apk/debug/app-debug.apk` (`12M`) |
| APK SHA-256 | **PASS** | `74193e1994cbd4f4ebb178a47b1d075ec15389fd0a55b6d016e7230ed36b379f` (matches Phase 8; signed with verified `CN=Android Debug`, `com.omega.nexora`, `versionCode=3`, `versionName=1.2`, `minSdk=24`, `targetSdk=36`). |
| Virtual device boot completion | **BLOCKED** | No `/dev/kvm`, no `emulator`, no system image locally; no remote dispatch access. |
| Actual APK installation (`adb install`) | **BLOCKED** | No booted emulator / device (`adb devices -l` empty). |
| Actual app launch (`am start`) | **BLOCKED** | No booted emulator / device. |
| Package & version check (`dumpsys package`) | **BLOCKED** | APK manifest verified statically in Phase 8; runtime `dumpsys` not executed. |
| Actual emulator screenshots | **NONE** | No emulator available. **Zero fabricated screenshots.** |
| Crash logs (`logcat`) | **BLOCKED** | No emulator available. |
| Main dashboard navigation | **BLOCKED** | No emulator available. |
| Add Project UI navigation | **BLOCKED** | Dialog error-guidance logic verified via Robolectric (`ReaderActivationAndDialogTest`: 7/7 PASS), NOT rendered/clicked on an actual Android virtual device. |

---

## Task 3 — SMS Runtime Testing Matrix (Strict Method Separation)

Static inspection confirmed `SmsReceiver` (`app/src/main/java/com/omega/nexora/SmsReceiver.java`) is exported with `android.permission.BROADCAST_SMS`, listens for `android.provider.Telephony.SMS_RECEIVED`, validates `Brand.valid(context)` and `Projects.hasAny(context)`, concatenates `SmsMessage` parts, and spawns a `goAsync()` background thread calling `Sync.handle(app, address, body, slot)` followed by `SmsInbox.scan(app)`.

Crucial test-coverage finding: `grep -rnI 'SmsReceiver\|onReceive\|SMS_RECEIVED' app/src/test/` returned **`NO_MATCHES`** — even Robolectric does **not** currently invoke `SmsReceiver.onReceive`.

| Scenario (Synthetic Only) | Parser-Only / Unit Test | Compiled-Bytecode Simulation (Phase 8) | Robolectric JVM Suite (Phase 9) | Actual Emulator SMS Injection (`adb emu sms send`) | Actual Android `SmsReceiver.onReceive` Execution |
| --- | --- | --- | --- | --- | --- |
| 1. bKash payment (`BK9TEST001`, BDT 150.00) | PASS | `SIMULATED_PASS` | PASS (parser/payload suites) | **BLOCKED** | **BLOCKED** |
| 2. Nagad payment (`NG9TEST002`, BDT 250.00) | PASS | `SIMULATED_PASS` | PASS (parser/payload suites) | **BLOCKED** | **BLOCKED** |
| 3. Rocket payment (`RK9TEST003`, BDT 350.00) | PASS | `SIMULATED_PASS` | PASS (parser/payload suites) | **BLOCKED** | **BLOCKED** |
| 4. Ordinary personal SMS | PASS | `SIMULATED_PASS` (excluded) | PASS (parser/payload suites) | **BLOCKED** | **BLOCKED** |
| 5. OTP SMS | PASS | `SIMULATED_PASS` (excluded) | PASS (privacy/parser suites) | **BLOCKED** | **BLOCKED** |
| 6. PIN / password SMS | PASS | `SIMULATED_PASS` (excluded) | PASS (privacy/parser suites) | **BLOCKED** | **BLOCKED** |
| Runtime `RECEIVE_SMS` / `READ_SMS` permission prompt | N/A | N/A | N/A | **BLOCKED** | **BLOCKED** |
| Project assignment & room DB persistence on device | N/A | `SIMULATED_PASS` (single-owner route) | PASS (`OwnershipAndIsolationTest`, `FinalRegressionTest`, `Phase24LifecycleAndSyncTest`) | **BLOCKED** | **BLOCKED** |

> **Honest Acceptance Determination:** SMS reception is **NOT** marked successful because no actual emulator `SMS_RECEIVED` event reached `SmsReceiver.onReceive` on an Android virtual device.

---

## Task 4 — Isolated Backend Verification (Firebase Emulator)

| Check | Result | Evidence |
| --- | --- | --- |
| Command executed | `bash scripts/run-firebase-emulator-ci.sh --report-dir /tmp/p9-fb-report` | Exit code `0` (`FB_EMUL_EXIT=0`) |
| Static rules & bootstrap policy checks | **PASS** | `ALL 18+ FIREBASE RTDB RULE & SERVER-SIDE OWNER BOOTSTRAP POLICY CHECKS PASSED` |
| Live isolated emulator rules suite | **PASS** | `demo-nexora` — **42/42 assertions PASSED** (`emulator-startup.log`, `emulator-test.log`, `assertion-summary.txt`, `exit-code-summary.txt`, `rules-validation.log`; temp dir deleted after run) |
| Production Firebase writes | **ZERO** | No connections or write requests sent to `rh-esports-1f458-default-rtdb.firebaseio.com` |
| Authenticated app-in-emulator → Firebase Emulator E2E sync | **BLOCKED** | Requires running APK inside an Android emulator (and note: `MainActivity` intentionally enforces `usesCleartextTraffic="false"` and authenticated project-scoped sessions — no auth bypass or fake endpoint invented). |

---

## Task 5 — Robolectric Recovery (RESOLVED — 20/20 Suites, 123/123 PASS)

### Root Cause Confirmed
- `app/build.gradle:131` depends on `org.robolectric:robolectric:4.18.1`, which requires `android-all-instrumented-16-robolectric-13921718-2-i7.jar`.
- `app/build.gradle:113-117` checks `/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7` (older artifact cached in sandbox image) and forces `robolectric.offline=true` + `robolectric.dependency.dir`.

### Authorized Recovery Performed (Offline Security Kept Strictly ON)
1. Verified outbound HTTPS access to official Maven Central (`https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented/16-robolectric-13921718-2-i7/`).
2. Downloaded the authentic artifact into temporary directory `/tmp/robo-13921718-2-i7` (`219,890,011` bytes) and verified **all published Maven Central checksums**:
   - **JAR SHA-1:** `acde943717cc05a317f3244a50f133cebf60f2a1` (exact match)
   - **POM SHA-1:** `6aece60134e1b6d6a0a2966cd0fb7ad6c2beeea1` (exact match)
   - **JAR SHA-512:** `320d9c079fd6ce64a61587d31aad44c76c26c9684b47f1b3287db24f0e0cbfe92da5e92f429baf051e224af8ddcddec50adc96c8a73f8fe007c25bb5d21feafe` (exact match)
3. Kept `app/build.gradle` **100% unmodified** and kept **`robolectric.offline=true` strictly enforced** using a temporary Gradle init script (`/tmp/robo-offline-p9.init.gradle`) pointing `robolectric.dependency.dir` at `/tmp/robo-13921718-2-i7`.
4. Executed on Temurin JDK `21.0.13.1 LTS`:
   ```bash
   ./gradlew :app:testDebugUnitTest --rerun-tasks --init-script /tmp/robo-offline-p9.init.gradle --no-daemon --max-workers=1 --console=plain
   ```
   Logged `PHASE9_ROBO_OFFLINE=true DIR=/tmp/robo-13921718-2-i7` and exited **`BUILD SUCCESSFUL in 1m 19s`** (`ROBO_GRADLE_EXIT=0`).
5. Cleaned up `/tmp/robo-13921718-2-i7` and `/tmp/robo-offline-p9.init.gradle` immediately after completion.

### Complete 20-Suite Unit Test Results (123/123 Passed)

| Suite | Tests | Failed | Errors | Skipped | Time |
| --- | ---: | ---: | ---: | ---: | ---: |
| `com.omega.nexora.BrandPolicyTest` | 7 | 0 | 0 | 0 | 0.013s |
| `com.omega.nexora.DesignSystemAndThemeTest` | 7 | 0 | 0 | 0 | 18.092s |
| `com.omega.nexora.EncryptedStorageAndCredentialsRobolectricTest` | 7 | 0 | 0 | 0 | 0.387s |
| `com.omega.nexora.FinalRegressionTest` | 15 | 0 | 0 | 0 | 0.877s |
| `com.omega.nexora.IdentityMigrationTest` | 6 | 0 | 0 | 0 | 0.006s |
| `com.omega.nexora.MultilingualAndLocaleRobolectricTest` | 4 | 0 | 0 | 0 | 1.808s |
| `com.omega.nexora.OwnershipAndIsolationTest` | 7 | 0 | 0 | 0 | 0.115s |
| `com.omega.nexora.Phase232UiAndAnimationTest` | 6 | 0 | 0 | 0 | 3.837s |
| `com.omega.nexora.Phase233AuditTest` | 5 | 0 | 0 | 0 | 4.199s |
| `com.omega.nexora.Phase24LifecycleAndSyncTest` | 9 | 0 | 0 | 0 | 2.156s |
| `com.omega.nexora.Phase25GapClosureTest` | 4 | 0 | 0 | 0 | 0.726s |
| `com.omega.nexora.Phase27UniversalReaderKeyTest` | 7 | 0 | 0 | 0 | 1.028s |
| `com.omega.nexora.Phase28ProductionCertificationTest` | 6 | 0 | 0 | 0 | 1.035s |
| `com.omega.nexora.PrivacyDisclosuresTest` | 3 | 0 | 0 | 0 | 0.667s |
| `com.omega.nexora.ProductionUpgradeVerificationTest` | 5 | 0 | 0 | 0 | 0.403s |
| `com.omega.nexora.ReaderActivationAndDialogTest` | 7 | 0 | 0 | 0 | 1.862s |
| `com.omega.nexora.SmsParserAndPayloadTest` | 4 | 0 | 0 | 0 | 0.073s |
| `com.omega.nexora.SmsParserLocalizationTest` | 3 | 0 | 0 | 0 | 0.051s |
| `com.omega.nexora.SyncAuthorizationAndHttpSentinelTest` | 3 | 0 | 0 | 0 | 0.124s |
| `com.omega.nexora.ThirtyLanguageLocalizationTest` | 8 | 0 | 0 | 0 | 3.945s |
| **TOTAL** | **123** | **0** | **0** | **0** | — |

Note: The sandbox image's pre-seeded path (`/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7`) was **not** modified. To eliminate the mismatch permanently inside future offline containers, update the sandbox base cache to `16-robolectric-13921718-2-i7` (or run on GitHub Actions CI where `localRoboDir` does not exist and Maven Central provides the verified artifact directly).

---

## Practical Free Remote Emulator Path (Ready for Owner Execution on GitHub Actions)

Because `shajeduzzamanenan992008inc/SMS-Reader` is **public**, GitHub Actions Linux runners are **free** and support `/dev/kvm` hardware virtualization. Below is the exact workflow blueprint (NOT committed or added from this container, per rules):

1. Add a manual (`workflow_dispatch`) job `.github/workflows/android-emulator-e2e.yml` pinned to SHA-verified actions (`actions/checkout`, `actions/setup-java` JDK 21, `reactivecircus/android-emulator-runner@<pinned-sha>` on `ubuntu-24.04`).
2. Step: check KVM availability (`ls -la /dev/kvm` and grant access if needed).
3. Emulator config: `api-level: 34` (or `36`), `arch: x86_64`, `target: google_apis`, `disable-animations: true`.
4. Build or download `app/build/outputs/apk/debug/app-debug.apk` (verify SHA-256).
5. Install & grant synthetic test permissions:
   - `adb install -r app/build/outputs/apk/debug/app-debug.apk`
   - `adb shell dumpsys package com.omega.nexora | grep -E "versionCode|versionName"`
   - `adb shell pm grant com.omega.nexora android.permission.RECEIVE_SMS` (and test ungranted prompt flow first before granting)
   - `adb shell am start -n com.omega.nexora/.MainActivity`
6. Capture real screenshots via `adb exec-out screencap -p > dashboard.png` (and after opening Add Project dialog).
7. Inject the 6 synthetic SMS messages via `adb emu sms send <sender> "<synthetic-body>"` (zero real SMS, zero real secrets).
8. Inspect `adb logcat -d` for crashes, `SmsReceiver` execution, Room state (debug build / `run-as com.omega.nexora`), and confirm OTP/PIN/personal messages are excluded.
9. Run Firebase Emulator on `127.0.0.1` with `adb reverse` **only** against an isolated demo project (`demo-nexora`), never production.
10. Upload screenshots, `logcat.txt`, and `dumpsys` summary via `actions/upload-artifact`.

---

## Remaining Blockers

1. **No Live Emulator Execution Yet (Android Runtime = 20%):** Needs owner to add/dispatch the free GitHub Actions emulator workflow above (or run on a local host/physical Android device with KVM/ADB).
2. **No `SmsReceiver.onReceive` Test or `app/src/androidTest/` Suite:** Add dedicated `SmsReceiver` Robolectric/instrumentation coverage in a future approved code-change phase.
3. **Production Firebase Security Incident (OPEN):** 21/21 live paths previously returned HTTP 200 unauthenticated; hardened `firebase/database.rules.json` is NOT deployed to production; requires owner backup, IOC review, deployment approval, and authenticated architecture decision (Key-Gen `/api/v1` + Supabase vs Firebase Admin Cloud Function + Firebase Auth).
4. **Reader Key Revocation Unverified:** Manual backend action required for `[REDACTED_READER_KEY]` (no automated key-rotation API exists in this repository).
5. **Release Signing & Pinning:** GitHub Actions Run `#5` failed strictly on missing `ANDROID_UPLOAD_*` secrets; `Brand.CERT` remains unpinned until the production upload certificate is created.
6. **Persistent Sandbox Robolectric Cache:** Pre-seeded image directory still holds `16-robolectric-13921718-i7`; future offline container runs without the init-script/verified artifact will hit the mismatch again.
