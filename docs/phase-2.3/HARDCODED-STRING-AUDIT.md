# Phase 2.3 — Hardcoded String Audit Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  

---

## 1. Scope of Automated & Manual Audit

Audited every XML layout, menu, Java UI class, notification builder, custom view, dialog, and toast call in `app/src/main/`:

1. **Layouts (`app/src/main/res/layout/*.xml`):**
   - `activity_main.xml`, `layout_login.xml`, `page_home.xml`, `page_sms.xml`, `page_settings.xml`, `dialog_project.xml`, `item_project.xml`, `item_sms.xml`.
   - Automated check (`scripts/validate-localization.mjs` Step 3) verifies every `android:text`, `android:hint`, and `android:contentDescription` uses `@string/...` or `@android:...`.
   - All initial hardcoded `"0"` / `"৳ 0"` placeholders in `page_home.xml` were replaced with `@string/default_zero` and `@string/default_currency_zero`.
   - **Result:** 0 unlocalized attributes.

2. **Menus (`app/src/main/res/menu/bottom_nav.xml`):**
   - Verified `nav_home` (`@string/nav_home`), `nav_sms` (`@string/nav_sms`), `nav_settings` (`@string/nav_settings`).
   - Enforced automatically via Step 3b of `scripts/validate-localization.mjs`.
   - **Result:** 0 hardcoded menu titles.

3. **Java Source Files (`app/src/main/java/com/omega/nexora/*.java`):**
   - Step 4 of `scripts/validate-localization.mjs` scans `Toast.makeText`, `.setTitle`, `.setMessage`, `.setPositiveButton`, `.setNegativeButton`, `.setContentTitle`, and `.setContentText` for raw string literals.
   - Allowed documented brand/fallback constants: `''`, `'...'`, `'***'`, `'bKash'`, `'Nagad'`, `'Rocket'`, `'English'`.
   - `MainActivity.java`, `KeepAliveService.java`, `Sync.java`, `SmsAdapter.java`, `RingView.java`, `BarChartView.java`, `Project.java`: All user-facing messages, error banners, dialog buttons, toast confirmations, and notifications resolve via `R.string.*` / `R.plurals.*` using wrapped `Context`.
   - `Project.java` retains English strings solely as `ctx == null` defensive fallback for non-Context unit calls; all runtime UI callers (`MainActivity`) pass wrapped `Context`.

4. **Remaining Non-Translated System / Contract Tokens (Intentional):**
   - Brand & MFS tokens: `NexOra-SMS-Reader`, `bKash`, `Nagad`, `Rocket`, `OMEGA Future Experience` (embedded via `@string/about_text`).
   - Security diagnostic codes: `SYNC_AUTHORIZATION_BLOCKED`, `ACTIVATION_CONTRACT_BLOCKED`, `REAUTH_REQUIRED`, `RELEASE_CERTIFICATE_NOT_CONFIGURED`, `INVALID_CERTIFICATE_CONFIGURATION`, `DEBUG_CERTIFICATE_ON_RELEASE`.
   - Machine-readable backend fields/schemas (`PaymentPayload`, `Sync.fmt` UTC/US heartbeat format, `SmsParser` regexes).

---

## 2. Verification Command

- `node scripts/validate-localization.mjs` -> Exit `0`, `0` layout failures, `0` menu failures, `0` Java UI literal failures.
