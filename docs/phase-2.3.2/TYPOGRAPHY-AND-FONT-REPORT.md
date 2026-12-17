# Phase 2.3.2 Typography and Font Report

**Repository:** `shajeduzzamanenan992008inc/SMS-Reader` (`NexOra-SMS-Reader`)  
**Package:** `com.omega.nexora`  

---

## 1. Bundled Local Font Assets

Installed locally inside `app/src/main/res/font/` (zero runtime network font fetches):

| Font Asset | Family | Weight / Role | Path |
|---|---|---|---|
| `orbitron.ttf` | **Orbitron** | Futuristic sci-fi display typography for titles, brand headings, and Latin/ASCII numeric KPIs | `app/src/main/res/font/orbitron.ttf` |
| `inter.ttf` | **Inter** | Clean geometric sans-serif for readable UI labels, inputs, chips, and body copy | `app/src/main/res/font/inter.ttf` |

Both font resources are wrapped and cached safely via `ResourcesCompat.getFont(...)` inside `NexoraTypography.java`.

---

## 2. Script-Safe Typography System (`NexoraTypography.java`)

### Typography Rules by Role
1. **Display Titles (`tag = "nx_display"` or Page/App Headers)**: Uses **Orbitron** when text is Latin/ASCII and renders cleanly; automatically switches to native `Typeface.SANS_SERIF` bold for non-Latin scripts.
2. **Hero & KPI Numeric Counters (`tvToday`, `tvUnused`, `tvUsed`, `tvTaka`, `tvPending`)**: Uses **Orbitron** for crisp futuristic digits in Latin/ASCII locales; detects locale-localized numerals (e.g., Bangla `০-৯`, Arabic-Indic `٠-٩`) via `canRenderCleanly()` and cleanly uses system sans-serif bold so zero missing glyphs ("tofu") ever appear.
3. **Standard UI Copy, Inputs & Lists**: Uses **Inter** across Latin-script locales (`en`, `es`, `fr`, `de`, `pt`, `id`, `ms`, `tr`, `vi`, `it`, `nl`, `pl`, `sv`), falling back automatically to native `Typeface.SANS_SERIF` for non-Latin scripts (`bn`, `ar`, `ur`, `fa`, `ps`, `hi`, `ta`, `gu`, `mr`, `ne`, `si`, `th`, `zh-CN`, `zh-TW`, `ja`, `ko`, `ru`).
4. **Technical Codes (`TrxID`, `Url`, `ReaderKey`)**: Keeps `Typeface.MONOSPACE` / clean tabular readability with `Ui.ltr(...)` directional isolation even inside RTL layouts.

### Non-Latin Safety Verification (`canRenderCleanly`)
- Checks character code points (`U+024F` Latin Extended-B and Latin Extended Additional `U+1E00..U+1EFF` for Vietnamese, plus ASCII digits/symbols).
- Also runs runtime `Paint.hasGlyph()` verification when the platform glyph table is loaded (e.g., on real Android devices), and fails safe to system `SANS_SERIF` whenever any character falls outside Latin/ASCII.
- Verified automatically by `Phase232UiAndAnimationTest.typographyFallsBackSafelyForNonLatinScriptsAndUsesBundledFontsForLatin` across `en`, `bn`, and `ar`.

---

## 3. Application Coverage

`NexoraTypography.applyToTree(root, ctx)` is invoked during:
- `MainActivity.onCreate()` on the root layout (covering Splash, Shutdown, Onboarding, Dashboard, Transactions, Settings, and Bottom Navigation)
- `MainActivity.refreshHome()`, `refreshTransactions()`, `refreshSettings()`
- `GlowStyleHelper.styleDialog(...)` for every AlertDialog (`showLanguageDialog`, `showThemeDialog`, `showProjectDialog`, `showDetails`, `showAboutDialog`, `projectOptions`, `confirmDelete`, `confirmClear`, `showAutostartHelp`, `tamper`)
- `SmsAdapter.onBindViewHolder(...)` for dynamic transaction cards
