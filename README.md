# NexOra-SMS-Reader

**NexOra-SMS-Reader** (`com.omega.nexora`) is an Android SMS reader application for bKash, Nagad and Rocket payment SMS. It stores matched payment SMS locally, parses the transaction details, and syncs them to Firebase Realtime Database projects through a Reader Key.

- **Product:** NexOra
- **Application name:** NexOra-SMS-Reader
- **Application ID / Namespace:** `com.omega.nexora`
- **Founder & Builder:** Shajeduzzaman Enan
- **Design identity:** OMEGA Future Experience — dark cosmic surfaces, cyan and blue accents
- **Version:** `1.0` (`versionCode = 1`, `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36`)
- **Language:** Java 17 (Android Views, Material 3)
- **Toolchain:** Gradle `9.3.1` wrapper, Android Gradle Plugin `9.1.1`, JDK 21

---

## Core Behavior

1. **SMS intake (`SmsReceiver.java`, `SmsInbox.java`)**
   - Receives `SMS_RECEIVED` broadcasts with `android.permission.BROADCAST_SMS`.
   - `SmsInbox` reads the system inbox as a safety net for phones that drop background broadcasts. Only supported senders are stored.
2. **Parser (`SmsParser.java`)**
   - Recognizes bKash, Nagad and Rocket senders by address.
   - Parses incoming payment SMS only: `TrxID`, amount and sender number.
   - Normalizes Bengali digits, non-breaking spaces and zero-width characters.
3. **Local encrypted-at-rest storage (`Store.java`, `Prefs.java`, `Projects.java`)**
   - Payment history is kept in the private app file `sms_store.json`.
   - Projects and settings are kept in private `SharedPreferences` (`nexora_sms`).
   - Documents and UI show only parsed payment fields; OTP and promo SMS are ignored.
4. **Project routing and sync (`Sync.java`, `Api.java`, `Project.java`)**
   - Each project has one Firebase Realtime Database URL, one Reader Key, an optional SIM filter and optional method filter.
   - Uploads use conditional `PUT` on `sms_inbox/{trx}.json` with `If-Match: null_etag`.
   - Duplicate payments are blocked across projects when `used` becomes true.
   - Reader activation is checked through `readers/{key}/active.json` before uploads.
5. **Brand integrity (`Brand.java`, `BrandFooterView.java`)**
   - The credit line is encrypted with AES-256-CBC. The key is derived from the application package name and a fixed salt, and the decrypted text is verified against a SHA-256 digest.
   - Optional certificate pinning is available through `Brand.CERT`. A re-signed package fails the integrity check.
6. **Background keep-alive (`KeepAliveService.java`, `BootReceiver.java`)**
   - Optional foreground service monitors the SMS content observer and flushes pending payments. Notification channel id: `nexora_sms`.

---

## External Contracts (Do Not Rename)

These identifiers are part of the Firebase / backend contract and must stay stable:

- Firebase paths: `readers/{key}/active`, `readers/{key}/lastSeen`, `sms_inbox/{trx}`, `sms_inbox/{trx}/used`, `sms_inbox/{trx}/usedBy`.
- Uploaded JSON keys: `method`, `amount`, `sender`, `time`, `receivedAt`, `used`, `trx`.
- Reader Key format and validation (`readers/{key}/active`).
- Local data file name `sms_store.json`.
- Firestore/Supabase migration names and SQL function names in `supabase/migrations/`.

---

## Project Layout

```
app/src/main/java/com/omega/nexora/   Java sources (package com.omega.nexora)
app/src/main/res/                     layouts, drawables, mipmaps, values
app/src/test/java/com/omega/nexora/   JVM unit tests
firebase/                             RTDB rules and owner bootstrap script
supabase/migrations/                  SQL schema, RLS and hardening migrations
scripts/                              security, signing and backend validation scripts
docs/identity-migration/              identity migration reports and audits
```

---

## Build & Verification

The repository has the Gradle `9.3.1` wrapper. You need JDK 21 and an Android SDK with platform 36 and build-tools 36.x.

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk-21

./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain
./gradlew :app:lintDebug --no-daemon --max-workers=1 --console=plain
./gradlew :app:assembleDebug --no-daemon --max-workers=1 --console=plain
./gradlew :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 --no-daemon --max-workers=1 --console=plain
```

The debug APK has package `com.omega.nexora`. Release signing configuration is not present in this repository snapshot; add your own protected `signingConfigs.release` with your upload keystore. Never commit keystores, passwords or `.env` files.

---

## Security Notes

- `android:allowBackup="false"` and `android:usesCleartextTraffic="false"` are set in the manifest.
- No raw SMS body is sent to Firebase. Only parsed payment fields are uploaded.
- Reader Keys and backend credentials must never be committed.
- Do not commit or modify `Reference/` or the separate `NexOra-Database-key-Gen` project.
- Historical CI scripts under `scripts/` were written for a different, larger Kotlin/Compose tree. See `docs/identity-migration/LEGACY-REFERENCE-AUDIT.md` for the current status.
