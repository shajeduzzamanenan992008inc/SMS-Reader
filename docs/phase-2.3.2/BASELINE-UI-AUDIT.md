# Phase 2.3.2 Baseline UI, Animation, Typography & Language Control Audit

**Repository:** `shajeduzzamanenan992008inc/SMS-Reader` (`NexOra-SMS-Reader`)  
**Package:** `com.omega.nexora`  
**Audit Method:** Direct static inspection of all Activities, layouts, custom views, resources, scripts, documentation, and execution of baseline unit/Robolectric tests (`./gradlew :app:testDebugUnitTest`), localization validator (`node scripts/validate-localization.mjs`), and security gate (`bash scripts/security-gate.sh --skip-git`).

---

## 1. Baseline Verification Runs (Pre-Edit)

| Check | Command | Exit Code | Result |
|---|---|---|---|
| Debug Build | `compile_applet` (`assembleDebug`) | `0` | `BUILD SUCCESSFUL` |
| Unit & Robolectric Tests | `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain` | `0` | `BUILD SUCCESSFUL` (all 11 existing test suites passed) |
| 30-Language Validator | `node scripts/validate-localization.mjs` | `0` | `184` canonical translatable keys, `4` plurals blocks, `30` locales, `0` errors |
| Security Gate | `bash scripts/security-gate.sh --skip-git` | `0` | `SECURITY GATE PASSED` |

---

## 2. Screen & Destination Inventory

The application uses a single-Activity architecture (`MainActivity.java`) with XML View layouts and Material 3 DayNight theming (`ThemeManager.java`):

1. **Startup Splash Overlay** (`activity_main.xml` -> `#splashOverlay`)
2. **Shutdown Overlay** (`activity_main.xml` -> `#shutdownOverlay`)
3. **Persistent Animated Footer** (`activity_main.xml` -> `#footerContainer` / `NexoraFooterSvgView`)
4. **Onboarding / Login Screen** (`layout_login.xml` -> `#loginRoot`, shown when zero projects exist)
5. **Home Dashboard** (`page_home.xml` -> `#pageHome`)
6. **Transactions History** (`page_sms.xml` -> `#pageSms`, `item_sms.xml` via `SmsAdapter`)
7. **Transaction Details Dialog** (`MainActivity.showDetails`)
8. **Settings** (`page_settings.xml` -> `#pageSettings`)
9. **Projects List** (`#projectList` inside `page_settings.xml`, `item_project.xml`)
10. **Add / Edit / Re-verify Project Dialog** (`dialog_project.xml` via `MainActivity.showProjectDialog`)
11. **Project Options & Delete Confirmation Dialogs** (`MainActivity.projectOptions`, `MainActivity.confirmDelete`)
12. **Language Selection Dialog** (`MainActivity.showLanguageDialog`)
13. **Theme Selection Dialog** (`MainActivity.showThemeDialog`)
14. **About Dialog** (`MainActivity.showAboutDialog`)
15. **Empty Inbox State** (`page_sms.xml` -> `#emptyStateContainer`)
16. **Loading / Verification State** (`dialog_project.xml` -> `#pbVerifying`, `#tvPMsg`)
17. **Error / Integrity / Permission Banners & Dialogs** (`#tvError`, `tamper()`, `showAutostartHelp()`, `confirmClear()`)

---

## 3. Baseline Audit Findings (10 Required Questions)

### 3.1 Which screens currently have animations?
- **Splash Overlay (`splashOverlay`)**: 4000ms emblem pulse + progress bar + fade out (`MotionHelper.playStartupAnimation`).
- **Shutdown Overlay (`shutdownOverlay`)**: footer hide + 4000ms emblem shrink + draining progress bar (`MotionHelper.playShutdownAnimation`).
- **Persistent Footer (`NexoraFooterSvgView`)**: 3-wave sine canvas, rising micro-particles, orbiting gold dot.
- **Onboarding (`layout_login.xml`)**: Only `MotionHelper.animateEmblemPop(ivLoginLogo)` on cold launch (`savedInstanceState == null`).
- **Home Dashboard (`page_home.xml`)**: `MotionHelper.animatePageReveal(pageHome)` on tab switch; `dotStatus` beacon pulse when online; `RingView` sweep (`420ms`); `BarChartView` bar rise (`420ms`).
- **Transactions (`page_sms.xml`)**: `MotionHelper.animatePageReveal(pageSms)` on tab switch; `MotionHelper.animatePageReveal(emptyStateContainer)` when empty.
- **Settings (`page_settings.xml`)**: `MotionHelper.animatePageReveal(pageSettings)` on tab switch; `MotionHelper.animateRowEntrance` on `projectList` rows only.
- **Dialogs**: `NxDialogAnimation` (`nexora_dialog_enter.xml` / `nexora_dialog_exit.xml`) and `pbVerifying` spinner in `dialog_project.xml`.

### 3.2 Which screens have NO animations (or missing key animations)?
- **Onboarding (`layout_login.xml`)**: Card, tagline pill, CTA button, and background are completely static.
- **Home Dashboard (`page_home.xml`)**: KPI counters (`tvToday`, `tvUnused`, `tvUsed`, `tvTaka`, `tvPending`) snap without numeric count-up transitions; Hero card, KPI cards, Weekly card, and Sync button have no entrance, glow sweep, or refresh feedback motion.
- **Transactions (`page_sms.xml`)**: RecyclerView rows (`item_sms.xml`), search field, and filter chips have no entrance or focus/selection glow animations.
- **Settings (`page_settings.xml`)**: All static settings cards (Appearance, Language, Permissions, Actions, About) have no card entrance or interactive feedback beyond ripple.
- **Dialogs (Language, Theme, About, Transaction Details, Confirmations)**: Standard AlertDialog text/list views have no interior entrance or glowing border treatment.

### 3.3 Which components have NO glow effects?
- **Cards (`IosCard`)**: Flat `1dp` border (`#17414F` dark / `#CBE0E8` light) with `0dp` elevation and no cyan/neon outer or border glow.
- **Hero Card (`bg_hero.xml`)**: Static linear gradient and `1.2dp` static stroke; no animated border illumination or glow aura.
- **Buttons (`btnAddFirst`, `btnSync`, `btnAddProject`, `btnAllPerm`, `btnSyncNow`, `btnClear`, `btnShutdown`)**: Flat fills or plain text rows; no neon outline, light sweep, or press glow.
- **Icons (`bg_icon_tile`, bottom navigation icons, header icons)**: No neon glow ring or animated active icon glow.
- **Dividers (`@color/nx_separator`)**: Flat `0.5dp` solid line instead of gradient-fade cyan illuminated dividers.
- **Inputs (`bg_input.xml`, `bg_search.xml`)**: Static `1dp` border; no animated focus border or cyan glow on focus.
- **Dialogs (`IosAlertDialog`)**: Plain rounded surface without illuminated neon border.
- **Status Indicators**: Only `dotStatus` pulses; status pills and project/SMS state badges lack subtle glow rings.

### 3.4 Which screens have static backgrounds?
**All screens** currently have a flat, solid `@color/nx_canvas_bg` (`#030A0D` Dark / `#F2F8FA` Light) background in `activity_main.xml` and overlays (`splashOverlay`, `shutdownOverlay`). No screen has a cosmic gradient, radial light orbs, stars, floating particles, subtle grid, or ambient energy waves.

### 3.5 Which typography is currently used?
- `app/src/main/res/font/` **does not exist**.
- All UI text uses system default `sans-serif` and generic `monospace` (`android:fontFamily="monospace"` on numeric KPIs, `TrxID`, amounts, masked URLs, and Reader Keys).
- No centralized typography manager exists, no futuristic display font (`Orbitron`) is installed, no clean UI font (`Inter`) is installed, and no script-aware fallback guards non-Latin scripts (`bn`, `ar`, `ur`, `fa`, `ps`, `hi`, `ta`, `gu`, `mr`, `ne`, `si`, `th`, `zh-CN`, `zh-TW`, `ja`, `ko`, `ru`).

### 3.6 Which background effects are missing?
- Slow-moving cosmic gradient (`#060913` -> `#0D1426` dark, luminous oceanic mist light)
- Animated radial light orbs (`#00E5FF` electric cyan, `#4D7CFF` neon blue, `#00FFD1` aqua glow, `#9B5CFF` purple accent)
- Floating cosmic particles and twinkling small glowing stars
- Subtle moving perspective/coordinate grid
- Ambient energy waves behind UI layers

### 3.7 Why is the visible Language button missing?
1. **Onboarding (`layout_login.xml`)**: There is **zero** language control anywhere on the onboarding screen. A first-time user who opens the app before adding a project cannot switch language at all.
2. **Home Dashboard (`page_home.xml`)**: The Dashboard top header contains only `tvGreeting`, `tvStatus`, and `btnSync`. There is **no Language button** in the top app bar / header.
3. **Transactions (`page_sms.xml`)**: No quick header Language button.
4. **Settings (`page_settings.xml`)**: `rowLanguage` exists at line 161, but it is buried inside the 3rd bottom-navigation tab below the Projects and Appearance sections—inaccessible during onboarding and invisible from the Dashboard.

### 3.8 Is the language selector inaccessible or incorrectly positioned?
Yes: on first launch (Onboarding) it is **completely absent**, and once inside the app it is **hidden inside the Settings tab** rather than surfaced in the top header alongside Dashboard/Transactions/Onboarding actions. Furthermore, `showLanguageDialog()` uses a plain `android.R.layout.simple_list_item_single_choice` list without NexOra styling, selected-language pill indicator, RTL alignment polish, or Apply/Confirm clarity.

### 3.9 Does the language selector actually change application language?
Yes, `LocaleManager.java` (`wrap`, `setLanguageAndApply`, `applyAppCompatLocale`) and `MainActivity.recreate()` successfully switch all 30 locales (`values-*`) and preserve `selectedPage`, encrypted `Projects`, and encrypted `Store` records, as verified by `MultilingualAndLocaleRobolectricTest` and `ThirtyLanguageLocalizationTest`. However, the control itself is missing from Onboarding and Dashboard, and `BrandFooterView` / `NexoraFooterSvgView` / Dashboard counters / Navigation labels must all refresh seamlessly when switching.

### 3.10 Do RTL and LTR layouts work?
Yes at the configuration level (`ar`, `ur`, `fa`, `ps` set `LAYOUT_DIRECTION_RTL`, directional `Start`/`End` margins are used, `Ui.ltr` isolates technical tokens, `BarChartView` mirrors bars, and `etPUrl`/`etPKey` enforce `TEXT_DIRECTION_LTR`). However, any new header Language button, glow cards, and custom language selector rows must preserve `Start`/`End` directional attributes and RTL-safe `EditText` / list alignment.

---

## 4. Baseline Screen Coverage Matrix (Pre-Enhancement)

| Screen / Component | Background | Glow System | Typography | Motion / Animation | Language Control | Baseline Status |
|---|---|---|---|---|---|---|
| Startup Splash (`splashOverlay`) | Static solid | None | System sans | 4s progress + pulse | N/A | PARTIAL |
| Shutdown Overlay (`shutdownOverlay`) | Static solid | None | System sans | 4s drain + shrink | N/A | PARTIAL |
| Onboarding (`layout_login.xml`) | Static solid | None | System sans | Logo pop only | **NOT IMPLEMENTED** | PARTIAL |
| Home Dashboard (`page_home.xml`) | Static solid | Beacon dot only | System sans + monospace | Tab reveal, ring, bar | **NOT IMPLEMENTED** | PARTIAL |
| Transactions (`page_sms.xml`) | Static solid | None | System sans + monospace | Tab reveal + empty reveal | None | PARTIAL |
| Transaction Details Dialog | Standard dialog | None | System sans | Dialog enter/exit | N/A | PARTIAL |
| Settings (`page_settings.xml`) | Static solid | None | System sans | Tab reveal + project rows | Buried row only | PARTIAL |
| Add/Edit/Re-auth Project Dialog | Standard dialog | None | System sans + monospace | Dialog enter/exit + spinner | N/A | PARTIAL |
| Language Selection Dialog | Standard dialog | None | System sans | Dialog enter/exit | Basic ListView | PARTIAL |
| Theme / About / Confirm Dialogs | Standard dialog | None | System sans | Dialog enter/exit | N/A | PARTIAL |
