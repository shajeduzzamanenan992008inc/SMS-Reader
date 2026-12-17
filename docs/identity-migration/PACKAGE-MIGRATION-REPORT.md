# Package Migration Report

## Target

- Namespace: `com.omega.nexora`
- Application ID: `com.omega.nexora`

## Changes

- `app/build.gradle`: `namespace 'com.omega.nexora'`, `applicationId "com.omega.nexora"`.
- Source directory moved: `app/src/main/java/com/ishan/sms/` → `app/src/main/java/com/omega/nexora/`.
- All 23 production Java files declare `package com.omega.nexora;`:
  `Api`, `BarChartView`, `BootReceiver`, `Brand`, `BrandFooterView`, `HttpError`, `KeepAliveService`, `KeyDisabled`, `MainActivity`, `Prefs`, `Project`, `Projects`, `RingView`, `SimSlot`, `Sms`, `SmsAdapter`, `SmsInbox`, `SmsParser`, `SmsReceiver`, `Store`, `Sync`, `SyncResult`, `Ui`.
- `AndroidManifest.xml` has no explicit package attribute; relative component names (`.MainActivity`, `.SmsReceiver`, `.BootReceiver`, `.KeepAliveService`) resolve against the Gradle namespace `com.omega.nexora`.
- Custom view references updated in layouts: `com.omega.nexora.BrandFooterView`, `com.omega.nexora.RingView`, `com.omega.nexora.BarChartView`.
- Test file: `app/src/test/java/com/omega/nexora/IdentityMigrationTest.java` in package `com.omega.nexora`.

## Compatibility Work

- `Brand.java` derives its AES key from `context.getPackageName() + SALT`. The package name change broke decryption of the old encrypted credit. The credit line was re-encrypted for `com.omega.nexora` with a new salt (`NEXORA::SMS::READER::v1`) and new credit (`Powered by Shajeduzzaman Enan`), keeping the SHA-256 verification and optional certificate pinning intact.
- Internal `SharedPreferences` file renamed `ishan_sms` → `nexora_sms`; notification channel id renamed `ishan_sms` → `nexora_sms`. Because the application ID changed, the new app is a separate install and cannot read the old package's private storage anyway.

## Verification

- `aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk` returned `package: name='com.omega.nexora' versionCode='1' versionName='1.0' compileSdkVersion='36' targetSdkVersion='36'`.
- Merged manifest contains `package="com.omega.nexora"`.
- Launchable activity: `com.omega.nexora.MainActivity`.
- R8 mapping contains 832 `com.omega.nexora` entries and 0 `com.ishan` entries.
- Package consistency command: 23 files with `package com.omega.nexora;` / 23 Java source files.
