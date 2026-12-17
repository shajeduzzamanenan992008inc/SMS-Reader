# Phase 2 Baseline and Source Integrity

- **App:** NexOra-SMS-Reader
- **Package / Application ID:** `com.omega.nexora`
- **Founder & Builder:** Shajeduzzaman Enan
- **Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader`
- **Baseline Commit:** `ade67e16e543d9cd20c554fddb4e5b6f1235ae7ce234d717cfbd4ee123a85472`

## Authoritative Architecture Observed

Work was performed strictly against the checked-out canonical Java + Android Views codebase under `app/src/main/java/com/omega/nexora/`:
- `MainActivity.java`, `SmsAdapter.java`, `Ui.java`, `BrandFooterView.java`, `BarChartView.java`, `RingView.java`
- `Sms.java`, `SmsParser.java`, `SmsReceiver.java`, `SmsInbox.java`, `SimSlot.java`, `Store.java`
- `Project.java`, `Projects.java`, `Prefs.java`, `ProjectRouter.java` (added)
- `Sync.java`, `SyncResult.java`, `Api.java`, `HttpError.java`, `KeyDisabled.java`, `PaymentPayload.java` (added), `BackendAuthorization.java` (added), `IntegritySeal.java` (added)
- `CryptoEngine.java` (added), `AndroidKeyStoreCipher.java` (added), `Brand.java`
- `KeepAliveService.java`, `BootReceiver.java`

No phantom Kotlin/Compose modules (`core/network`, `domain/sync`, etc.) were assumed or referenced by production code or security tooling.
In `app/build.gradle`, `compileSdk 36`, `targetSdk 36`, `minSdk 24`, and `applicationId "com.omega.nexora"` were preserved. `debugConfig` signing was preserved, and Robolectric `4.16.1` + `androidx.test:core:1.6.1` were added strictly under `testImplementation`.

## Verification Status

- **Implemented:** Canonical Java + Android Views source reconstruction and Gradle test dependencies (`app/build.gradle`).
- **Locally tested:** `compile_applet`, `:app:testDebugUnitTest` (30 tests), `:app:lintDebug` (0 errors), `:app:assembleDebug`, `:app:compileReleaseJavaWithJavac`, `:app:minifyReleaseWithR8`, `bash scripts/security-gate.sh`.
- **GitHub CI verified:** Not yet executed on GitHub-hosted runners in this session.
- **Backend emulator verified:** Live Firebase RTDB Emulator (33 assertions) and PGlite PostgreSQL 19.0 RLS suite (20+ assertions) passed locally.
- **Production verified:** Not performed (no production deployment or production release keystore present).
- **Physical device verified:** Not performed (cloud container has no physical handset or ADB access).
- **Owner action required:** Push/PR to GitHub Actions on branch `main` to verify on remote CI runners; test APK on physical Dual-SIM Android hardware.
