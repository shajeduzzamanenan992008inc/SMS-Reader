# Build and Test Report

Date: 2026-12-17

## Environment

- OS: Windows (Git Bash)
- JDK: Temurin 21 (`C:/Users/Enan/AppData/Local/Temp/nexora-toolchain/jdk/jdk-21.0.13.1+2`)
- Android SDK: `C:/Users/Enan/AppData/Local/Temp/nexora-toolchain/sdk` (platforms 36 / 36.1, build-tools 36.0.0 / 36.1.0)
- Gradle wrapper: 9.3.1
- Android Gradle Plugin: 9.1.1
- Dependencies resolved from Google Maven / Maven Central on first run, then offline.

## Build Configuration Changes

- `app/build.gradle`: `compileSdk 36`, `targetSdk 36`, `namespace` / `applicationId` = `com.omega.nexora`, added `testImplementation 'junit:junit:4.13.2'`, `testOptions.unitTests.returnDefaultValues = true`.
- `build.gradle`: AGP `9.1.1` (was `8.3.2`) to match Gradle 9.3.1 and SDK 36 toolchain.
- `settings.gradle`: `rootProject.name = "NexOra-SMS-Reader"`.
- Added Gradle 9.3.1 wrapper (`gradlew`, `gradlew.bat`, wrapper jar/properties). Previous wrapper properties pointed to Gradle 8.4 with no wrapper jar/scripts present.

## Commands and Results

### Full Debug + Release Compile/R8

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug \
  :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 \
  --no-daemon --max-workers=1 --console=plain
```

Result: `BUILD SUCCESSFUL in 10m 14s`, exit code 0 (71 tasks).

- Unit tests: `:app:testDebugUnitTest` passed. XML report: `tests="6" skipped="0" failures="0" errors="0"`.
- Lint first run reported 2 errors (`PermissionImpliesUnsupportedChromeOsHardware`, missing telephony uses-feature) and 97 warnings.
- `:app:assembleDebug` produced `app/build/outputs/apk/debug/app-debug.apk`.
- `:app:compileReleaseJavaWithJavac` and `:app:minifyReleaseWithR8` passed; mapping at `app/build/outputs/mapping/release/mapping.txt`.
- Note: `:app:lintVitalRelease` does not exist because existing `lint { checkReleaseBuilds false }` disables it. It was removed from command lists and CI workflow commands.

### Post-fix Lint + Debug Assemble

After adding the telephony `<uses-feature>`:

```bash
./gradlew :app:lintDebug :app:assembleDebug --offline --no-daemon --max-workers=1 --console=plain
```

Result: `BUILD SUCCESSFUL in 3m 57s`, exit code 0. Lint report: 0 errors, 97 warnings (warnings are pre-existing style/dependency/deprecation notices). `app-debug.apk` rebuilt.

### APK Identity Verification

```bash
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk
```

Evidence:
- `package: name='com.omega.nexora' versionCode='1' versionName='1.0' compileSdkVersion='36'`
- `application-label:'NexOra-SMS-Reader'`
- `launchable-activity: name='com.omega.nexora.MainActivity'`
- `targetSdkVersion:'36'`, `minSdkVersion:'24'`

R8 mapping check:
- `grep -c "com.omega.nexora" mapping.txt` → 832
- `grep -c "com.ishan" mapping.txt` → 0

### Other Checks

| Check | Result |
| --- | --- |
| `node scripts/validate-supabase-migrations.mjs` | exit 0 |
| `node scripts/validate-firebase-rules.mjs` | exit 0 |
| `bash scripts/security-gate.sh --skip-git` | exit 2 — stale path mismatch (see Legacy Audit) |
| `node scripts/test-security-gate.mjs` | exit 1 — stale gate expectations |
| `node scripts/test-verify-release-signing.mjs` | exit 1 — Windows `apksigner` `.bat` spawn issue |

## Not Run / Not Possible

- **Robolectric tests:** no Robolectric dependency or tests existed in the repository. Added JVM JUnit tests instead; did not add Robolectric.
- **Release APK/AAB signed build:** no `signingConfigs.release` or keystore exists; release signing configuration was protected and not created.
- **Real device/emulator UI check:** no emulator/device run was performed. UI/theme changes were not visually verified.
- **Lint baseline:** warnings remain (97), none are errors.
