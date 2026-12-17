# 30-Language & RTL Localization Regression Audit (Phase 2.3.3)

**Validator Command:** `node scripts/validate-localization.mjs` (Exit Code: **0**)  
**Robolectric Test Coverage:** `ThirtyLanguageLocalizationTest` (8 tests), `MultilingualAndLocaleRobolectricTest` (4 tests), `Phase232UiAndAnimationTest` (3 locale tests), `Phase233AuditTest` (`runtimeLanguageSwitchSweepPreservesStateDirectionAndMachineTokens`).

---

## 1. Resource Registry & Key Parity Verification

| Metric | Verified Result | Source |
|---|---|---|
| **Supported Languages** | **30** + System Default (`31` picker entries) | `LocaleManager.SUPPORTED_OPTIONS`, `xml/locales_config.xml` |
| **Canonical Translatable String Keys** | **187** (100% key parity across all 30 resource dirs) | `validate-localization.mjs` |
| **Plural Resource Blocks** | **4** (`sms_count_plurals`, `sms_proj_ambiguous_plurals`, `active_projects_plurals`, etc.) with CLDR rule verification (`one`/`few`/`many`/`two`/`zero`/`other`) | `validate-localization.mjs`, `ThirtyLanguageLocalizationTest` |
| **Format Placeholder Parity** | **0 errors** across all `%1$s`, `%1$d`, `%2$s`, etc. | `validate-localization.mjs` |
| **Hardcoded UI Text Violations** | **0** (`NexoraFooterSvgView` legacy inline fallback replaced with `getContext().getString(R.string.footer_svg_subtitle)`) | `validate-localization.mjs` + Phase 2.3.3 repair |

---

## 2. Full 30-Locale Inventory & RTL/Script Matrix

| # | Tag | Directory | Native Display | Script / Direction | Typography Strategy | Validation Status |
|---|---|---|---|---|---|---|
| 1 | `bn` | `values-bn` | বাংলা | Bengali / LTR | Native System Sans | Verified (Validator + Runtime Sweep Test) |
| 2 | `en` | `values-en` | English | Latin / LTR | Orbitron Display + Inter UI (`৳` fallback bold sans) | Verified (Validator + Runtime Test) |
| 3 | `hi` | `values-hi` | हिन्दी | Devanagari / LTR | Native System Sans | Verified (Validator + Runtime Sweep Test) |
| 4 | `ar` | `values-ar` | العربية | Arabic / **RTL** | Native System Sans (`0` letterSpacing on Canvas) | Verified (Validator + Runtime Sweep Test + RTL test) |
| 5 | `ur` | `values-ur` | اردو | Arabic / **RTL** | Native System Sans (`0` letterSpacing on Canvas) | Verified (Validator + Runtime Sweep Test + RTL check) |
| 6 | `es` | `values-es` | Español | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Runtime Sweep Test) |
| 7 | `fr` | `values-fr` | Français | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 8 | `de` | `values-de` | Deutsch | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 9 | `pt` | `values-pt` | Português | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 10 | `ru` | `values-ru` | Русский | Cyrillic / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 11 | `zh-CN` | `values-zh-rCN` | 简体中文 | Simplified Han / LTR | Native System Sans | Verified (Validator + Runtime Sweep Test) |
| 12 | `zh-TW` | `values-zh-rTW` | 繁體中文 | Traditional Han / LTR | Native System Sans | Verified (Validator + Runtime Sweep Test) |
| 13 | `ja` | `values-ja` | 日本語 | Japanese / LTR | Native System Sans | Verified (Validator + Runtime Sweep Test) |
| 14 | `ko` | `values-ko` | 한국어 | Hangul / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 15 | `tr` | `values-tr` | Türkçe | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 16 | `id` | `values-in` | Bahasa Indonesia | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 17 | `ms` | `values-ms` | Bahasa Melayu | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 18 | `th` | `values-th` | ไทย | Thai / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 19 | `vi` | `values-vi` | Tiếng Việt | Latin Extended / LTR | Orbitron/Inter (`U+1E00..U+1EFF` validated) | Verified (Validator + Localization Suite) |
| 20 | `it` | `values-it` | Italiano | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 21 | `nl` | `values-nl` | Nederlands | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 22 | `pl` | `values-pl` | Polski | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |
| 23 | `fa` | `values-fa` | فارسی | Persian / **RTL** | Native System Sans (`0` letterSpacing on Canvas) | Verified (Validator + RTL Suite) |
| 24 | `ps` | `values-ps` | پښتو | Pashto / **RTL** | Native System Sans (`0` letterSpacing on Canvas) | Verified (Validator + RTL Suite) |
| 25 | `ne` | `values-ne` | नेपाली | Devanagari / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 26 | `si` | `values-si` | සිංහල | Sinhala / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 27 | `gu` | `values-gu` | ગુજરાતી | Gujarati / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 28 | `mr` | `values-mr` | मराठी | Devanagari / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 29 | `ta` | `values-ta` | தமிழ் | Tamil / LTR | Native System Sans | Verified (Validator + Localization Suite) |
| 30 | `sw` | `values-sw` | Kiswahili | Latin / LTR | Orbitron Display + Inter UI | Verified (Validator + Localization Suite) |

---

## 3. Runtime Language Switch & Machine-Readable Token Safety

`Phase233AuditTest.runtimeLanguageSwitchSweepPreservesStateDirectionAndMachineTokens` exercised switching across **`en -> bn -> ar -> ur -> hi -> zh-CN -> zh-TW -> ja -> es`** with active encrypted Project (`proj_audit`) and encrypted SMS (`PH233ZX9`, `Tk 1,250.00`, SIM 1):

- **Data Persistence:** Theme mode (`MODE_DARK`), project count (`1`), and encrypted SMS records (`1`, `trx = PH233ZX9`) remained intact across every Activity recreation.
- **RTL/LTR Directionality:** DecorView layout direction resolved accurately to `View.LAYOUT_DIRECTION_RTL` for `ar` & `ur` and `View.LAYOUT_DIRECTION_LTR` for `bn`, `hi`, `zh-CN`, `zh-TW`, `ja`, `es`.
- **Machine-Readable Token Invariance:**
  - `PaymentPayload.buildProjectScoped(...)` emitted exact ASCII protocol keys (`"trx": "PH233ZX9"`, `"method": "bkash"`, `"amount": 1250.0`, `"projectId": "proj_audit"`, `"direction": "CREDIT"`).
  - UI tokens (`TrxID`, `Url`, `ReaderKey`) use `Ui.ltr(...)` directional isolation and `android:textDirection="ltr"` where needed so RTL punctuation never reorders identifiers.
- **Non-Latin Canvas Shaping Fix:** Updated `NexoraFooterSvgView` so `subPaint.setLetterSpacing(0f)` applies for all non-Latin scripts (`bn`, `ar`, `ur`, `fa`, `ps`, `hi`, `ta`, `zh-*`, `ja`, `ko`, `ru`, etc.), preventing cursive ligature breakage on physical devices.
