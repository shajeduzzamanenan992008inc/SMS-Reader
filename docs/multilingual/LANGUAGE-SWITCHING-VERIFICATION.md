# Language Switching & State Preservation Report

## 1. Runtime Language Selector UX
- **Location:** `Settings` -> `Language` (`rowLanguage` / `tvLanguageValue`) in `page_settings.xml`.
- **Options Displayed (Native Names):**
  - `বাংলা (বাংলাদেশ)` (`bn-BD`)
  - `English` (`en`)
  - `ফোনের সিস্টেম ভাষা` / `System Default` (`system`)
- **Strict Honesty Rule:** Unimplemented future languages (`hi`, `ar`, `ur`, `zh`, `fr`, `es`) are excluded from the picker until complete translations exist.

## 2. Persistence & Safe Activity Recreation
- **Synchronous Persistence:** `Prefs.setLanguageTag` uses `.commit()` before `recreate()` so `MainActivity.attachBaseContext(LocaleManager.wrap(newBase))` immediately reads the updated locale on recreation.
- **Tab State Preservation:** `MainActivity` saves/restores `selectedPage` (`0`, `1`, `2`) in `onSaveInstanceState` / `onCreate`, keeping the user on the Settings tab across recreation.
- **Signature Reset on Recreate:** `lastListSig` and `lastProjSig` initialize empty on `MainActivity` creation, forcing `SmsAdapter` and project rows to re-bind strings in the newly active language.

## 3. Data & Credential Isolation During Switch
- Verified via `MultilingualAndLocaleRobolectricTest.languageSwitchRecreatesMainActivitySafelyPreservingTabAndEncryptedData`:
  - Switching `bn-BD` -> `en` -> `bn-BD` leaves `project_creds.enc` (`dbUrl`, `key`), `projects_meta_v2`, encrypted `sms_store.enc` records, `OwnershipState` (`ASSIGNED`), and `Brand` integrity 100% intact.
