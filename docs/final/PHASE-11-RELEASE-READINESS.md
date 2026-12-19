# NexOra-SMS-Reader — Phase 11: Release Readiness Report

**Date:** 2026-12-19  
**Remote `main` HEAD SHA:** `2e413a10bf54ae258476f4d68e5417b1c6176d91`  
**Signed Release Readiness Score:** **40% — BLOCKED (OWNER SIGNING MATERIAL & `Brand.CERT` REQUIRED)**

---

## 1. Build & Signing Configuration Audit (Source-Verified)

| Item | Verified Source State | Location |
| --- | --- | --- |
| Package / App ID | `com.omega.nexora` | `app/build.gradle:7,11` |
| Version | `versionName = "1.2"`, `versionCode = 3` (matches `about_text`) | `app/build.gradle:14-15`, `app/src/main/res/values/strings.xml:134` |
| SDK levels | `minSdk 24`, `compileSdk 36`, `targetSdk 36` | `app/build.gradle:8,12-13` |
| AGP / Gradle Wrapper | AGP `9.5.3` / Gradle `9.9.4` | `build.gradle:3`, `gradle/wrapper/gradle-wrapper.properties:3` |
| `signingConfigs.release` | Defined; reads `KEYSTORE_PATH`/`NEXORA_RELEASE_KEYSTORE`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` | `app/build.gradle:41-52` |
| Fail-closed release task guard | Throws `RELEASE_SIGNING_NOT_CONFIGURED` if any env var or keystore file is missing | `app/build.gradle:73-95` |
| Release R8 shrinking | `minifyEnabled true`, `shrinkResources true` | `app/build.gradle:60-61` |
| `Brand.CERT` certificate pin | **EMPTY (`""`)** — release builds fail closed at runtime until configured | `app/src/main/java/com/omega/nexora/Brand.java:73-86` |
| Release workflow modes | `signed_release` (default; forced on `v*` tags) & `test_apk` (manual debug-signed) | `.github/workflows/android-release.yml:6-15,60-110` |
| README alignment | Stale `1.1`/`9.1.1`/`9.3.1`/`private`/missing `signingConfigs.release`/old secret names corrected in Phase 11 | `README.md` |

---

## 2. Signing Verification Evidence (Phase 11 Executed)

- **Verifier regression suite:** `node --test scripts/test-verify-release-signing.mjs` → exit `0` (**17/17 passed**, `0` failed; covers matching/mismatched APK & AAB, missing keystore/alias/password, missing R8 mapping, debug cert rejection without `--allow-debug`, unsigned APK, debuggable APK rejection, bundled `.env`/`.keystore` detection).
- **Debug APK signature check:** `bash scripts/verify-release-signing.sh --apk app/build/outputs/apk/debug/app-debug.apk --allow-debug` → exit `0`, **`DEBUG_SIGNING_VERIFIED`**, APK Signature Scheme v2 = `true`, signer `CN=Android Debug, O=Android, C=US`, cert SHA-256 `9cfc36296715526a6c0fda83091b28db180c9eb257c5094edf3a0322a7038653`, `versionCode='3'`, `versionName='1.2'`, `minSdkVersion='24'`, `targetSdkVersion='36'`.
- **Debug APK SHA-256:** `74193e1994cbd4f4ebb178a47b1d075ec15389fd0a55b6d016e7230ed36b379f`.
- **Signed production release APK/AAB:** **NOT BUILT** — no production keystore exists in this environment or on GitHub Actions (zero keys fabricated).

---

## 3. GitHub Actions Release Evidence (Read-Only API)

| Run | Commit | Conclusion | Root Cause |
| --- | --- | --- | --- |
| `Android Signed Release Build #5` (`id=50505171727`) | `546ade1` | `failure` | `Validate release signing secrets exist` |
| `Android Signed Release Build #4` (`id=50501339097`) | `771a8e5` | `failure` | `Validate release signing secrets exist` |
| `Android CI #52` (`id=50514249894`) | `2e413a1` | `failure` | Security gate failed on tracked `public/assets/aistudio/` scratch file (fixed locally in Phase 11; unsigned release R8 job **SUCCESS**). |

---

## 4. Required Owner Actions Before Production Release
1. Generate the real production upload keystore offline (never commit it) and follow `docs/RELEASE-SIGNING-SECRETS.md`.
2. Configure all four GitHub Actions repository secrets:
   - `ANDROID_UPLOAD_KEYSTORE_BASE64`
   - `ANDROID_UPLOAD_STORE_PASSWORD`
   - `ANDROID_UPLOAD_KEY_ALIAS`
   - `ANDROID_UPLOAD_KEY_PASSWORD`
3. Copy the lowercase hex SHA-256 certificate fingerprint (no colons) into `Brand.CERT` (`app/src/main/java/com/omega/nexora/Brand.java:73`).
4. Close all P0 Firebase security & Reader Key revocation blockers listed in `docs/final/PHASE-11-SECURITY-VERIFICATION.md`.
5. Run **Android CI** (confirm 4/4 green after `git rm`), **Android Virtual Device E2E**, and **Android Signed Release Build** (`build_mode: signed_release` or `v*` tag).
6. For immediate secret-free testing, run **Android Signed Release Build** manually with `build_mode: test_apk` (`nexora-test-apk` artifact, debug-signed, not for Play Store).
