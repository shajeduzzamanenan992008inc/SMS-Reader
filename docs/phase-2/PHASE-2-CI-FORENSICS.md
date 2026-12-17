# Phase 2 CI Failure Forensics & Workflow Repair

## Investigation of GitHub Actions Run `50011888388`
- Checked accessibility from this execution environment using `curl` against:
  - `https://api.github.com/repos/shajeduzzamanenan992008inc/SMS-Reader`
  - `https://api.github.com/repos/shajeduzzamanenan992008inc/SMS-Reader/actions/runs/50011888388`
- Both endpoints returned **HTTP `404 Not Found`** (`{"message": "Not Found"}`), and `gh` CLI is not installed / no GitHub token is available in this container.
- **Honest Forensic Statement:** Because the repository/run metadata is private and unauthenticated from this container, the exact job log of remote run `50011888388` could **not** be directly inspected here.

## Concrete CI Failure Causes Found and Fixed Locally
While remote run logs were inaccessible, running the exact `.github/workflows/android-ci.yml` steps locally immediately surfaced two real failures in the repository before our fixes:
1. **`scripts/security-gate.sh` & `scripts/test-security-gate.mjs` Architecture Mismatch:** Previously checked non-existent Kotlin/Compose directories (`core/network`, `domain/sync`, `BuildConfig`) and banned `READ_SMS` globally, causing Step `"Static Security, Privacy, Secret & Play Policy Hygiene Gate"` to fail on the canonical Java repo. Fixed and verified locally (exit 0, 19/19 tests pass).
2. **`scripts/verify-release-signing.sh` Failure Under Build-Tools `37.0.0`:** In build-tools `37.0.0`, `apksigner verify --print-certs` prints `V2 Signer: certificate SHA-256 digest:` instead of `Signer #1 certificate SHA-256 digest:`. Fixed regex/awk extraction so both formats verify cleanly (13/13 regression tests pass + real `app-debug.apk` verified cleanly).
3. **`android-release.yml` Preflight Coverage:** Updated `.github/workflows/android-release.yml` to execute `node --test scripts/test-security-gate.mjs`, `node scripts/validate-firebase-rules.mjs`, and `node scripts/validate-supabase-migrations.mjs` alongside `security-gate.sh --require-git` and `test-verify-release-signing.mjs`.

## Verification Status

- **Implemented:** Repaired `security-gate.sh`, `test-security-gate.mjs`, `verify-release-signing.sh`, `test-verify-release-signing.mjs`, and updated `.github/workflows/android-release.yml`.
- **Locally tested:** Executed all CI steps locally (`security-gate.sh`, `test-security-gate.mjs`, `test-verify-release-signing.mjs`, `validate-firebase-rules.mjs`, `run-firebase-emulator-ci.sh`, `validate-supabase-migrations.mjs`, `test-supabase-pglite.mjs`, `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:compileReleaseJavaWithJavac`, `:app:minifyReleaseWithR8`, and `verify-release-signing.sh`). Note: `--require-git` was tested on synthetic git repos because the imported AI Studio workspace has no `.git` directory.
- **GitHub CI verified:** Not yet run remotely after Phase 2 fixes; remote logs for run `50011888388` remain inaccessible from container.
- **Backend emulator verified:** Firebase RTDB Emulator & PGlite PostgreSQL suites passed locally.
- **Production verified:** Not applicable.
- **Physical device verified:** Not applicable.
- **Owner action required:** Push changes to GitHub branch `main` and confirm the green Actions run on `android-ci.yml`. Inspect historical run `50011888388` in GitHub UI if you want historical comparison.
