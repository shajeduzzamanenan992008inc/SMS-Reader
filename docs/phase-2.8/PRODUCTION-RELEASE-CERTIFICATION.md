# Production Release Certification — NexOra-SMS-Reader

**Package:** `com.omega.nexora` (`versionCode = 2`, `versionName = "1.1"`, `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`)

---

## 1. Local Build & Minification Verification
- **Debug APK**: `app/build/outputs/apk/debug/app-debug.apk` (`8.2 MB`) verified with `apksigner` (`v2` scheme, `androiddebugkey` SHA-256 `9cfc36296715526a6c0fda83091b28db180c9eb257c5094edf3a0322a7038653`) and `aapt2` metadata (`versionCode='2'`, `versionName='1.1'`).
- **Release Java & R8 Minification**: `:app:compileReleaseJavaWithJavac` and `:app:minifyReleaseWithR8` succeeded cleanly, emitting non-empty `app/build/outputs/mapping/release/mapping.txt` (`12 MB`).
- **Signing Gate Script**: `scripts/verify-release-signing.sh` + `17 / 17` Node test harness checks passed.

---

## 2. Production Signing Blockers (Intentional Fail-Closed Protection)
1. **`Brand.CERT` Unpinned (`""`)**: Release builds intentionally fail closed (`RELEASE_CERTIFICATE_NOT_CONFIGURED`) until the owner sets the true SHA-256 certificate digest of the release upload keystore inside `Brand.java`.
2. **Release Signing Config Secrets**: `app/build.gradle` does not ship embedded keystore files or passwords. Production APK/AAB signing requires injecting the owner keystore & passwords via CI secrets or build flags per Play App Signing requirements.
3. **`NexOra-Database-key-Gen` Upstream Optional Patch**: Backend `/api/v1/reader/activate` omits optional `reader_name` column (documented in `OWNER-ACTION-CHECKLIST.md`; never modified in read-only ref repo).
