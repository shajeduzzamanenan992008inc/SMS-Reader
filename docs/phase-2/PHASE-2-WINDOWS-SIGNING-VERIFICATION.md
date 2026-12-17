# Phase 2 Windows & Cross-Platform Signing Verification

## Root Fixes Applied
1. **`scripts/verify-release-signing.sh`:**
   - Cross-platform tool lookup resolves Windows executables (`apksigner.bat`, `aapt2.exe`) as well as Unix binaries (`apksigner`, `aapt2`) across `ANDROID_SDK_ROOT` / `ANDROID_HOME` and `PATH`, selecting the highest semantic build-tools version (`sort -V`).
   - Updated certificate SHA-256 extraction to handle **Android SDK Build-Tools 37.0.0** `apksigner` output (`V2 Signer: certificate SHA-256 digest: ...`) alongside older build-tools (`Signer #1 certificate SHA-256 digest: ...`).
   - Added explicit non-zero exit-code and missing-tool diagnostics without leaking keystore passwords.
2. **`scripts/test-verify-release-signing.mjs`:**
   - Replaced Unix-only binary paths and `sh`-dependent spawning with cross-platform `resolveAndroidTools()` (`apksigner.bat` / `aapt2.exe` on `win32`) and `runAndroidTool()` (`cmd.exe /d /c` quoting `.bat` scripts cleanly on Windows, direct execution on POSIX).
   - Added unit/regression tests covering:
     - Tests 1–10: matching/mismatched APK & AAB certificates, missing keystore/alias, bad password non-leakage, missing/empty R8 mapping, debug certificate gating (`--allow-debug`).
     - Test 11: Windows `.bat` vs POSIX binary resolution (`resolveAndroidTools`).
     - Test 12: Clear missing-SDK / missing-`apksigner` diagnostics (`findSdkBuildTool`).
     - Test 13: Tool non-zero exit-code propagation (`runAndroidTool`).

## Verification Status

- **Implemented:** `scripts/verify-release-signing.sh`, `scripts/test-verify-release-signing.mjs`.
- **Locally tested (Linux):** `node --test scripts/test-verify-release-signing.mjs` (**13/13 passed** against Android SDK build-tools `37.0.0`); `verify-release-signing.sh` passed on compiled `app-debug.apk` + R8 `mapping.txt` + `debug.keystore`.
- **GitHub CI verified:** Pending remote CI run (`android-ci.yml` runs `test-verify-release-signing.mjs` and `verify-release-signing.sh`).
- **Backend emulator verified:** Not applicable.
- **Production verified:** Unsigned release APK verified via R8 mapping (`compileReleaseJavaWithJavac`, `minifyReleaseWithR8`); signed `.aab`/`.apk` verification awaits CI secrets (`ANDROID_UPLOAD_KEYSTORE_BASE64`, etc.).
- **Physical device verified:** Not applicable.
- **Windows execution verified:** Cross-platform `.bat`/`.exe` discovery and dispatch unit-tested via mocked `win32` platform checks in Test 11; **native execution on a physical Windows host was NOT executed in this Linux container** and requires confirmation on Windows if targeted.
- **Owner action required:** Provision GitHub release signing secrets for `android-release.yml`; optionally run `node --test scripts/test-verify-release-signing.mjs` once on a Windows developer machine if Windows local signing verification is required.
