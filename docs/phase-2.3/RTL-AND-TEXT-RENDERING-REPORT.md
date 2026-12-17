# Phase 2.3 — RTL & Text Rendering Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  

---

## 1. RTL Locales Supported

Four RTL locales are explicitly supported and registered in `LocaleManager.RTL_LANGUAGES` and `locales_config.xml`:
- `ar` — العربية (Arabic)
- `ur` — اردو (Urdu)
- `fa` — فارسی (Persian)
- `ps` — پښتو (Pashto)

`LocaleManager.applyLocaleToContext()` calls `config.setLayoutDirection(effective)`, which is reflected across `MainActivity`, dialogs, `RecyclerView` rows, and custom views (`View.LAYOUT_DIRECTION_RTL`).

---

## 2. Layout, Mirroring & Bidi Isolation Details

| Component | RTL / Text Handling | Status |
|---|---|---|
| **`AndroidManifest.xml`** | `android:supportsRtl="true"` declared on `<application>` | Verified |
| **`drawable/ic_chevron.xml`** | `android:autoMirrored="true"` automatically flips directional chevrons in RTL | Verified |
| **`page_settings.xml`** | All setting action `TextView` rows use `android:gravity="start|center_vertical"` and `paddingStart`/`paddingEnd`/`marginStart`/`marginEnd` (fixed 4 Lint `RtlCompat` warnings) | Verified (Lint 0 `RtlCompat` issues) |
| **`BarChartView.java`** | Checks `getLayoutDirection() == LAYOUT_DIRECTION_RTL` to mirror the 7-day bar progression (`drawIndex = rtl ? (n - 1 - i) : i`) and renders counts with `Ui.count(ctx, values[i])` | Verified in source & test |
| **`dialog_project.xml`** | Technical URL (`etPUrl`) and Reader Key (`etPKey`) force `android:textDirection="ltr"` with `android:textAlignment="viewStart"` while preserving RTL hints and error messages (`tvPMsg`) | Verified in Robolectric across `ar`, `ur`, `fa`, `ps` |
| **`Ui.ltr(Context, String)`** | Wraps inherently LTR tokens (`TrxID`, masked URL hostnames, `SIM x`, formatted currency amounts, timestamps) with Unicode LRI (`\u2066`) and PDI (`\u2069`) when `LocaleManager.isRtl(ctx)` is true | Verified in `MainActivity`, `SmsAdapter`, `Project.maskedEndpoint` |
| **`Project.maskedEndpoint(Context)`** | Wraps ASCII masked hosts (`***`, `xx***domain`) in `Ui.ltr(ctx, ...)` while leaving localized fallback labels (`project_endpoint_reauth`, `project_endpoint_encrypted`) unwrapped | Verified in `ThirtyLanguageLocalizationTest` |

---

## 3. Text Expansion & Height Safety

- Converted fixed-height action rows/buttons and inputs in `layout_login.xml`, `page_settings.xml`, `page_sms.xml`, and `dialog_project.xml` to `android:layout_height="wrap_content"` with `android:minHeight` (`48dp`–`56dp`) so long European/South-Asian strings (e.g., German, Russian, Tamil, Sinhala) wrap gracefully without vertical clipping.

---

## 4. Honest Visual Rendering Caveat

Live pixel rendering (Noto font glyph shaping for Burmese/Sinhala/Pashto/Tamil/Thai/Arabic, multi-line wrapping on small phones, and screenshot visual inspection on an Android emulator or physical device) is **`NOT VERIFIED`** in this container because no ADB or emulator display access exists. See `VISUAL-QA-REPORT.md`.
