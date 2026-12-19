# Release Signing Secrets

The Android release workflow (`.github/workflows/android-release.yml`) supports two modes when run manually from GitHub Actions:

| `build_mode` | Purpose | Signing Secrets Required? | Creates Draft Release? | Artifact Name |
|---|---|---|---|---|
| `signed_release` *(default; forced on `v*` tags)* | Production signed APK + AAB (R8 shrunk) | **Yes (all 4 below)** | Yes (on `v*` tags) | `nexora-release-candidate` |
| `test_apk` | Installable debug-signed APK for device testing | **No** | Never | `nexora-test-apk` |

## Required Secrets (for `signed_release`)

| Secret Name | Description |
|---|---|
| `ANDROID_UPLOAD_KEYSTORE_BASE64` | Base64-encoded upload keystore (`.jks` or `.p12`; line breaks are stripped automatically during CI decode) |
| `ANDROID_UPLOAD_STORE_PASSWORD` | Keystore store password |
| `ANDROID_UPLOAD_KEY_ALIAS` | Key alias inside the keystore |
| `ANDROID_UPLOAD_KEY_PASSWORD` | Key password |

## How to Generate the Keystore & Set Secrets

```bash
keytool -genkeypair -v \
  -keystore upload-keystore.jks \
  -storetype JKS \
  -keyalg RSA -keysize 2048 \
  -validity 10000 \
  -alias upload \
  -dname "CN=NexOra, O=NexOra, C=US"
```

Extract the SHA-256 certificate fingerprint (needed for runtime pinning below):

```bash
keytool -list -v -keystore upload-keystore.jks -alias upload
```

Base64-encode the keystore:

```bash
base64 -w 0 upload-keystore.jks > upload-keystore.b64
```

Then in GitHub:

1. Go to **Settings** → **Secrets and variables** → **Actions**.
2. Click **New repository secret**.
3. Add all four secrets (`ANDROID_UPLOAD_KEYSTORE_BASE64`, `ANDROID_UPLOAD_STORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS`, `ANDROID_UPLOAD_KEY_PASSWORD`).
4. Before distributing a signed release APK, copy the lowercase hex SHA-256 fingerprint (no colons) into `CERT` inside `app/src/main/java/com/omega/nexora/Brand.java`, commit, and push. Release builds intentionally fail closed at runtime while `Brand.CERT` is empty.
5. Re-run **Android Signed Release Build** with `build_mode: signed_release` (or push a `v*` tag).

## Quick Testing Without Secrets

1. Open **Actions** → **Android Signed Release Build** → **Run workflow**.
2. Select `build_mode: test_apk` and click **Run workflow**.
3. Download the `nexora-test-apk` artifact containing `app-debug.apk` (debug-signed for testing only, not for Play Store).
