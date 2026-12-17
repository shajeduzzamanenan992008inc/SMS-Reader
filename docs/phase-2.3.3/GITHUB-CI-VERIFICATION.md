# GitHub Actions CI & Release Workflow Verification (Phase 2.3.3)

**Remote CI Execution Status:** **`GITHUB_CI_NOT_VERIFIED`**  
**Reason:** This AI Studio build workspace does not contain a `.git` repository (`git status` fails with `fatal: not a git repository`), has no `gh` CLI installed (`which gh` unavailable), and has no authenticated GitHub API access to fetch live workflow run logs or statuses.

---

## 1. Static Workflow Inspection Summary

### A. `.github/workflows/android-ci.yml` (`Android CI`)
- **Triggers:** `push` / `pull_request` on `main`, plus `workflow_dispatch`.
- **Toolchain Alignment:** Sets up JDK 21 (required by Robolectric SDK 36 JARs), Node.js 20, Android SDK, and validates the Gradle Wrapper JAR (`gradle/actions/wrapper-validation@v4`).
- **Security & Policy Gates:** Runs `./scripts/security-gate.sh --require-git`, `scripts/test-security-gate.mjs`, pinned `firebase-tools@15.35.0` live RTDB emulator suite (`run-firebase-emulator-ci.sh`), `validate-supabase-migrations.mjs`, real PostgreSQL PGlite integration tests (`test-supabase-pglite.mjs`), and `test-verify-release-signing.mjs`.
- **Android Build & Verify:** Runs `./gradlew :app:testDebugUnitTest`, `:app:lintDebug`, `:app:assembleDebug`, `:app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8`, and `./scripts/verify-release-signing.sh --allow-debug`.
- **Gap vs Local Checks:** Note `android-ci.yml` does not explicitly run `node scripts/validate-localization.mjs` as a standalone step (localization parity is covered inside `testDebugUnitTest` via `ThirtyLanguageLocalizationTest`, and can be added explicitly in CI later if desired).

### B. `.github/workflows/android-release.yml` (`Android Signed Release Build`)
- **Triggers:** `workflow_dispatch` and `v*` tags.
- **Required GitHub Secrets (Fail-Closed Guard):**
  - `ANDROID_UPLOAD_KEYSTORE_BASE64`
  - `ANDROID_UPLOAD_STORE_PASSWORD`
  - `ANDROID_UPLOAD_KEY_ALIAS`
  - `ANDROID_UPLOAD_KEY_PASSWORD`
- **Security & Artifact Signing Verification:** Validates secrets non-empty before building, runs static security/rules/migration checks, runs `testDebugUnitTest`, compiles signed `:app:assembleRelease :app:bundleRelease`, runs `verify-release-signing.sh` (rejecting debug certs or missing mappings), uploads `release-checksums.sha256`, and shreds the temporary keystore in `if: always()`.

---

## 2. How to Verify on GitHub After Pushing

1. Commit and push Phase 2.3.2 / Phase 2.3.3 changes to a feature branch / `main`.
2. Inspect `Actions -> Android CI` on GitHub (`gh run list --workflow=android-ci.yml`) and confirm all steps including `Run Firebase Emulator Suite` and `Run Real PostgreSQL (PGlite) Tests` succeed.
3. For release builds, configure the 4 upload keystore secrets in GitHub Settings and trigger `Android Signed Release Build` manually or via a `v*` tag.
