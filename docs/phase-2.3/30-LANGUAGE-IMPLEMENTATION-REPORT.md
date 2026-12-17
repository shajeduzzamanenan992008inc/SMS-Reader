# Phase 2.3 — 30-Language Implementation Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Phase:** 2.3 (30-Language Globalization & End-to-End Localization)  
**Date:** 2026-12-17  

---

## 1. Executive Summary

NexOra-SMS-Reader has been expanded from a 2-language baseline (`bn-BD`, `en`) to a full 30-language Android application covering all required UI screens, dialogs, menus, foreground service notifications, dynamic counters/plurals, RTL layouts, and locale-aware formatting while preserving every Phase 2.2 security and single-project isolation invariant.

- **Supported Locales Implemented:** 30/30 (`bn`, `en`, `hi`, `ar`, `ur`, `es`, `fr`, `de`, `pt`, `ru`, `zh-CN`, `zh-TW`, `ja`, `ko`, `tr`, `id`/`in`, `ms`, `th`, `vi`, `it`, `nl`, `pl`, `fa`, `ps`, `ne`, `si`, `gu`, `mr`, `ta`, `sw`) + `"system"` (device default detection with English fallback).
- **Resource Parity:** 164/164 translatable `<string>` keys and 4/4 `<plurals>` blocks across all 30 locale directories.
- **Android 13+ Registry:** `app/src/main/res/xml/locales_config.xml` declares all 30 BCP-47 tags and is linked in `app/src/main/AndroidManifest.xml` via `android:localeConfig="@xml/locales_config"`.

---

## 2. Architecture Overview

| Layer | Implementation | Key Files |
|---|---|---|
| **Locale Registry & Resolution** | 30 `LanguageOption` definitions, RTL set (`ar`, `ur`, `fa`, `ps`, `he`, `iw`), system-locale matching with `zh-CN`/`zh-TW` and `id`/`in` alias normalization, unsupported-locale fallback to `en` | `app/src/main/java/com/omega/nexora/LocaleManager.java`, `app/src/main/res/xml/locales_config.xml` |
| **Persistence** | `Prefs.languageTag()` defaults to `"system"` on first launch; persists user choice across restarts without touching project or SMS encrypted stores | `app/src/main/java/com/omega/nexora/Prefs.java` |
| **Runtime UI Wrapping & Switching** | `MainActivity.attachBaseContext()` wraps base context with `LocaleManager.wrap()`; `showLanguageDialog()` provides searchable 31-item (`System Default` + 30 languages) picker, updates `AppCompatDelegate`, refreshes `KeepAliveService`, shows localized toast, and calls `recreate()` | `app/src/main/java/com/omega/nexora/MainActivity.java` |
| **Background Service** | `KeepAliveService` wraps context via `LocaleManager.wrap(this)` in `createChannel()` and `buildNotification()`, and overrides `onConfigurationChanged()` to refresh the ongoing notification when device/app configuration updates | `app/src/main/java/com/omega/nexora/KeepAliveService.java` |
| **Dynamic Formatting & Bidi** | `Ui.count(ctx, int)`, `Ui.money(ctx, double)`, `Ui.percent(ctx, int)`, `Ui.time(ctx, long)`, `Ui.ltr(ctx, String)` plus 4 CLDR-compliant `<plurals>` blocks | `app/src/main/java/com/omega/nexora/Ui.java`, `RingView.java`, `BarChartView.java`, `SmsAdapter.java`, `Project.java`, `Sync.java` |
| **Layouts & RTL** | `android:supportsRtl="true"`, `layout_width`/`start`/`end` attributes, `ic_chevron.xml` `android:autoMirrored="true"`, `textDirection="ltr"` on `etPUrl`/`etPKey` in `dialog_project.xml`, `wrap_content` + `minHeight` >= 48dp | `app/src/main/res/layout/*.xml`, `app/src/main/res/menu/bottom_nav.xml` |

---

## 3. Indonesian & Chinese Qualifier Verification

- **Indonesian (`id` vs `values-in`):** Android's `java.util.Locale("id")` historically canonicalizes to `"in"` during Android resource lookup. `app/src/main/res/values-in/strings.xml` is used for Android resource resolution while `app/src/main/res/xml/locales_config.xml` declares BCP-47 `<locale android:name="id" />`. Robolectric verification (`ThirtyLanguageLocalizationTest.handlesVariantAliasesChineseScriptsIndonesianAndUnsupportedDeviceFallback`) confirms both `new Locale("id")` and `new Locale("in")` resolve `"Pengaturan"`.
- **Chinese Scripts (`zh-rCN` vs `zh-rTW`):** `values-zh-rCN` (Simplified, `Locale.SIMPLIFIED_CHINESE`) and `values-zh-rTW` (Traditional, `Locale.TRADITIONAL_CHINESE`) are strictly separated. `LocaleManager.matchLocaleToSupportedTag()` routes `zh-TW`, `zh-HK`, `zh-MO`, and `zh-Hant` to `"zh-TW"` and `zh-CN` / `zh-Hans` to `"zh-CN"`.

---

## 4. Security & Contract Invariants Preserved

- No changes were made to `SmsParser`, `PaymentPayload`, `BackendAuthorization`, `ReaderActivation`, `Store`, `Projects`, `IntegritySeal`, `Brand.CERT`, or `dialog_project.xml`'s 3-field layout (`etPName`, `etPUrl`, `etPKey`).
- `Sync.fmt()` retains `Locale.US` for server heartbeat timestamps, and `Ui.money(double)` retains ASCII formatting for internal search and backend contracts.
