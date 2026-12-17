# Theme Specification — NexOra-SMS-Reader

NexOra-SMS-Reader implements full **System Default**, **Dark**, and **Light** runtime theming via `AppCompatDelegate` (`Theme.Material3.DayNight.NoActionBar`) while maintaining a consistent NexOra brand identity.

## 1. Runtime Theme Control

- **Storage (`Prefs.java`)**: Key `"theme_mode"` (`ThemeManager.MODE_SYSTEM = "system"`, `ThemeManager.MODE_DARK = "dark"`, `ThemeManager.MODE_LIGHT = "light"`). Defaults to `MODE_SYSTEM` (`AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM`).
- **Controller (`ThemeManager.java`)**:
  - `ThemeManager.apply(Context)` is invoked at the start of `MainActivity.onCreate()` before `super.onCreate()` / `setContentView()`.
  - `ThemeManager.configureSystemBars(Activity)` configures `WindowInsetsControllerCompat` light/dark status & navigation bar icon appearance dynamically against `@color/nx_canvas_bg`.
- **Settings UI (`page_settings.xml` + `MainActivity.showThemeDialog()`)**:
  - Dedicated **Appearance -> Theme** row displays the localized active selection in `tvThemeValue` and opens a single-choice Material dialog (`theme_dialog_title`) with instant `recreate()` and preserved tab state.

## 2. Dual Palette Token Mapping

| Token | Light Mode (`values/colors.xml`) | Dark Mode (`values-night/colors.xml`) | Purpose |
|---|---|---|---|
| `nx_canvas_bg` | `#F2F8FA` | `#030A0D` | Root activity & splash canvas |
| `nx_canvas_subtle` | `#E3F0F5` | `#07202A` | Subtle layered backdrop |
| `nx_surface_card` | `#FFFFFF` | `#0A1F29` | Primary card container surface |
| `nx_surface_elevated` | `#E9F4F8` | `#0B2C36` | Nested tiles & elevated panels |
| `nx_surface_stroke` | `#CBE0E8` | `#17414F` | Outlined card border stroke (`1dp`) |
| `nx_separator` | `#D4E5EC` | `#17414F` | List dividers (`0.5dp`) |
| `nx_dialog_surface` | `#FFFFFF` | `#0A1F29` | AlertDialog window surface |
| `nx_nav_glass_bg` | `#F2FFFFFF` | `#EB06161C` | Floating bottom nav capsule |
| `nx_nav_glass_stroke` | `#CBE0E8` | `#4022D3EE` | Bottom nav capsule border |
| `nx_input_bg` | `#EDF5F8` | `#0B2A33` | EditText / search field fill |
| `nx_input_stroke` | `#C2DCE6` | `#17414F` | Input field border stroke |
| `nx_primary_cyan` | `#0284A8` | `#22D3EE` | Primary CTAs, active icons, bar highlight |
| `nx_on_primary` | `#FFFFFF` | `#030A0D` | Foreground text/icons on primary buttons |
| `nx_mint` | `#047857` | `#2DF5B0` | Online / connected / verified status |
| `nx_gold` | `#B45309` | `#FFC247` | Payment verification accent / amount KPI |
| `nx_error` | `#BE123C` | `#FB7185` | Offline, integrity alert, destructive actions |
| `nx_text_primary` | `#06202A` | `#E9FBFF` | Primary titles & stat figures |
| `nx_text_secondary` | `#284B59` | `#B7DCE6` | Body text & metadata |
| `nx_text_muted` | `#527584` | `#8FB3BF` | Subtitles, hints, captions |
| `nx_bar_inactive` | `#C5DCE5` | `#17414F` | Historical weekly bars in `BarChartView` |

## 3. Adaptive System Integration & 30-Language Compatibility

- **Android 12+ (`values-v31/themes.xml`)**: Disables abrupt double splash flicker while preserving `windowSplashScreenAnimatedIcon` (`@drawable/ic_logo`) and `@color/nx_canvas_bg`.
- **Android 13+ Dynamic Launcher (`mipmap-anydpi-v33/`)**: Uses authentic `ic_launcher_monochrome` layer from `android/optional-themed-icon/`.
- **30-Language & RTL Compatibility**: All new UI strings (`splash_tagline`, `section_appearance`, `row_theme_title`, `row_theme_sub`, `theme_dialog_title`, `theme_system`, `theme_dark`, `theme_light`, `toast_theme_updated`, `empty_sms_hint`, `about_dialog_title`, and 3 content descriptions) are translated across all 30 supported locales (`ar`, `ur`, `fa`, `ps` RTL included) with directional margins (`layout_marginStart`/`End`) and forced LTR isolation on technical tokens (`TrxID`, URLs, `৳` amounts).
