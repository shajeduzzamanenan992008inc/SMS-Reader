# File and Folder Rename Report

## Renamed Directories

| Before | After |
| --- | --- |
| `app/src/main/java/com/ishan/` | removed (empty) |
| `app/src/main/java/com/ishan/sms/` | `app/src/main/java/com/omega/nexora/` |

No other legacy-specific source or resource directories existed. Android-required names (`res`, `drawable`, `layout`, `mipmap-*`, `values`, `values-v31`, `color`, `menu`) and Gradle-required filenames were kept.

## Renamed Resources / Files

No resource file contained a legacy product name. Files with legacy identity content were edited in place, not renamed, to avoid breaking resource references:

- `app/src/main/res/values/themes.xml` — style `Theme.LegacySmsReader` renamed to `Theme.NexOra`; manifest reference updated.
- `app/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png` and `ic_launcher_round.png` — regenerated with NexOra dark cosmic / cyan identity at 48, 72, 96, 144 and 192 px.
- `app/src/main/res/drawable/ic_logo.xml`, `ic_logo_fg.xml`, `bg_hero.xml` — recolored to dark cosmic and cyan/blue.
- All XML headers updated to `NexOra-SMS-Reader • com.omega.nexora • © Shajeduzzaman Enan`.
- Layout hardcoded accent colors updated: `#007AFF` → `#22D3EE`, `#8E8E93` → `#8AA0C0`, `#FF3B30` → `#FB7185`.
- `app/src/main/res/layout/dialog_project.xml` sample hint `legacy sample project` replaced by `আমার দোকান`.

## New Files

- `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` (Gradle 9.3.1 wrapper)
- `app/src/test/java/com/omega/nexora/IdentityMigrationTest.java`
- `docs/identity-migration/` (8 reports)

## Unchanged Protected Names

- `sms_store.json` local history file
- Firebase paths `readers/{key}/active`, `readers/{key}/lastSeen`, `sms_inbox/{trx}`, `used`, `usedBy`
- Upload JSON keys `method`, `amount`, `sender`, `time`, `receivedAt`, `used`, `trx`
- `supabase/migrations/*.sql` filenames and SQL identifiers (`nexora_projects`, `nexora_project_members`, `nexora_payments`, `nexora_reader_installations`, functions and triggers)
- Reader Key format (`NX-XXXXX-...` hint preserved)

## Untracked-File Audit

`git status --short` shows 13 untracked top-level entries because the repository has no initial commit. No `.git` reset, clean, commit or push was performed. `app/build/`, `build/`, `.gradle/` remain untracked build outputs ignored by `.gitignore`.
