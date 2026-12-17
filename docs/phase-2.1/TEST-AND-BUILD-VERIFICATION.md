# Phase 2.1 — Test, Lint & Build Verification

All checks below were executed directly in the workspace **after** the Phase 2.1 audit and Multilingual updates (`--no-daemon --max-workers=1`).

## 1. Android Unit & Robolectric Tests (`:app:testDebugUnitTest`)
**Result: 37 / 37 passed (0 failed, 0 skipped)**

| Test Suite | Tests | Result | Scope |
|---|---|---|---|
| `BrandPolicyTest` | 3/3 | PASS | Debug vs release certificate policy (`RELEASE_CERTIFICATE_NOT_CONFIGURED`, tamper detection) |
| `IdentityMigrationTest` | 6/6 | PASS | Official package `com.omega.nexora`, credit line integrity (`Powered by Shajeduzzaman Enan`) |
| `OwnershipAndIsolationTest` | 7/7 | PASS | Single-owner `ProjectRouter`, SIM slot isolation, `LEGACY_UNVERIFIED` migration, `Store.updateForOwner` |
| `SmsParserAndPayloadTest` | 4/4 | PASS | English MFS SMS parsing, OTP/PIN/debit rejection, `PaymentPayload` privacy & forbidden-key guards |
| `SmsParserLocalizationTest` | 3/3 | PASS | Bengali & English incoming credit SMS parsing, Bangla digits, OTP/PIN/debit rejection, neutral payload schema |
| `EncryptedStorageAndCredentialsRobolectricTest` | 7/7 | PASS | AES-256-GCM cipher, encrypted `sms_store.enc`, encrypted `project_creds.enc`, fail-closed integrity states |
| `SyncAuthorizationAndHttpSentinelTest` | 3/3 | PASS | Fail-closed `SYNC_AUTHORIZATION_BLOCKED` (0 requests), project-scoped HTTP sentinel isolation |
| `MultilingualAndLocaleRobolectricTest` | 4/4 | PASS | Bengali default locale, 100% key parity/conjuncts (`bn-BD` & `en`), English fallback, RTL direction, `MainActivity` safe recreation preserving Settings tab & encrypted data |

## 2. Gradle Lint, Debug APK & Release R8 Build
- `./gradlew :app:lintDebug :app:assembleDebug :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 --no-daemon --max-workers=1 --console=plain` -> **BUILD SUCCESSFUL**
  - `:app:lintDebug`: Passed cleanly (0 fatal/error blockers; report written to `app/build/reports/lint-results-debug.html`).
  - `:app:assembleDebug`: Generated `app/build/outputs/apk/debug/app-debug.apk`.
  - `:app:minifyReleaseWithR8`: Generated Release DEX and non-empty R8 mapping at `app/build/outputs/mapping/release/mapping.txt`.

## 3. Security, Signing, Firebase & Supabase Local Verification
- `bash scripts/security-gate.sh` -> **PASSED**
- `node --test scripts/test-security-gate.mjs` -> **19 / 19 PASSED**
- `node --test scripts/test-verify-release-signing.mjs` -> **13 / 13 PASSED**
- Debug APK + Release R8 mapping verification (`verify-release-signing.sh --allow-debug`) -> **PASSED**
- `node scripts/validate-firebase-rules.mjs` -> **18+ checks PASSED**
- `bash scripts/run-firebase-emulator-ci.sh` -> **33 live Firebase RTDB Emulator assertions PASSED**
- `node scripts/validate-supabase-migrations.mjs` -> **14 policy assertions PASSED**
- `node scripts/test-supabase-pglite.mjs` -> **PostgreSQL 19.0 (PGlite 0.6.0) RLS, immutability, quarantine & bootstrap assertions PASSED**

## 4. Verification Boundaries
- **Verified locally:** Full JVM/Robolectric SDK 36 test suite, Android Lint, Debug APK + Release R8 compilation, scripts, Firebase RTDB Emulator, PGlite PostgreSQL.
- **Not verified here:** Remote GitHub Actions runner execution, Android Instrumented tests on a real device/streaming emulator, physical Dual-SIM SMS broadcast reception.
