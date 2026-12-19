# Release Signing Secrets

The Android release workflow (`android-release.yml`) requires 4 GitHub Actions secrets to be set on the repository.

## Required Secrets

| Secret Name | Description |
|---|---|
| `ANDROID_UPLOAD_KEYSTORE_BASE64` | Base64-encoded upload keystore (`.jks` or `.p12`) |
| `ANDROID_UPLOAD_STORE_PASSWORD` | Keystore store password |
| `ANDROID_UPLOAD_KEY_ALIAS` | Key alias inside the keystore |
| `ANDROID_UPLOAD_KEY_PASSWORD` | Key password |

## How to Set Them

1. Go to the repository on GitHub.
2. Click **Settings** → **Secrets and variables** → **Actions**.
3. Click **New repository secret**.
4. Add each secret with the name and value shown above.
5. Re-run the `Android Signed Release Build` workflow.

## How to Generate the Keystore

```bash
keytool -genkeypair -v \
  -keystore upload-keystore.jks \
  -storetype JKS \
  -keyalg RSA -keysize 2048 \
  -validity 10000 \
  -alias upload \
  -dname "CN=NexOra, O=NexOra, C=US"
```

Then base64-encode it:

```bash
base64 -w 0 upload-keystore.jks > upload-keystore.b64
```

Copy the contents of `upload-keystore.b64` into the `ANDROID_UPLOAD_KEYSTORE_BASE64` secret.
