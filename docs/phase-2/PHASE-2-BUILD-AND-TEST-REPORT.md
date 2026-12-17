# Phase 2 Build and Test Report

All checks below were executed cleanly in this container after the final code edit.

## Summary of Executed Checks

| Check / Suite | Result | Details |
| :--- | :--- | :--- |
| `compile_applet` | PASSED | Incremental Android Gradle build clean |
| `./gradlew :app:testDebugUnitTest` | PASSED | **30 tests passed, 0 failed, 0 skipped** across 6 test classes (see breakdown below) |
| `./gradlew :app:lintDebug` | PASSED | **0 errors** (`app/build/reports/lint-results-debug.xml`) |
| `./gradlew :app:assembleDebug` | PASSED | Built `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8` | PASSED | Compiled Release Java & generated R8 mapping `app/build/outputs/mapping/release/mapping.txt` |
| `bash scripts/verify-release-signing.sh --apk ... --allow-debug` | PASSED | Verified V2 SHA-256 certificate digest `393860...113c`, `com.omega.nexora`, SDK 24..36, R8 mapping |
| `bash scripts/security-gate.sh` | PASSED | Clean (0 violations across Java sources, manifest, secrets, logging, raw SMS, encryption, isolation) |
| `node --test scripts/test-security-gate.mjs` | PASSED | **19/19 passed** (includes `--require-git` synthetic fixtures & negative bypass tests) |
| `node --test scripts/test-verify-release-signing.mjs` | PASSED | **13/13 passed** (includes cross-platform Windows/POSIX & build-tools 37 verification) |
| `node scripts/validate-firebase-rules.mjs` | PASSED | All 18+ Firebase RTDB rules & server bootstrap invariant checks passed |
| `bash scripts/run-firebase-emulator-ci.sh` | PASSED | Live Firebase Database Emulator `demo-nexora`: **33 assertions passed**, `FAILURE_CATEGORY=NONE` |
| `node scripts/validate-supabase-migrations.mjs` | PASSED | All migration invariants & 14 policy tests passed |
| `node scripts/test-supabase-pglite.mjs` | PASSED | Real PostgreSQL 19.0 (PGlite 0.6.0) RLS, immutability, quarantine & owner bootstrap suite passed |

## Android Test Suite Breakdown (`:app:testDebugUnitTest`)
- `IdentityMigrationTest`: **6 passed** (package identity, Bangla digit parser normalization, Brand AES credit decryption bound to `com.omega.nexora`)
- `OwnershipAndIsolationTest` (Robolectric SDK 36): **7 passed** (single owner `ASSIGNED`, `UNASSIGNED`, `AMBIGUOUS`, unknown SIM isolation, cross-project `SecurityException` guards, `LEGACY_UNVERIFIED` multi-target migration)
- `SmsParserAndPayloadTest` (Robolectric SDK 36): **4 passed** (OTP/PIN/auth/debit/failed/promo rejection, `PaymentPayload.buildProjectScoped` & `assertNoForbiddenKeys`)
- `BrandPolicyTest`: **3 passed** (`RELEASE_CERTIFICATE_NOT_CONFIGURED` when `CERT` empty, `OK_DEBUG`, matching vs tampered pinning)
- `EncryptedStorageAndCredentialsRobolectricTest` (Robolectric SDK 36): **7 passed** (`sms_store.enc` zero plaintext, 1-byte tamper fail-closed, `.tmp` crash recovery, 8-step `sms_store.json` migration, failed migration preserving legacy file, owner-scoped `updateForOwner`/`deleteForOwner`, `project_creds.enc` isolation + `REAUTH_REQUIRED` + legacy `"projects"` migration)
- `SyncAuthorizationAndHttpSentinelTest` (Robolectric SDK 36 + `ServerSocket` HTTP/1.1 sentinel): **3 passed** (`Sync.flush` fails closed with `SYNC_AUTHORIZATION_BLOCKED` & 0 HTTP requests; `AMBIGUOUS`/unknown-SIM blocking; `syncAuthorizedProject` sends zero raw body text/OTP/PIN/legacy `/sms_inbox/`/cross-project requests)

*Note on Robolectric local container cache:* `app/build.gradle` configures `testOptions.unitTests.all` to use `/home/appuser/.m2/repository/.../16-robolectric-13921718-i7` in offline mode ONLY when that container pre-cache path exists, avoiding Maven Central HTTP 429 rate-limiting locally while leaving GitHub CI resolution unmodified.

## Verification Status

- **Implemented:** Full Phase 2 code + test suites + workflow/script fixes.
- **Locally tested:** All commands above passed after final edits.
- **GitHub CI verified:** Pending remote CI run after push.
- **Backend emulator verified:** Live Firebase RTDB Emulator & PGlite PostgreSQL suites passed locally.
- **Production verified:** Not verified.
- **Physical device verified:** Not verified.
- **Owner action required:** Push to GitHub `main` and trigger CI; run physical device QA.
