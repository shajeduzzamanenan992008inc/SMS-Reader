# Phase 2.3 Baseline Localization Audit — NexOra-SMS-Reader

**Date:** 2026-12-17  
**Package:** `com.omega.nexora`  
**App Name:** `NexOra-SMS-Reader`  
**Baseline:** Completed Phase 2.2 (Java + Android Views)  
**Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader.git`  
**Workspace Git State:** `NO_GIT_DIR_IN_WORKSPACE` (no `.git` directory present in container workspace; verified local Phase 2.2 codebase intact cleanly).

---

## 1. Existing Localization Resource Inventory

| Artifact | Current State | Count / Coverage |
|---|---|---|
| `app/src/main/res/values/strings.xml` | English fallback strings | 172 `<string>` entries (171 translatable, `app_name` non-translatable), 0 `<plurals>`, 0 `<string-array>` |
| `app/src/main/res/values-en/strings.xml` | Explicit English strings | 172 `<string>` entries (parity with `values/strings.xml`) |
| `app/src/main/res/values-bn/strings.xml` | Bengali (`bn-BD`) strings | 171 `<string>` entries (all translatable keys present) |
| `app/src/main/res/xml/locales_config.xml` | Android 13+ per-app locale registry | Only 2 entries: `bn-BD`, `en` |
| Other language `values-*` folders | Missing | 28 of 30 target languages unimplemented (`hi`, `ar`, `ur`, `es`, `fr`, `de`, `pt`, `ru`, `zh-rCN`, `zh-rTW`, `ja`, `ko`, `tr`, `in`/`id`, `ms`, `th`, `vi`, `it`, `nl`, `pl`, `fa`, `ps`, `ne`, `si`, `gu`, `mr`, `ta`, `sw`) |

---

## 2. Java Source & Formatting Audit

### 2.1 `LocaleManager.java` & `Prefs.java`
1. **Hardcoded 2-language allowlist:** `IMPLEMENTED_TAGS` only contains `bn-BD` and `en`. Future list only tracks 6 planned tags (`hi`, `ar`, `ur`, `zh`, `fr`, `es`), missing 22 of the 30 target locales.
2. **First-launch default mismatch:** `Prefs.languageTag()` defaults to `TAG_BENGALI`, overriding Android device language detection on first launch. Phase 2.3 requires detecting the device language on first launch and falling back to English (`en`) when unsupported.
3. **Missing Pashto (`ps`) in RTL set:** `RTL_LANGUAGES` contains `ar`, `ur`, `fa`, `he`, `iw` — missing `ps` (Pashto).
4. **System locale leakage via `Locale.setDefault()`:** `applyLocaleToContext()` mutates `Locale.setDefault(target)`, while `getSystemLocale()` reads `Resources.getSystem().getConfiguration().getLocales()`, which must remain primary so `system` selection works accurately after manual switches.
5. **Chinese script & Indonesian ISO legacy mapping:** Need explicit handling for `zh-CN` (`values-zh-rCN`, Simplified), `zh-TW` (`values-zh-rTW`, Traditional, including `zh-Hant`/`HK`/`MO`), and Android's legacy Java locale code mapping for Indonesian (`id` <-> `in` -> `values-in`).
6. **Foreground Service Notification live refresh:** `KeepAliveService` wraps context via `LocaleManager.wrap(this)`, but switching language in `MainActivity` did not re-issue the notification if `KeepAliveService` was already running.

### 2.2 Locale-Unaware Formatting & Hardcoded Strings
| File | Line(s) | Issue Found | Phase 2.3 Remediation |
|---|---|---|---|
| `Ui.java` | 27–33 | `Ui.money(double)` and `Ui.time(long)` hardcode `Locale.US` | Add `Locale`-aware `money(Context, double)`, `time(Context, long)`, `count(Context, int)`, `percent(Context, int)`, and Bidi `ltr(String)` helper while keeping raw search/API contracts stable |
| `MainActivity.java` | 564–569, 608–609 | `tvToday`, `tvUnused`, `tvUsed`, `tvPending` use unlocalized `String.valueOf(...)`; `tvTaka` & `tvLastSync` use `Locale.US` formatters; hardcoded `row_language_sub` says "Switch between Bengali and English" | Use locale-aware `Ui.count`, `Ui.money`, `Ui.time`, `<plurals>`, and update `row_language_sub` + dynamic active-language picker for all 30 languages |
| `MainActivity.java` | 715–728 | Mixed-script LTR values (`s.trx`, `amount`, `time`) embedded into RTL detail lines without Unicode Bidi isolation | Wrap LTR identifiers/numbers with `\u2066...\u2069` in RTL locales |
| `RingView.java` | 47 | Hardcoded `percent + "%"` uses unlocalized Latin digits | Format percentage using context's active `Locale` (`NumberFormat.getPercentInstance` or localized integer + `%`) |
| `BarChartView.java` | 56 | Bar counts use `String.valueOf(values[i])` with unlocalized digits | Format counts with active `Locale`; preserve visual layout safely in RTL |
| `SmsAdapter.java` | 79 | `mn.substring(0, 1).toUpperCase()` omits `Locale.ROOT` | Use `mn.substring(0, 1).toUpperCase(Locale.ROOT)` |
| `Sync.java` | 114, 119, 132 | Hardcoded `p.name + ": " + err` concatenation | Use localized format string `sync_project_error_fmt` via wrapped `Context` |
| `Project.java` | 71–109 | Fallback strings `"Re-verification required"`, `"Encrypted endpoint"`, `"SIM 1"`, `"SIM 2"`, `"Any SIM"`, `"All methods"` when `ctx == null` | Keep null-safe unit-test fallback documented; UI callers always pass wrapped `Context` |
| `page_home.xml` | 128, 183, 215, 282, 314 | Hardcoded `android:text="0"` and `android:text="৳ 0"` initial placeholders | Replace with `@string/default_zero` and `@string/default_currency_zero` |

---

## 3. XML Layout, RTL & Text Expansion Audit

| Layout / Resource | Findings | Remediation Planned |
|---|---|---|
| `AndroidManifest.xml` | `android:supportsRtl="true"` and `android:localeConfig="@xml/locales_config"` already declared | Preserve manifest permissions/hardening untouched; update `locales_config.xml` to all 30 tags |
| `drawable/ic_chevron.xml` | Already sets `android:autoMirrored="true"` | Keep; automatically mirrors in RTL (`ar`, `ur`, `fa`, `ps`) |
| `page_settings.xml` | Fixed `android:layout_height="52dp"` on `btnAddProject`, `btnAllPerm`, `btnSyncNow`, `btnClear` can clip multi-line translations or large accessibility fonts | Convert to `wrap_content` + `android:minHeight="52dp"` + vertical padding |
| `page_sms.xml` | Search container has fixed `android:layout_height="38dp"`, below 48dp accessibility touch minimum and tight for tall Indic/Thai/Arabic glyphs | Change to `wrap_content` + `android:minHeight="48dp"` |
| `layout_login.xml` | `btnAddFirst` has fixed `android:layout_height="54dp"` | Change to `wrap_content` + `android:minHeight="54dp"` |
| `dialog_project.xml` | `etPName`, `etPUrl`, `etPKey` have fixed `48dp` height; `etPUrl` and `etPKey` lack explicit `android:textDirection="ltr"` for RTL locales | Use `minHeight="48dp"` + `wrap_content`; set `android:textDirection="ltr"` on `etPUrl` and `etPKey`; preserve 3-field Phase 2.2 simplification |
| `item_sms.xml` & `item_project.xml` | Uses `paddingStart`/`paddingEnd`/`marginStart`/`marginEnd` and `gravity="end"` properly; `tvTrx` / `tvAmount` need Bidi safety for mixed LTR tokens in RTL | Add `textDirection="locale"` / Bidi isolation on mixed lines while keeping `item_sms.xml` spacing clean |

---

## 4. Non-Translated Tokens & Security Contracts to Preserve

The following identifiers and backend contracts MUST remain exact and untranslated across all 30 locales:
- Official brand & app name: `NexOra-SMS-Reader`
- MFS provider names: `bKash`, `Nagad`, `Rocket`
- Security & diagnostic codes: `SYNC_AUTHORIZATION_BLOCKED`, `ACTIVATION_CONTRACT_BLOCKED`, `REAUTH_REQUIRED`, `RELEASE_CERTIFICATE_NOT_CONFIGURED`, `INVALID_CERTIFICATE_CONFIGURATION`, `DEBUG_CERTIFICATE_ON_RELEASE`
- Machine-readable backend fields/schemas in `PaymentPayload`, `Sync`, `Api`, `ReaderActivation`, `SmsParser`
- `SmsParser` regexes and Phase 2.2 strict single-project ownership, Keystore AES-256-GCM encryption, and `dialog_project.xml` 3-field structure
