# Localization Verification Report — 30 Languages (LTR & RTL)

**Validator:** `scripts/validate-localization.mjs`  
**Tests:** `ThirtyLanguageLocalizationTest.java` (`8/8` passed), `MultilingualAndLocaleRobolectricTest.java` (`4/4` passed), `SmsParserLocalizationTest.java` (`3/3` passed)

---

## 1. Phase 2.7 Additions & Parity Check

Added **20** missing `R.string.*` keys (covering Universal Reader Key & Key-Gen HTTP error codes, `RATE_LIMITED` countdown formatting, canonical identity inspection lines, and reader status verification controls) across `values/strings.xml` and all **30** target language packs with genuine translations, identical `%1$s`/`%2$s` format placeholders, `\n` preservation, and proper XML escaping (`\'`, `&amp;`).

---

## 2. Validator Results (`node scripts/validate-localization.mjs`)

- **Canonical Translatable Keys:** `350`
- **Canonical `<plurals>` Blocks:** `4`
- **Validated Locales:** `30` (`bn`, `en`, `hi`, `ar` [RTL], `ur` [RTL], `es`, `fr`, `de`, `pt`, `ru`, `zh-CN`, `zh-TW`, `ja`, `ko`, `tr`, `id` [`values-in`], `ms`, `th`, `vi`, `it`, `nl`, `pl`, `fa` [RTL], `ps` [RTL], `ne`, `si`, `gu`, `mr`, `ta`, `sw`)
- **`locales_config.xml` Parity:** `30/30` tags matched
- **Unlocalized Layout / Menu / Java UI Literals:** `0`
- **Result:** **PASS — 0 errors**

---

## 3. Visible Language Controls & RTL Verification

- Header Language switcher pills are present and bound in Onboarding (`btnLangLogin`), Home Dashboard (`btnLangHome`), Transactions (`btnLangSms`), and Settings (`rowLanguage`).
- RTL layout direction (`ar`, `ur`, `fa`, `ps`), script-safe typography fallback (`NexoraTypography`), and Bangla/Unicode digit normalization in `SmsParser` are verified in Robolectric (`sdk = 36`). Physical-device visual inspection across all 30 locales remains queued for on-device QA.
