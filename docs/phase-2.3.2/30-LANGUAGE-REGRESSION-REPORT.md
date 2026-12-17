# Phase 2.3.2 30-Language & RTL/LTR Regression Report

**Repository:** `shajeduzzamanenan992008inc/SMS-Reader` (`NexOra-SMS-Reader`)  
**Package:** `com.omega.nexora`  

---

## 1. String Parity Across All 30 Locales

Phase 2.3.2 added three new user-facing string resources for the Settings Reduce Motion control:
- `row_reduced_motion_title`
- `row_reduced_motion_sub`
- `cd_reduced_motion_switch`

All three keys were translated natively and added to canonical `app/src/main/res/values/strings.xml` and every one of the 30 localized `values-*/strings.xml` files:
- `ar`, `bn`, `de`, `en`, `es`, `fa`, `fr`, `gu`, `hi`, `id`, `it`, `ja`, `ko`, `mr`, `ms`, `ne`, `nl`, `pl`, `ps`, `pt`, `ru`, `si`, `sv`, `ta`, `th`, `tr`, `ur`, `vi`, `zh-rCN`, `zh-rTW`.

Automated validation (`node scripts/validate-localization.mjs`) confirms:
- **187** canonical translatable keys
- **4** plurals blocks
- **30** locales validated
- **0** missing keys, extra keys, format-specifier mismatches, or untranslated placeholders

---

## 2. Script Typography & RTL Layout Verification

- **RTL Locales (`ar`, `ur`, `fa`, `ps`)**:
  - `LAYOUT_DIRECTION_RTL` applies cleanly across Onboarding, Dashboard, Transactions, Settings, and dialogs.
  - All new header Language pills (`btnLangLogin`, `btnLangHome`, `btnLangSms`) use directional `Start`/`End` positioning so they align naturally on the trailing header side in both LTR and RTL.
  - Technical inputs (`etPUrl`, `etPKey`) and numeric/currency tokens (`Ui.ltr(...)`) remain readable LTR islands inside RTL layouts.
- **Non-Latin Script Safety**:
  - `NexoraTypography` never forces `Orbitron` or `Inter` onto Bengali, Arabic, Urdu, Persian, Pashto, Hindi, Tamil, Gujarati, Marathi, Nepali, Sinhala, Thai, CJK, or Cyrillic strings; native `Typeface.SANS_SERIF` renders all complex shaping scripts cleanly without missing glyphs.
