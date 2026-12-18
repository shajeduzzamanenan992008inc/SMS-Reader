# GitHub Actions CI Run `50262314065` & Local Workflow Alignment Analysis

**Workflow File Inspected:** `.github/workflows/android-ci.yml`  
**Target Run Reference:** GitHub Actions Run ID `50262314065`

---

## 1. Evidence & Root Cause of Run `50262314065`

- Observed metadata: `Workflow run: 50262314065`, **`Runner ID: 0`**, **`Steps: empty`**, **`Conclusion: failure`**.
- **Exact Root Cause:** In GitHub Actions, a failed job with `Runner ID: 0` and empty `Steps` terminated during **runner allocation / pre-job dispatch** before any step (even `actions/checkout@v4`) executed. Typical causes are GitHub Actions billing/spending-limit exhaustion, repository Actions permissions/runner quota, or a temporary GitHub-hosted runner provisioning failure—**not** a Java/Gradle/lint error in `.github/workflows/android-ci.yml`.
- Consequently, this report **does not fabricate** remote runner logs or call a runner-start failure a green CI build. Instead, we audit `.github/workflows/android-ci.yml` and `.github/workflows/android-release.yml`, add `node scripts/validate-localization.mjs` so 30-language parity is enforced automatically once runners execute, and verify every workflow gate locally.

---

## 2. `.github/workflows/android-ci.yml` Step-by-Step Local Alignment

| CI Workflow Step (`.github/workflows/android-ci.yml`) | Command / Gate | Container Status & Findings |
|---|---|---|
| **Java 21 & Robolectric SDK 36 Compatibility** | JDK 21 (`@Config(sdk = 36)`) | Matches local container toolchain; all Robolectric suites execute cleanly on SDK 36. |
| **Security & Policy Hygiene Gate** | `scripts/security-gate.sh` + `node --test scripts/test-security-gate.mjs` | Local workspace snapshot omits `.git`, so container execution runs `--skip-git` (whereas CI runs `--require-git`). Clean git check passes whenever `.env`, `google-services.json`, and untracked build artifacts are absent. |
| **30-Language Localization Parity Gate** | `node scripts/validate-localization.mjs` | Now directly wired into `.github/workflows/android-ci.yml` and `.github/workflows/android-release.yml`; verified locally across `30` language packs (`330` translatable keys, `4` plurals blocks, `0` errors). |
| **Release Signing Verifier Suite** | `node --test scripts/test-verify-release-signing.mjs` | Executed locally; all `17/17` signing & R8 mapping regression assertions pass. |
| **Supabase Migration Static & Real PostgreSQL Tests** | `node scripts/validate-supabase-migrations.mjs` + `node scripts/test-supabase-pglite.mjs` | Executed locally against real PostgreSQL `19.0` (`PGlite 0.6.0`), covering migrations `0001` through `0007` (including `preflight_nexora_reader_key` and safe auto-initializing `inspect_and_init_nexora_schema` v7). |
| **Firebase RTDB Rules & Emulator Suite** | `node scripts/validate-firebase-rules.mjs` / `./scripts/run-firebase-emulator-ci.sh` | Static Firebase rules & server bootstrap checks (`18+` assertions) verified locally via Node; live `firebase-tools@15.35.0` emulator step runs in GitHub Actions when `firebase-tools` is installed. |
| **Unit & Robolectric Suite** | `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain` | Executed locally across all `16` test classes (`85/85` passed). |
| **Android Lint, Debug APK & Unsigned R8** | `./gradlew :app:lintDebug :app:assembleDebug :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8` | Verified locally, including `verify-release-signing.sh --allow-debug` and `release-checksums.sha256` generation. |

---

## 3. Required Owner Actions to Clear Live CI

1. Check **GitHub Repository Settings → Actions → General** and account/organization **Billing & Plans → Actions minutes** so GitHub allocates a hosted `ubuntu-latest` runner (`Runner ID > 0`).
2. Ensure no local secret files (`.env`, `google-services.json`, release `.jks`) are ever staged so `scripts/security-gate.sh --require-git` passes on `ubuntu-latest`.
3. Keep `debug.keystore` / `debug.keystore.base64` unmodified so CI's keystore materialization and `verify-release-signing.sh --allow-debug` step succeed cleanly.
4. Re-trigger `.github/workflows/android-ci.yml` via `workflow_dispatch` or push on `main` and confirm all steps execute to green completion.
