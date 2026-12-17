# RELEASE SIGNING REPAIR REPORT

- **Status Summary:**
  - **Implemented:** Environment-driven release signing in `app/build.gradle`, workflow secret passing in `.github/workflows/android-release.yml`, strict APK/AAB/metadata/debuggable/secret verifier checks in `scripts/verify-release-signing.sh`, `.gitignore` secret/keystore exclusions.
  - **Locally verified:** `:app:assembleRelease` without secrets fails closed cleanly (`exit 1`) with `RELEASE_SIGNING_NOT_CONFIGURED`; `scripts/test-verify-release-signing.mjs` passes **17/17** ephemeral-keystore tests; `verify-release-signing.sh --allow-debug` on `app-debug.apk` passes (`SIGNING_STATUS=DEBUG_SIGNING_VERIFIED`).
  - **Owner action required:** Provision real upload keystore and configure GitHub Actions secrets (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS`, `ANDROID_UPLOAD_KEY_PASSWORD`) in repository settings before expecting a signed release build.
  - **Blocked / Not verified:** Real production release APK/AAB signing with owner's production keystore (`assembleRelease` cleanly blocked locally because production secrets are absent).

## 1. Gradle Signing & Fail-Closed Guard (`app/build.gradle`)

- Added environment-driven `signingConfigs.release` reading:
  - `KEYSTORE_PATH` (fallback `NEXORA_RELEASE_STORE_FILE`)
  - `STORE_PASSWORD` (fallback `NEXORA_RELEASE_STORE_PASSWORD`)
  - `KEY_ALIAS` (fallback `NEXORA_RELEASE_KEY_ALIAS`)
  - `KEY_PASSWORD` (fallback `NEXORA_RELEASE_KEY_PASSWORD`)
- Kept `signingConfigs.debugConfig` (`debug.keystore` / `androiddebugkey`) completely isolated to `buildTypes.debug`.
- Added `gradle.taskGraph.whenReady` enforcement targeting `assembleRelease`, `bundleRelease`, `packageRelease`, `signReleaseBundle`:
  - Validates all four signing variables are non-empty and the keystore file exists on disk.
  - Verified failure output when absent:
    `RELEASE_SIGNING_NOT_CONFIGURED: Missing release signing environment variables: KEYSTORE_PATH, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD`
- Debug builds (`assembleDebug`, `testDebugUnitTest`, `lint`) run cleanly without release signing secrets.

## 2. Verifier & GitHub Workflow Diagnostics

- `.github/workflows/android-release.yml`:
  - Emits `RELEASE_SIGNING_NOT_CONFIGURED` when required secrets are missing.
  - Removes hardcoded `KEY_ALIAS != "upload"` restriction so any valid alias works cleanly.
  - Passes missing `KEY_ALIAS: ${{ secrets.ANDROID_UPLOAD_KEY_ALIAS }}` env var to `"Build Signed Release APK and AAB"`.
- `scripts/verify-release-signing.sh`:
  - Emits deterministic markers: `RELEASE_SIGNING_NOT_CONFIGURED:`, `RELEASE_CERTIFICATE_MISMATCH:`, `RELEASE_SIGNING_STATUS=RELEASE_SIGNING_VERIFIED`, `SIGNING_STATUS=DEBUG_SIGNING_VERIFIED`.
  - Verifies APK (`apksigner verify` + `aapt2 dump badging`), AAB (`jarsigner -verify` + `keytool -printcert -jarfile`), `applicationId == com.omega.nexora`, non-empty version metadata, `android:debuggable` absent on release builds, R8 mapping non-empty, and archives free of `.env`/`.jks`/`.keystore`/`google-services.json`/`local.properties` artifacts.
  - Windows (`apksigner.bat`, `aapt2.exe`) and Linux/macOS (`apksigner`, `aapt2`) tool resolution regression-tested via `scripts/test-verify-release-signing.mjs`.
