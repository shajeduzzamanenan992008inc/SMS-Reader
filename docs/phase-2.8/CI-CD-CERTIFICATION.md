# CI/CD Certification — NexOra-SMS-Reader

---

## 1. Workflow Inspection (`/.github/workflows/`)

- **`android-ci.yml`**: Runs JDK 21, Android SDK, `security-gate.sh --require-git`, `validate-localization.mjs`, Gradle unit/Robolectric tests, `lintDebug`, and `assembleDebug`.
- **`android-release.yml`**: Builds minified release artifacts (`assembleRelease` / `bundleRelease`), verifies signature + R8 `mapping.txt` via `scripts/verify-release-signing.sh` against owner keystore secrets (`KEYSTORE_B64`, `KEY_ALIAS`, `STORE_PASSWORD`, `KEY_PASSWORD`), and uploads release bundles.

---

## 2. Container Execution Status vs. Remote GitHub Actions Gate

| Pipeline Stage | Local Container Status | Remote GitHub Actions Status |
|---|---|---|
| `security-gate` + `19/19` suite | **EXECUTED & PASSED** (`--skip-git`) | **PENDING PUSH** (re-run on `git push` required) |
| `validate-localization.mjs` | **EXECUTED & PASSED** (`0` errors) | **PENDING PUSH** |
| `:app:testDebugUnitTest` (`98/98`) | **EXECUTED & PASSED** | **PENDING PUSH** |
| `:app:lintDebug` (`0` errors) | **EXECUTED & PASSED** | **PENDING PUSH** |
| `:app:assembleDebug` + `:app:minifyReleaseWithR8` | **EXECUTED & PASSED** | **PENDING PUSH** |
| `verify-release-signing.sh` (`androiddebugkey`) | **EXECUTED & PASSED** (`DEBUG_SIGNING_VERIFIED`) | **PENDING PUSH & OWNER KEYSTORE** |

**Certification Rule**: Remote GitHub Actions execution logs are NOT fabricated here because this environment has no `.git` remote credentials; CI workflows are validated locally and ready for owner `git push` trigger.
