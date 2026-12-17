# Automated Test & Build Verification Results (Phase 2.3.3)

**Verification Environment:** Linux headless container · OpenJDK 21 (Java 17 source/target) · Android SDK 36 · Gradle Wrapper 9.3.1 · Node 20 · No `.git` metadata · Zero attached ADB/Emulator targets.

---

## 1. Command Execution Log

| Check | Exact Command | Exit Code | Verified Output Summary |
|---|---|---|---|
| **Debug APK Assembly** | `./gradlew :app:assembleDebug --no-daemon --max-workers=1 --console=plain` | `0` | `BUILD SUCCESSFUL`; produced `app/build/outputs/apk/debug/app-debug.apk` (`8,208,961` bytes) |
| **Release Javac & R8 Shrink (Unsigned)** | `./gradlew :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 --no-daemon --max-workers=1 --console=plain` | `0` | `BUILD SUCCESSFUL` in `1m 19s` (`24 executed, 1 up-to-date`) |
| **JUnit & Robolectric Suite** | `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain` | `0` | **71 / 71 tests passed** across **13 test classes** (`0 failed, 0 errors, 0 skipped`) |
| **Android Lint (Debug)** | `./gradlew :app:lintDebug --no-daemon --max-workers=1 --console=plain` | `0` | `BUILD SUCCESSFUL`; report at `app/build/reports/lint-results-debug.html` (non-fatal advisories only: `ApplySharedPref`, `UnusedAttribute`, `AppBundleLocaleChanges`) |
| **30-Language Validator** | `node scripts/validate-localization.mjs` | `0` | `187` canonical keys, `4` plurals blocks, `30` locales, `0` errors |
| **Security Hygiene Gate** | `bash scripts/security-gate.sh --skip-git` | `0` | `SECURITY GATE PASSED` (`--skip-git` used because workspace snapshot omits `.git`; CI uses `--require-git`) |
| **Security Gate Self-Tests** | `node --test scripts/test-security-gate.mjs` | `0` | **19 / 19** TAP subtests passed |
| **Release Signing Verifier Self-Tests** | `node --test scripts/test-verify-release-signing.mjs` | `0` | **17 / 17** TAP subtests passed |
| **Firebase RTDB Rules Policy Check** | `node scripts/validate-firebase-rules.mjs` | `0` | `ALL 18+ FIREBASE RTDB RULE & SERVER-SIDE OWNER BOOTSTRAP POLICY CHECKS PASSED` |
| **Supabase Migration Policy Check** | `node scripts/validate-supabase-migrations.mjs` | `0` | `ALL SUPABASE MIGRATION INVARIANTS & 14 POLICY TESTS PASSED` |
| **ADB / Live Emulator Visual Check** | `adb devices` | `0` | Empty device list -> **`DEVICE_VISUAL_QA_NOT_VERIFIED`** |
| **Remote GitHub Actions Run Query** | `which gh; git log -n 3` | N/A | No `gh` CLI and no `.git` metadata in workspace -> **`GITHUB_CI_NOT_VERIFIED`** |

---

## 2. Unit & Robolectric Test Breakdown (`71 / 71` Passed)

| Test Class | Tests | Failures / Skipped | Scope Verified |
|---|---|---|---|
| `BrandPolicyTest` | 5 | 0 / 0 | Release cert config failure codes (`NX-CFG-001`..`003`), debug vs release behavior |
| `DesignSystemAndThemeTest` | 7 | 0 / 0 | Light/Dark/System themes, splash & footer behavior, Reduced Motion toggle |
| `EncryptedStorageAndCredentialsRobolectricTest` | 7 | 0 / 0 | AES-256-GCM envelope encryption, atomic writes, tamper fail-closed |
| `IdentityMigrationTest` | 6 | 0 / 0 | `com.omega.nexora` identity migration & legacy cleanup |
| `MultilingualAndLocaleRobolectricTest` | 4 | 0 / 0 | Runtime wrapping, RTL mirroring, persistence |
| `OwnershipAndIsolationTest` | 7 | 0 / 0 | Single-project ownership (`ASSIGNED` / `UNASSIGNED` / `AMBIGUOUS` / `LEGACY`) |
| `Phase232UiAndAnimationTest` | 6 | 0 / 0 | Visible Language pills, CosmicBackgroundView touch/lifecycle, Reduced Motion, Orbitron/Inter fallback |
| **`Phase233AuditTest` (New)** | **5** | **0 / 0** | **7+ locale runtime switch sweep (`bn`, `ar`, `ur`, `hi`, `zh-CN`, `zh-TW`, `ja`, `es`), machine-token invariance, `GlowStyleHelper.styleDialog`, `"৳ 1,250.00"` fallback, listener/shader caching, `NexoraFooterSvgView` script-safe spacing & detach cleanup, single-line `app_name` title & project dialog glow/controls contract** |
| `ReaderActivationAndDialogTest` | 6 | 0 / 0 | Project dialog validation & `ACTIVATION_CONTRACT_BLOCKED` fail-closed gate |
| `SmsParserAndPayloadTest` | 4 | 0 / 0 | OTP/PIN/debit rejection & raw SMS field stripping |
| `SmsParserLocalizationTest` | 3 | 0 / 0 | Bangla digits & Unicode normalization |
| `SyncAuthorizationAndHttpSentinelTest` | 3 | 0 / 0 | `SYNC_AUTHORIZATION_BLOCKED` & HTTPS endpoint enforcement |
| `ThirtyLanguageLocalizationTest` | 8 | 0 / 0 | All 30 locales loaded, plurals, RTL flags, native display names |
