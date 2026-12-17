# Phase 2.3 — Dynamic Message & Plural Localization Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  

---

## 1. Plurals Implementation (`<plurals>`)

Four `<plurals>` blocks are translated across all 30 locales with CLDR-compliant plural quantity coverage:

| Plural Key | Usage Location | Placeholder | CLDR Quantities Provided |
|---|---|---|---|
| `sms_count_plurals` | `MainActivity.renderList()` (`tvCount`) | `%1$s` (`Ui.count`) | `ar`: 6 (`zero`,`one`,`two`,`few`,`many`,`other`); `ru`/`pl`: 4 (`one`,`few`,`many`,`other`); `es`/`fr`/`it`/`pt`: 3 (`one`,`many`,`other`); `in`/`ja`/`ko`/`ms`/`th`/`vi`/`zh-rCN`/`zh-rTW`: 1 (`other`); remaining 15 locales: 2 (`one`,`other`) |
| `active_projects_plurals` | `MainActivity.renderHome()` (`tvLastSync`) | `%1$s` (`Ui.count`) | Same CLDR rules across all 30 locales |
| `sync_success_plurals` | `Sync.flushLocked()` | `%1$s` (`Ui.count`) | Same CLDR rules across all 30 locales |
| `sms_proj_ambiguous_plurals` | `SmsAdapter.onBindViewHolder()` | `%1$s` (`Ui.count`) | Same CLDR rules across all 30 locales |

Every `<plurals>` item across all 30 locales is exercised in `ThirtyLanguageLocalizationTest` for quantities `{0, 1, 2, 3, 11, 25, 1000000}`.

---

## 2. Locale-Aware Dynamic Formatters (`Ui.java` & Views)

| Formatter / Component | Behavior | Technical Invariant Preserved |
|---|---|---|
| `Ui.count(ctx, int)` | Uses `NumberFormat.getIntegerInstance(activeLocale(ctx))` (e.g., `১২৩` in `bn`, `123` in `en`) | Never passed into JSON payloads or URLs |
| `Ui.money(ctx, double)` | Uses `NumberFormat.getNumberInstance(activeLocale(ctx))` with 0 or 2 fraction digits | Internal `Ui.money(double)` stays ASCII (`Locale.US`) for search & API contracts |
| `Ui.percent(ctx, int)` | Uses `NumberFormat.getPercentInstance(activeLocale(ctx))` inside `RingView.onDraw()` | Correct RTL/Turkish percent sign placement |
| `Ui.time(ctx, long)` | Uses `DateFormat.getDateTimeInstance(SHORT, SHORT, activeLocale(ctx))` | Internal `Sync.fmt(long)` stays `Locale.US` `dd/MM/yyyy HH:mm:ss` |
| `MainActivity.renderHome()` | Greeting (`greeting_*`), KPIs, weekday bar labels (`weekday_sun`..`sat`), online/offline status, active project count summary, error banner | Security codes (`SYNC_AUTHORIZATION_BLOCKED`, etc.) remain verbatim |
| `MainActivity.showDetails()` | Localized transaction details dialog labels (`detail_*_line_fmt`), ownership state, sync status, SIM slot, and Bidi-isolated `trx`/`amount`/`time`/`sim` | Clipboard copies raw `s.trx` |
| `Sync.flushLocked()` & `Sync.errorText()` | Uses `LocaleManager.wrap(ctx)` for project-prefixed error strings (`sync_project_error_fmt`), HTTP status error (`err_http_server_fmt`), key disabled, no internet, and upload plurals | Backend authorization & failure codes stay unaltered |
