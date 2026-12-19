# NexOra-SMS-Reader — Phase 11: Android E2E Results & Lifecycle Remediation

**Date:** 2026-12-19  
**Remote `main` HEAD SHA:** `2e413a10bf54ae258476f4d68e5417b1c6176d91`  
**Android Runtime Certification Score:** **20% — BLOCKED (NO EMULATOR EXECUTION YET)**

---

## 1. Critical Test-Design Defect Found & Fixed (P1)

During Phase 11 audit of:
- `app/src/main/java/com/omega/nexora/SmsReceiver.java` (`lines 11-40`)
- `app/src/main/java/com/omega/nexora/Projects.java`
- `app/src/main/java/com/omega/nexora/ProjectRouter.java` (`lines 26-47`)
- `app/src/main/java/com/omega/nexora/BackendAuthorization.java` (`lines 31-77`)
- `app/src/main/java/com/omega/nexora/Sync.java` (`lines 56-118`)
- `app/src/androidTest/java/com/omega/nexora/SmsReceiverInstrumentationTest.java`
- `.github/workflows/android-emulator-e2e.yml`

**Defect confirmed:** Phase 10's workflow ran `./gradlew :app:connectedDebugAndroidTest` (whose `SmsReceiverInstrumentationTest.tearDown()` wipes `Prefs`, `sms_store.enc`, `project_creds.enc`, and `NexoraDatabase`) and then executed `adb emu sms send` **without seeding a project**. Because `SmsReceiver.java:15` returns immediately when `!Projects.hasAny(context)`, all 6 synthetic broadcasts would have been silently dropped, and there was no post-injection persistence assertion.

**Remediation implemented (zero changes to `app/src/main/**`):**
1. Added **`app/src/androidTest/java/com/omega/nexora/EmulatorSmsPipelineSeedTest.java`** with 3 orchestrated methods:
   - `seedIsolatedTestProject`: creates strictly one synthetic project (`avd_e2e_single_proj`, `https://isolated.example.invalid/api/v1`, synthetic key, **no `authToken`/`deviceCredential`** so `BackendAuthorization.canUploadSms()` remains `false` / `SYNC_AUTHORIZATION_BLOCKED`).
   - `verifyReceivedSmsPersistenceAndRedaction`: forces disk + Android Keystore reload (`Store.resetCacheForTesting()`), checks **both** `Store.all()` and `NexoraDatabase.smsDao().getAllOrdered()` contain **exactly 3** records (`BK9AVD0001`, `NG9AVD0002`, `RK9AVD0003`), each `CREDIT`, `ASSIGNED`, `ownerProjectId == avd_e2e_single_proj`, `candidateCount == 1`, verifies outbound `PaymentPayload.buildProjectScoped()` contains zero forbidden/raw/OTP/PIN/personal strings, and confirms outbound auth remains blocked.
   - `cleanupIsolatedTestProject`: clears sandbox state cleanly after capture.
2. Updated **`.github/workflows/android-emulator-e2e.yml:168-206`**:
   - Excludes `EmulatorSmsPipelineSeedTest` from batch `connectedDebugAndroidTest` via `-Pandroid.testInstrumentationRunnerArguments.notClass=com.omega.nexora.EmulatorSmsPipelineSeedTest`.
   - Re-installs both APKs, grants synthetic `RECEIVE_SMS` / `READ_SMS` permissions, executes `seedIsolatedTestProject`, asserts `OK (1 test)`, injects all 6 synthetic SMS messages via `adb emu sms send`, executes `verifyReceivedSmsPersistenceAndRedaction`, asserts `OK (1 test)`, captures `02-after-sms.png`, runs `cleanupIsolatedTestProject`, and scans redacted `logcat` for crashes.

---

## 2. Six Synthetic SMS Case Status Matrix

| # | Sender | Case | Unit / Robolectric (Phase 11) | `androidTest` APK (Compiled) | Live Emulator `adb emu sms send` + Room Read-Back |
| ---: | --- | --- | --- | --- | --- |
| 1 | `bKash` | Incoming payment (`BK9AVD0001`, Tk 150.00) | PASS (20/20 = 123/123) | COMPILED, PENDING RUN | **BLOCKED (PENDING CI RUN)** |
| 2 | `Nagad` | Incoming payment (`NG9AVD0002`, Tk 250.00) | PASS | COMPILED, PENDING RUN | **BLOCKED (PENDING CI RUN)** |
| 3 | `16216` | Incoming payment (`RK9AVD0003`, Tk 350.00) | PASS | COMPILED, PENDING RUN | **BLOCKED (PENDING CI RUN)** |
| 4 | `Friend` | Ordinary personal SMS (rejected) | PASS | COMPILED, PENDING RUN | **BLOCKED (PENDING CI RUN)** |
| 5 | `bKash` | OTP message (rejected, redacted in logs) | PASS | COMPILED, PENDING RUN | **BLOCKED (PENDING CI RUN)** |
| 6 | `bKash` | PIN / password reset (rejected, redacted in logs) | PASS | COMPILED, PENDING RUN | **BLOCKED (PENDING CI RUN)** |

---

## 3. Compiled Artifact Verification (Phase 11)

- **Command:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest --init-script /tmp/robo-p11.init.gradle --no-daemon --max-workers=1 --console=plain`
- **Exit status:** `0` (`BUILD SUCCESSFUL in 1m 19s`, 73 actionable tasks)
- **Unit tests:** `20/20` suites, `123/123` passed, `0` failed, `0` errors, `0` skipped (`robolectric.offline=true` enforced using checksum-verified `16-robolectric-13921718-2-i7`)
- **`app/build/outputs/apk/debug/app-debug.apk` SHA-256:** `74193e1994cbd4f4ebb178a47b1d075ec15389fd0a55b6d016e7230ed36b379f`
- **`app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` SHA-256:** `5a7a97c7a7624c0c7d418be4c9aa21098a3f41ff1e9e722c42d38fe55f6ed569`

---

## 4. Exact Execution Blocker & Note on `SmsReceiver.java`
- **Why live emulator E2E is BLOCKED:** This container runs gVisor (`4.19.0-gvisor`) with no `/dev/kvm`, no `emulator` binary, no Android system image, no `.git`, and no `gh` CLI. Zero screenshots or emulator logs exist yet — none were fabricated.
- **Note on `SmsReceiver.java:26-39`:** `goAsync()` returns `null` if invoked directly outside an OS-dispatched `sendOrderedBroadcast` (`PendingResult` is package-private). Therefore, `SmsReceiverInstrumentationTest` verifies manifest/permission contract and pre-`goAsync()` guard paths plus real 3GPP PDU decoding → ingestion, while OS-dispatched `SmsReceiver.onReceive()` executes via `adb emu sms send` inside `.github/workflows/android-emulator-e2e.yml`.
- **Owner Action:** Commit/push Phase 11 files and run **GitHub → Actions → Android Virtual Device E2E → Run workflow**, then inspect artifact `nexora-avd-e2e-evidence` (`seed-result.txt`, `sms-verify-result.txt`, `01-launch.png`, `02-after-sms.png`, `logcat-redacted.txt`, `androidTests/`).
