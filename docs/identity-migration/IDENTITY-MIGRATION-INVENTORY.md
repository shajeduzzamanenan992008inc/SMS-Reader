# Identity Migration Inventory

Date: 2026-12-17

## Canonical Source Determination

- Repository root: `D:\FTP\SMS-Reader`
- Git state: branch `main`, no commits yet (`fatal: your current branch 'main' does not have any commits yet`). All project files are untracked. There is no committed tree to compare against and no user modifications to overwrite in Git history.
- No `SMS-Reader.zip` archive was present in the workspace root. The workspace itself was the only source tree.
- Only one Android source tree exists: `app/src/main/java/...`. No duplicate, stale or generated project trees were found (apart from Gradle build outputs under `app/build/` and `build/`, which are ignored).
- The Java/Android-Views tree under `app/` is the canonical buildable Android project.
- The README, `.github/workflows/`, and `scripts/` describe a larger Kotlin/Compose project that does not exist in this tree. They were treated as stale metadata: identity strings were updated, but functional mismatches are documented in `LEGACY-REFERENCE-AUDIT.md`.

## Legacy Identity Before Migration

| Location | Legacy value | New value |
| --- | --- | --- |
| `app/build.gradle` | `namespace 'com.ishan.sms'`, `applicationId "com.ishan.sms"` | `com.omega.nexora` |
| `app/src/main/java/com/ishan/sms/` (25 `.java` files) | `package com.ishan.sms;` | `app/src/main/java/com/omega/nexora/`, `package com.omega.nexora;` |
| `AndroidManifest.xml` | label `SMS READER`, theme `@style/Theme.LegacySmsReader`, comment `SMS READER • com.ishan.sms • © Ishan` | label `NexOra-SMS-Reader`, theme `@style/Theme.NexOra`, comment `NexOra-SMS-Reader • com.omega.nexora • © Shajeduzzaman Enan` |
| `res/values/themes.xml` | `Theme.LegacySmsReader`, light Material3 theme | `Theme.NexOra`, dark cosmic Material3 theme |
| `res/values/colors.xml`, drawables, layouts | light iOS palette, `#007AFF` accents | dark cosmic palette, cyan `#22D3EE` / blue accents |
| `Brand.java` | salt `ISHAN::SMS::READER::v1`, credit `Powered by Ishan`, encrypted with `com.ishan.sms` | salt `NEXORA::SMS::READER::v1`, credit `Powered by Shajeduzzaman Enan`, encrypted with `com.omega.nexora` |
| `Prefs.java` | SharedPreferences file `ishan_sms` | `nexora_sms` |
| `KeepAliveService.java` | channel `ishan_sms`, channel name `SMS READER`, title `SMS READER চালু আছে` | channel `nexora_sms`, name `NexOra-SMS-Reader`, title `NexOra-SMS-Reader চালু আছে` |
| `MainActivity.java` | `SMS READER` in status, about, autostart help | `NexOra-SMS-Reader` (about text adds `OMEGA Future Experience`) |
| Custom views in layouts | `com.ishan.sms.BrandFooterView`, `RingView`, `BarChartView` | `com.omega.nexora.*` |
| `settings.gradle` | `rootProject.name = "SMSREADER"` | `NexOra-SMS-Reader` |
| `build.gradle`, `app/proguard-rules.pro` | `SMS READER - Ishan` headers | NexOra headers |
| `scripts/`, `firebase/`, `supabase/` comments | `OMEGA NEXORA` | `NexOra` |
| `README.md` | Described a Kotlin/Compose tree | Rewritten for the actual Java project with NexOra identity |
| Mipmap PNGs | Old blue launcher icons | Regenerated dark cosmic icons with cyan accent |

## Preserved Official Identity

Already-correct `com.omega.nexora` references in `scripts/verify-release-signing.sh`, `scripts/test-verify-release-signing.mjs`, `scripts/filter-public-assets.mjs`, and `README.md` were kept.

## Files Changed

- `app/build.gradle`, `build.gradle`, `settings.gradle`, `app/proguard-rules.pro`
- All 25 Java files moved from `app/src/main/java/com/ishan/sms/` to `app/src/main/java/com/omega/nexora/`
- `app/src/main/AndroidManifest.xml`
- All files under `app/src/main/res/` (layouts, values, values-v31, color selectors, drawables, menu, mipmaps)
- `README.md`
- `.github/workflows/android-ci.yml`, `.github/workflows/android-release.yml` (identity and task names)
- Identity comment lines in `scripts/`, `firebase/bootstrap/provisionProjectOwner.mjs`, `supabase/migrations/*.sql`
- New: `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` (Gradle 9.3.1)
- New: `app/src/test/java/com/omega/nexora/IdentityMigrationTest.java`
- New: `docs/identity-migration/*`
