# Phase 2.3 — Runtime Language Switching Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  

---

## 1. End-to-End Runtime Flow

1. **First Launch Detection (`LocaleManager.java` & `Prefs.java`):**
   - Stored selection defaults to `"system"` (`LocaleManager.TAG_SYSTEM`).
   - `LocaleManager.resolveEffectiveLocale()` reads `Resources.getSystem().getConfiguration().getLocales()`, matches against the 30 supported languages (`matchLocaleToSupportedTag()`), normalizes `id`/`in` and `zh-Hans`/`zh-Hant` scripts, and falls back to `Locale.ENGLISH` (`en`) when the device language is outside the 30 supported languages.
2. **Searchable In-App Picker (`MainActivity.showLanguageDialog()`):**
   - Displays `System Default (<Active Native Name>)` plus all 30 languages (`Native Name (English Name)`), for 31 selectable items.
   - Real-time `TextWatcher` filters across native script, English name, and BCP-47 tag (verified in Robolectric by filtering `"Arabic"` -> 1 match `"العربية (Arabic)"`).
   - Selecting a new language calls `LocaleManager.setLanguageAndApply(MainActivity.this, chosen)` which persists to `Prefs`, invokes `AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(...))`, triggers `KeepAliveService.start()` if active, shows the translated confirmation toast (`R.string.toast_language_updated`) in the **newly selected** locale, and calls `recreate()`.
3. **Activity Attachment & Tab Preservation:**
   - `MainActivity.attachBaseContext()` wraps the base context with `LocaleManager.wrap(newBase)` so inflated layouts, `BarChartView`, `RingView`, `BottomNavigationView`, and `SmsAdapter` receive the active locale configuration and layout direction immediately.
   - `onSaveInstanceState` / `STATE_PAGE` restores the selected tab (`pageSettings` = tab 2) across `recreate()`.
4. **Background Service & Device Configuration Sync (`KeepAliveService.java`):**
   - `createChannel()` and `buildNotification()` call `LocaleManager.wrap(this)` so channel label and ongoing notification title/body match the active language.
   - `KeepAliveService.onConfigurationChanged(Configuration)` rebuilds the notification channel and calls `NotificationManager.notify(NOTIF_ID, buildNotification())` when the system configuration changes (e.g., device language switched from Settings while the service is running).
5. **Data Safety During Switch:**
   - `setLanguageAndApply()` updates only language preference and `AppCompatDelegate`; Keystore-encrypted projects (`Projects`), encrypted SMS records (`Store`), and permission states are completely untouched.

---

## 2. Automated Verification Coverage

- `ThirtyLanguageLocalizationTest.handlesVariantAliasesChineseScriptsIndonesianAndUnsupportedDeviceFallback` — PASS
- `ThirtyLanguageLocalizationTest.searchableLanguagePickerFiltersAndSwitchesAndUpdatesKeepAliveNotification` — PASS
- `ThirtyLanguageLocalizationTest.keepAliveServiceRefreshesNotificationOnConfigurationChange` — PASS
- `MultilingualAndLocaleRobolectricTest` (4 tests covering first-launch detection, fallback, persistence across recreate, and data preservation) — PASS
