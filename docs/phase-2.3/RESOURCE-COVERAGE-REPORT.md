# Phase 2.3 — Resource Coverage Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  
**Canonical Base Resource:** `app/src/main/res/values/strings.xml` (`177` `<string>` elements = `164` translatable + `13` `translatable="false"` invariants; `4` `<plurals>` blocks)

---

## 1. Non-Translatable Invariant Keys (`values/strings.xml` only)

13 keys are intentionally marked `translatable="false"` in `app/src/main/res/values/strings.xml` and inherited cleanly across all 30 locales without duplicate override noise (eliminating Lint `Untranslatable` warnings):

`app_name`, `currency_amount_fmt`, `sync_last_summary_fmt`, `sync_project_error_fmt`, `sms_trx_fmt`, `sms_proj_assigned_fmt`, `sim_slot_fmt`, `lang_bn_native`, `lang_en_native`, `project_filter_fmt`, `sim_option_1`, `sim_option_2`, `notif_channel_name`.

---

## 2. Per-Language Resource Coverage Matrix (30 / 30)

Verified by `node scripts/validate-localization.mjs --json` and Robolectric `ThirtyLanguageLocalizationTest`:

| # | Language | Tag (`locales_config.xml`) | Resource Dir | Direction | Translatable Keys | Plurals (Items) | Missing / Identical Leaks | Placeholder Errors |
|---:|---|---|---|---|---:|---:|---:|---:|
| 1 | বাংলা | `bn` | `values-bn` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 2 | English | `en` | `values-en` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 3 | हिन्दी | `hi` | `values-hi` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 4 | العربية | `ar` | `values-ar` | RTL | 164 / 164 | 4 (24: `zero`..`other`) | 0 / 0 | 0 |
| 5 | اردو | `ur` | `values-ur` | RTL | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 6 | Español | `es` | `values-es` | LTR | 164 / 164 | 4 (12: `one`, `many`, `other`) | 0 / 0 | 0 |
| 7 | Français | `fr` | `values-fr` | LTR | 164 / 164 | 4 (12: `one`, `many`, `other`) | 0 / 0 | 0 |
| 8 | Deutsch | `de` | `values-de` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 9 | Português | `pt` | `values-pt` | LTR | 164 / 164 | 4 (12: `one`, `many`, `other`) | 0 / 0 | 0 |
| 10 | Русский | `ru` | `values-ru` | LTR | 164 / 164 | 4 (16: `one`, `few`, `many`, `other`) | 0 / 0 | 0 |
| 11 | 简体中文 | `zh-CN` | `values-zh-rCN` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 12 | 繁體中文 | `zh-TW` | `values-zh-rTW` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 13 | 日本語 | `ja` | `values-ja` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 14 | 한국어 | `ko` | `values-ko` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 15 | Türkçe | `tr` | `values-tr` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 16 | Bahasa Indonesia | `id` | `values-in` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 17 | Bahasa Melayu | `ms` | `values-ms` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 18 | ไทย | `th` | `values-th` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 19 | Tiếng Việt | `vi` | `values-vi` | LTR | 164 / 164 | 4 (4: `other`) | 0 / 0 | 0 |
| 20 | Italiano | `it` | `values-it` | LTR | 164 / 164 | 4 (12: `one`, `many`, `other`) | 0 / 0 | 0 |
| 21 | Nederlands | `nl` | `values-nl` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 22 | Polski | `pl` | `values-pl` | LTR | 164 / 164 | 4 (16: `one`, `few`, `many`, `other`) | 0 / 0 | 0 |
| 23 | فارسی | `fa` | `values-fa` | RTL | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 24 | پښتو | `ps` | `values-ps` | RTL | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 25 | नेपाली | `ne` | `values-ne` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 26 | සිංහල | `si` | `values-si` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 27 | ગુજરાતી | `gu` | `values-gu` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 28 | मराठी | `mr` | `values-mr` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 29 | தமிழ் | `ta` | `values-ta` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |
| 30 | Kiswahili | `sw` | `values-sw` | LTR | 164 / 164 | 4 (8: `one`, `other`) | 0 / 0 | 0 |

**Note on `values-en`:** Cleaned of 13 duplicate `translatable="false"` definitions present in the initial Phase 2.3 draft, bringing `values-en/strings.xml` to an exact `164` translatable `<string>` + `4` `<plurals>` parity and eliminating 13 Android Lint `Untranslatable` warnings.  
**Note on `es`, `fr`, `it`, `pt` `<plurals>`:** Added CLDR `quantity="many"` items (for large round numbers such as 1,000,000 per API 36 CLDR rules) to all 4 plural blocks in each of the 4 languages, eliminating 16 Android Lint `MissingQuantity` warnings.
