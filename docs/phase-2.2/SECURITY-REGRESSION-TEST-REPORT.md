# SECURITY REGRESSION TEST REPORT

- **Status Summary:**
  - **Locally verified:** **45/45** Gradle JVM/Robolectric unit tests, **19/19** security-gate regression tests (`test-security-gate.mjs`), **17/17** release signing verifier tests (`test-verify-release-signing.mjs`), **19** Firebase rules unit checks (`validate-firebase-rules.mjs`), **14** Supabase policy checks (`validate-supabase-migrations.mjs`), and static `security-gate.sh`.
  - **Emulator verified:** **42** live Firebase RTDB Emulator assertions (`run-firebase-emulator-ci.sh`) and real PostgreSQL 19.0 PGlite schema/RLS/trigger assertions (`test-supabase-pglite.mjs`).
  - **GitHub verified:** **Unverified** (no remote push / Actions access from container).

## 1. Suite Results Overview

| Suite | Executed Command | Result | Assertions / Tests |
|---|---|---|---|
| Unit & Robolectric | `./gradlew --no-daemon --max-workers=1 testDebugUnitTest --console=plain` | PASS (`exit 0`) | **45/45** passed (9 test classes) |
| Static Security Hygiene | `bash scripts/security-gate.sh` | PASS (`exit 0`) | All gates clean |
| Security Gate Self-Test | `node --test scripts/test-security-gate.mjs` | PASS (`exit 0`) | **19/19** passed |
| Signing Verifier Suite | `node --test scripts/test-verify-release-signing.mjs` | PASS (`exit 0`) | **17/17** passed |
| Firebase Rules Static Model | `node scripts/validate-firebase-rules.mjs` | PASS (`exit 0`) | **19+** assertions passed |
| Live Firebase RTDB Emulator | `bash scripts/run-firebase-emulator-ci.sh` | PASS (`exit 0`) | **42/42** assertions passed |
| Supabase Migration Invariants | `node scripts/validate-supabase-migrations.mjs` | PASS (`exit 0`) | **14/14** assertions passed |
| Live PostgreSQL PGlite | `node scripts/test-supabase-pglite.mjs` | PASS (`exit 0`) | All migration/RLS/trigger checks passed |

## 2. Phase 2.2 New Regression Coverage

- `BrandPolicyTest`: malformed certificate rejection (`INVALID_CERTIFICATE_CONFIGURATION`), debug certificate rejection (`DEBUG_CERTIFICATE_ON_RELEASE`), debug SHA-256 rejection as release pin.
- `ReaderActivationAndDialogTest`: fail-closed `ACTIVATION_CONTRACT_BLOCKED` with zero HTTP requests, path-traversal key blocking, legacy `Api.isReaderActive`/`Api.sendHeartbeat` `SecurityException`, authenticated `/projects/{pid}/readers/{key}` contract checks, Project dialog UI simplification verification, and Edit Project SIM/method filter preservation.
- `test-verify-release-signing.mjs` Tests 14–17: custom non-`"upload"` alias acceptance, unsigned APK `RELEASE_SIGNING_NOT_CONFIGURED` failure, debuggable release APK rejection, and APK credential-artifact leak detection.
- `test-firebase-emulator.mjs`: active/disabled reader status inspection, disabled reader heartbeat denial (`401`), self-activation denial (`401`), cross-project/stranger/unauthenticated activation denial (`401`), and legacy `/readers/` access denial (`401`).
