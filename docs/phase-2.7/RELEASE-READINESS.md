# Release Readiness & Signing Audit — Phase 2.7

**Status:** `RELEASE_SIGNING_NOT_CONFIGURED` (Debug & Unsigned R8 Minified Release verified; Production Release APK/AAB signing blocked on external keystore provisioning)

---

## 1. Verified Release Build Capabilities

- **ProGuard / R8 Minification:** `:app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8` **PASSED** cleanly and produced non-empty `app/build/outputs/mapping/release/mapping.txt`.
- **Debug Artifact Verification:** `app/build/outputs/apk/debug/app-debug.apk` (`com.omega.nexora`, `versionCode=2`, `versionName=1.1`, `minSdk=24`, `targetSdk=36`) passed `scripts/verify-release-signing.sh --allow-debug`.
- **Release Signing Fail-Closed Guard (`app/build.gradle`):** Requests for `assembleRelease` or `bundleRelease` throw `RELEASE_SIGNING_NOT_CONFIGURED` unless `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` are supplied.
- **Certificate Integrity Policy (`Brand.java`):**
  - `Brand.CERT` is currently `""` (empty).
  - Non-debuggable release builds fail closed with `RELEASE_CERTIFICATE_NOT_CONFIGURED` (`BrandPolicyTest` verified), preventing unsigned or debug-signed APKs (`DEBUG_CERTIFICATE_ON_RELEASE`) from masquerading as official releases.

---

## 2. Owner Steps Before Store / Production Distribution

1. Generate or locate the production release/upload keystore (`*.jks`) outside source control.
2. Compute the lowercase SHA-256 certificate fingerprint (no colons) and set `Brand.CERT` in `app/src/main/java/com/omega/nexora/Brand.java`.
3. Configure GitHub Actions repository secrets (`NEXORA_RELEASE_KEYSTORE_BASE64`, `NEXORA_RELEASE_KEYSTORE_PASSWORD`, `NEXORA_RELEASE_KEY_ALIAS`, `NEXORA_RELEASE_KEY_PASSWORD`, `NEXORA_RELEASE_CERT_SHA256`).
4. Trigger `.github/workflows/android-release.yml` to build, sign, and verify both APK and AAB with `scripts/verify-release-signing.sh`.
