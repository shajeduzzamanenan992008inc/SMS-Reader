# CI/CD Workflows & GitHub Actions Verification

**Workflows Inspected:** `.github/workflows/android-ci.yml`, `.github/workflows/android-release.yml`  
**Prior Remote Runs Cited in Request:** Run `50307471051` (previous pass), Run `50318389816` (baseline commit `07ff1639` failure)

---

## 1. Root-Cause Diagnosis of CI Run `50318389816` Failure

Commit `07ff1639` added Phase 2.7 API methods and UI callers in `MainActivity.java`, `DashboardDialogs.java`, `Sync.java`, and `ReaderActivation.java`, causing **28 javac compilation errors** during the `:app:testDebugUnitTest` CI job:
- `5` Java errors in `ReaderActivation.java` (`CODE_SCHEMA_INVALID` missing constant + `nonce`/`devId` declared out of scope after `isNexoraPlatform()` check).
- `23` missing resource symbol references across `20` `R.string.*` identifiers omitted from `values/strings.xml` and the `30` localized packs.

All `28` compilation defects (plus `Projects.bindCredentials` revocation `lastError` preservation) are fixed and verified locally with `:app:testDebugUnitTest` (`92/92`), `:app:lintDebug`, `:app:assembleDebug`, `:app:minifyReleaseWithR8`, `validate-localization.mjs`, `security-gate.sh`, `validate-firebase-rules.mjs`, and `test-supabase-pglite.mjs` passing.

---

## 2. Workflow Pipeline Audit (`.github/workflows/`)

- **`android-ci.yml` (`push`/`pull_request` on `main`):**
  - Runs `security-gate.sh --require-git` + `test-security-gate.mjs` + `test-verify-release-signing.mjs` + `validate-localization.mjs`
  - Runs Firebase RTDB emulator rules check (`run-firebase-emulator-ci.sh`) and real PostgreSQL `PGlite` migration suite (`test-supabase-pglite.mjs`)
  - Runs Gradle `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `compileReleaseJavaWithJavac`, `minifyReleaseWithR8`, and `verify-release-signing.sh --allow-debug`.
- **`android-release.yml` (`workflow_dispatch` / `v*` tag):**
  - Requires repository Secrets: `NEXORA_RELEASE_KEYSTORE_BASE64`, `NEXORA_RELEASE_KEYSTORE_PASSWORD`, `NEXORA_RELEASE_KEY_ALIAS`, `NEXORA_RELEASE_KEY_PASSWORD`, and `NEXORA_RELEASE_CERT_SHA256` + matching pinned `Brand.CERT`.
  - Fails closed cleanly with `RELEASE_SIGNING_NOT_CONFIGURED` until owner secrets are configured.

---

## 3. Re-Run Status

- Local CI-equivalent gates **PASSED** after Phase 2.7 fixes.
- Remote GitHub Actions re-run after committing/pushing these fixes is **NOT EXECUTED** (`git push` / GitHub Actions dispatch not run from sandbox).
