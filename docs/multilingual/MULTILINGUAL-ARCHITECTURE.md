# Multilingual Architecture — NexOra-SMS-Reader

**Package:** `com.omega.nexora`
**Official App Name:** `NexOra-SMS-Reader`
**Architecture Summary:** Native Android XML resource localization + `LocaleManager` + persistent `Prefs` + `AppCompatDelegate` locale sync + RTL-ready layouts.

## 1. Supported & Planned Languages
- **Fully Implemented Languages (Selectable Now):**
  - **Bengali (`bn-BD`)** — `app/src/main/res/values-bn/strings.xml` (`170` translatable keys). Default on first launch.
  - **English (`en`)** — `app/src/main/res/values/strings.xml` (universal fallback, `174` total entries including `4` `translatable="false"` identifiers) and `app/src/main/res/values-en/strings.xml` (`171` entries).
- **Future-Ready Language Slots (Declared in `LocaleManager.plannedFutureLanguageTags()` — Not Implemented Yet):**
  - `hi` (Hindi), `ar` (Arabic), `ur` (Urdu), `zh` (Chinese), `fr` (French), `es` (Spanish).
  - None of these planned languages appear in `res/xml/locales_config.xml` or the Settings language picker until full reviewed translations are added.
  - Any unimplemented or partial future language cleanly falls back to `res/values/strings.xml` (English).

## 2. Core Components
- **`LocaleManager.java`:**
  - `getStoredSelection(Context)`: reads `Prefs.languageTag(context)`, defaulting to `"bn-BD"` on fresh install, or `"system"` when Android system locale is explicitly chosen.
  - `resolveEffectiveLocale(Context)`: maps `"bn-BD"` -> `Locale("bn", "BD")`, `"en"` -> `Locale.ENGLISH`, and `"system"` -> checks `Resources.getSystem().getConfiguration().getLocales()`, mapping `"bn"` -> `bn-BD`, preserving RTL system tags (`ar`, `ur`, `fa`, `he`) for layout direction while falling back to English strings until translations exist, and falling back to `Locale.ENGLISH` for all other locales.
  - `wrap(Context)`: called inside `MainActivity.attachBaseContext`, `KeepAliveService` notification builders, and `Sync.flushLocked` / `Sync.errorText` so UI, dialogs, toasts, foreground notifications, and sync status messages always honor the active user language.
  - `setLanguageAndApply(Context, String)`: synchronously commits (`SharedPreferences.Editor.commit()`) the language preference so immediate `Activity.recreate()` always reads the new locale, then updates `AppCompatDelegate.setApplicationLocales`.
- **`AndroidManifest.xml` & `res/xml/locales_config.xml`:**
  - `android:label="@string/app_name"`
  - `android:localeConfig="@xml/locales_config"` (declares `bn-BD` and `en`)
  - `android:supportsRtl="true"`
- **Non-Translatable Security & Protocol Identifiers Preserved:**
  - Official app name (`NexOra-SMS-Reader`), `Brand.CODE_RELEASE_CERT_MISSING` (`RELEASE_CERTIFICATE_NOT_CONFIGURED`), `BackendAuthorization.CODE_BLOCKED` (`SYNC_AUTHORIZATION_BLOCKED`), `BackendAuthorization.CODE_REAUTH_REQUIRED` (`REAUTH_REQUIRED`), `"CREDIT"`, provider IDs (`bkash`, `nagad`, `rocket`), TrxIDs, database keys, and Reader Key formatting remain strictly invariant.
