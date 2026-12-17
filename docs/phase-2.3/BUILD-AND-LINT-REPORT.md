# Phase 2.3 — Build & Lint Report

**Project:** NexOra-SMS-Reader (`com.omega.nexora`)  
**Date:** 2026-12-17  

---

## 1. Gradle Build & Test Commands Executed

| Task | Command | Exit Code | Output / Outcome |
|---|---|---|---|
| **Debug APK + Unit/Robolectric Tests + Lint** | `./gradlew --no-daemon --max-workers=1 testDebugUnitTest assembleDebug lint --console=plain` | `0` | `BUILD SUCCESSFUL`; produced `app/build/outputs/apk/debug/app-debug.apk` (7,718,010 bytes); `53/53` tests passed |
| **Release Java Compilation** | `./gradlew --no-daemon --max-workers=1 compileReleaseJavaWithJavac --console=plain` | `0` | `BUILD SUCCESSFUL` (release Java & resources compile cleanly across all 30 locales) |
| **Release APK Assembly** | `./gradlew --no-daemon --max-workers=1 assembleRelease --console=plain` | `1` (Expected Fail-Closed) | `RELEASE_SIGNING_NOT_CONFIGURED: Missing release signing environment variables: KEYSTORE_PATH, STORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD` (`app/build.gradle:73`) |

---

## 2. Android Lint Summary (`app/build/reports/lint-results-debug.xml`)

- **Fatal / Errors:** `0`
- **Localization Blockers Fixed in Phase 2.3:**
  - `MissingQuantity`: `16` -> **`0`** (added CLDR `quantity="many"` across all 4 `<plurals>` blocks in `values-es`, `values-fr`, `values-it`, `values-pt`)
  - `Untranslatable`: `13` -> **`0`** (removed duplicate `translatable="false"` keys from `values-en/strings.xml`)
  - `RtlCompat`: `4` -> **`0`** (updated `page_settings.xml` gravities to `start|center_vertical`)
- **Remaining Non-Blocking Warnings (`98` total across 15 lint IDs):**
  - `TypographyEllipsis`: `62` (ASCII `...` vs `…` across localized `Hint`/`Verifying` strings — intentionally preserved for uniform rendering & validator parity)
  - `UnusedResources`: `15` (legacy format strings retained for compatibility alongside `<plurals>`)
  - `Autofill`: `4`, `ObsoleteSdkInt`: `2`, `Overdraw`: `2`, `PluralsCandidate`: `2`, `ApplySharedPref`: `2`, `AndroidGradlePluginVersion`: `1`, `BatteryLife`: `1`, `DataExtractionRules`: `1`, `NotifyDataSetChanged`: `1`, `ScrollViewSize`: `1`, `TextFields`: `1`, `UnusedAttribute`: `1`
  - `UnusedTranslation`: `1` (`AndroidManifest.xml:24` — static AGP lint mismatch between folder `values-in` and BCP-47 `<locale android:name="id" />` in `locales_config.xml`; verified harmless in Robolectric where both `Locale("id")` and `Locale("in")` resolve `"Pengaturan"`)
  - `AppBundleLocaleChanges`: `1` (`LocaleManager.java:195` — advisory notice if publishing Play App Bundle split-language APKs without Play Feature Delivery; does not affect full APK builds)
