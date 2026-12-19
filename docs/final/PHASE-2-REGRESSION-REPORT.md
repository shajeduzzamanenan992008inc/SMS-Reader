# PHASE-2-REGRESSION-REPORT.md

তারিখ: 2026-12-19  
Environment: Windows (Git Bash), JDK 21 (temp), Android SDK platform 36 + build-tools 36.0.0 (temp), Node v26.13.0. No `.git` in workspace. Reference repo read-only at `/tmp/nexora-key-gen`.

## 1. Phase 2 defects found and fixed

| ID | Defect | Location | Fix | Test |
|---|---|---|---|---|
| D1 | Re-auth could never resume: `requiresReauth = !hasValidCredentials()` ran while `requiresReauth` was still true | `Projects.java` `updateCredentials`, `refreshSupabaseBearerToken` | Clear flag first, recompute, clear `lastError`/label when valid | `successfulSupabaseReauthResumesPendingSync`, `updateCredentialsClearsReauthOnlyWhenCredentialsComplete` |
| D2 | HTTP 403 fell into generic retry (not marked blocked; risk of repeated retries) | `Sync.java` `flushLocked` catch `HttpError` | 403 → `PERMISSION_DENIED` + `AUTH_BLOCKED`; token kept; no reauth; worker returns failure | `supabase403IsNotTreatedAsAuthExpiry` |
| D3 | HTTP 429 `Retry-After` only shown in the error text; next flush still called network immediately | `Sync.java` | Store per-project deadline in Prefs (`sync_retry_after_<projectId>`); skip network until deadline; clear on success | `supabase429HonorsRetryAfterAndKeepsPending` |
| D4 | HTTP 5xx behavior not regression-covered | `Sync.java` | Confirm `RETRY_REQUIRED` + WorkManager exponential backoff; pending rows stay uploadable | `supabase5xxUsesControlledRetryAndKeepsPending` |
| D5 | Missing `schema_version` on consume was treated as valid/assumed (schema 0/6) | `ReaderActivation.java` `activateViaSupabaseRpc` | Require explicit `schema_version` (>=6 legacy, >=7 when preflight exists); fail closed, keep recovery nonce, mark consumed | `supabaseConsumeWithoutSchemaVersionFailsClosed`, `legacyConsumeWithoutSchemaVersionFailsClosed`, `legacyPre0007DeploymentUsesThreeArgConsumeWithoutAssumingSchemaZero` |
| D6 | `Sync.verifySchemaAndIdentityNow` could mark a project `VERIFIED` when `identity` was missing, and defaulted version via `optInt` | `Sync.java` lines 300-405 | Fail closed with `SCHEMA_VALIDATION_FAILED` on missing/invalid version, missing identity, project mismatch, or schema>=7 with empty `reader_name` | `schemaVerificationFailsClosedOnMissingVersionOrIdentity`, plus updated Phase28 fixture |
| D7 | Malformed preflight/inspect (non-JSON, missing fields, HTTP 200 garbage) could degrade to legacy or skip checks | `ReaderActivation.java` `preflightSupabaseKey`, `inspectAndInitSchemaBeforeConsume`, `invalidPreflight`, `schemaContractFailure` | Only HTTP 404 on preflight means legacy capability; explicit boolean `ok`; required identity + reader_name + schema>=7; non-JSON/malformed/404-inspect fails closed | `malformedPreflightResponseFailsClosedWithoutConsume`, `preflightMissingSchemaVersionFailsClosedBeforeConsume`, `preflightProjectNameMismatchAndMissingReaderNameBlockBeforeConsume` |
| D8 | Entered project name not consistently compared with server canonical project name | `ReaderActivation.java` `normalizeProjectName`/`projectNamesMatch`, callers | Normalized compare (trim + collapse spaces + lowercase) on preflight, consume, universal auth | `preflightProjectNameMismatchAndMissingReaderNameBlockBeforeConsume`, `consumeProjectNameMismatchFailsClosed`, PGlite section 26 |
| D9 | Consume response fields (`project_id`, `project_name`, `activation_status`, `key_status`) not all validated | `ReaderActivation.java` `activateViaSupabaseRpc` | Reject missing/empty fields; 0007 path rejects empty `reader_name`; mismatch clears recovery nonce | New regression tests + PGlite |
| D10 | Local consumed marker only set after full validation; crash after server consumption could lose one-time marker | `ReaderActivation.java` `activateViaSupabaseRpc` | Record consumed marker immediately when `activated=true`; keep nonce for recovery | Existing Phase28 concurrency/lost-response test |
| D11 | Upstream `_update_key_row` accepts raw SQL SET fragment | Reference repo `universal_service.py:2713` | Not fixable (read-only repo). Audited all callers; added local RPC SQL-boundary tests | PGlite section 26 |
| D12 | Phase 1 test expected missing `schema_version` to activate with version 0 | `FinalRegressionTest.java` | Renamed to `supabaseConsumeWithoutSchemaVersionFailsClosed` with strict expectation (requirement changed) | Same test |
| D13 | Test mocks used payloads that did not match real 0006/0007 RPC shapes | `Phase24LifecycleAndSyncTest`, `ProductionUpgradeVerificationTest`, `Phase28ProductionCertificationTest` | Mocks updated to authoritative contracts; assertions not weakened | All pass |
| D14 | Signing test suite failed once because `ANDROID_SDK_ROOT` was not set in the shell | Environment only | Re-run with temp SDK env: 17/17 pass | Signing suite |

Note: D2-D4 were partially present in Phase 1 code, but Phase 1 had no regression tests for 403, 429 persistence, 5xx, or re-auth resume; D1 made resume impossible.

## 2. Files modified (Phase 2)

Source:
- `app/src/main/java/com/omega/nexora/ReaderActivation.java`
- `app/src/main/java/com/omega/nexora/Sync.java`
- `app/src/main/java/com/omega/nexora/Projects.java`

Tests/scripts:
- `app/src/test/java/com/omega/nexora/FinalRegressionTest.java` (15 tests: 3 Phase 1 area + 12 new/tightened)
- `app/src/test/java/com/omega/nexora/Phase24LifecycleAndSyncTest.java`
- `app/src/test/java/com/omega/nexora/ProductionUpgradeVerificationTest.java`
- `app/src/test/java/com/omega/nexora/Phase28ProductionCertificationTest.java`
- `scripts/test-supabase-pglite.mjs` (SQL injection/malformed input boundary section)

Docs:
- Added: `PHASE-2-CONTRACT-AUDIT.md`, `PHASE-2-SQL-SECURITY-AUDIT.md`, `PHASE-2-SUPABASE-AUTH-VERIFICATION.md`, `PHASE-2-SCHEMA-COMPATIBILITY.md`, `PHASE-2-REGRESSION-REPORT.md`
- Updated with Phase 2 notes: all 12 Phase 1 files in `docs/final/`.

## 3. Executed tests and results

| Check | Command | Result |
|---|---|---|
| Unit + Robolectric | `./gradlew :app:testDebugUnitTest` | **PASS** — 19 suites, **113 tests**, 0 failures, 0 errors, 0 skipped (XML verified) |
| PGlite PostgreSQL 19.0 / PGlite 0.6.0 | `node scripts/test-supabase-pglite.mjs` | **PASS** (exit 0) — includes 0001-0007, idempotency, RLS, preflight, auto-init, batch, immutability, quarantine, owner bootstrap, and new SQL injection boundary tests |
| Security gate | `bash scripts/security-gate.sh --skip-git` | **PASS** (exit 0) |
| Security gate test suite | `node scripts/test-security-gate.mjs` | **PASS** — 19/19 (exit 0) |
| Localization validator | `node scripts/validate-localization.mjs` | **PASS** — 30 languages, 0 errors (exit 0) |
| Migration validator | `node scripts/validate-supabase-migrations.mjs` | **PASS** — 14 policy tests (exit 0) |
| Firebase rules validator | `node scripts/validate-firebase-rules.mjs` | **PASS** — 18+ checks (exit 0) |
| Signing verifier tests | `ANDROID_SDK_ROOT=<temp sdk> node --test scripts/test-verify-release-signing.mjs` | **PASS** — 17/17, 0 fail (exit 0; first run failed only without SDK env) |
| Android lint debug | `./gradlew :app:lintDebug` | **PASS** — 0 errors, 147 warnings (`app/build/reports/lint-results-debug.txt`) |
| Debug APK | `./gradlew :app:assembleDebug` | **PASS** — `app/build/outputs/apk/debug/app-debug.apk`, 8,303,525 bytes, SHA-256 `8edc58ea...7b0c15bd9` |
| Release Java compile | `./gradlew :app:compileReleaseJavaWithJavac` | **PASS** |
| R8 release shrink | `./gradlew :app:minifyReleaseWithR8` | **PASS** — `app/build/outputs/mapping/release/mapping.txt`, 12,405,531 bytes, 119,774 lines, SHA-256 `eee3f5a9...c1422` |
| Debug APK signing verifier | `STORE_PASS=android KEY_PASS=android bash scripts/verify-release-signing.sh --apk ... --mapping ... --keystore debug.keystore --alias androiddebugkey --allow-debug` | **PASS** — `SIGNING_STATUS=DEBUG_SIGNING_VERIFIED`, v2 verified; bundled secret scan clean |

Gradle combined run: `./gradlew :app:assembleDebug :app:lintDebug :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 --no-daemon --max-workers=1` → **BUILD SUCCESSFUL**, exit 0.

### 3.1 Security & privacy test coverage map

| Requirement | Evidence |
|---|---|
| Payment-only SMS classification | `SmsParserAndPayloadTest`, `IdentityMigrationTest`, `SmsParserLocalizationTest` |
| OTP/PIN/password exclusion | `SmsParserAndPayloadTest.rejectsOtpPinAuthCodesAndLoginAlerts` |
| Project isolation | `OwnershipAndIsolationTest`; PGlite cross-project asserts; `Phase24LifecycleAndSyncTest` |
| Encrypted storage | `EncryptedStorageAndCredentialsRobolectricTest` |
| Credential revocation | `Phase28ProductionCertificationTest.standaloneUniversalKeyPersistsEncryptedAndFailsClosedOnRevocation` |
| Deleted-project tombstones | Phase28 one-time lock survives project delete; PGlite immutability |
| Idempotent synchronization | `Phase24LifecycleAndSyncTest`, `Phase28ProductionCertificationTest.offlineQueueRetryIdempotencyDeletionQuarantineAndMultilingualRtl`, `FinalRegressionTest` batch ACK helpers |
| Log redaction | Security gate (logging checks); security-gate test suite |
| Sensitive data leakage | Security gate + signing verifier secret scan + `EncryptedStorage...` |
| Malformed server responses | New `FinalRegressionTest` malformed preflight/consume/schema tests; PGlite malformed/null inputs |
| Replay and concurrency attacks | `Phase28ProductionCertificationTest.concurrentActivationAndLostResponseNonceRecovery`; PGlite one-time consumption/immutability |

## 4. Remaining vulnerabilities / limitations

- Key-Gen `_update_key_row` raw SQL fragment boundary gap (upstream; no current unsafe caller).
- `Brand.CERT` is empty → release builds fail closed on pinning; debug keystore only used to verify the verifier.
- `lint { abortOnError false; checkReleaseBuilds false }` remains in `app/build.gradle` (future errors may not fail CI).
- 147 lint warnings remain (non-functional).
- `.git` is absent → no diff, no remote CI/CodeQL verification.
- No separate dependency vulnerability scanner.
- 429 deadline uses device wall clock; a clock change can move the wait.
- No live backend or physical dual-SIM testing; Firebase emulator not run locally.
- PostgREST schema cache reload after migration 007 on live Supabase is not verified.

## 5. Final classification

- Repository-local tests/build/lint/security scripts: **all executed and pass**.
- Production certification: **NOT GIVEN** (external blockers remain; weighted score 72/100).
- Upstream and owner items: see `PHASE-2-CONTRACT-AUDIT.md`, `PHASE-2-SQL-SECURITY-AUDIT.md`, and `FINAL-OWNER-ACTION-CHECKLIST.md`.
