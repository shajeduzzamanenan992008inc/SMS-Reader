# NexOra Design System Specification

The unified design language of **NexOra-SMS-Reader** (`com.omega.nexora`), extracted from the official SVG/icon suite (`assets/` and `android/source/`) and engineered for Android 7.0–16 (`minSdk 24`–`targetSdk 36`), Material Design 3, Dark & Light themes, 30 languages, and RTL/LTR layouts.

## 1. Brand Identity Tokens

| Role | Semantic Token | Dark Value (`values-night`) | Light Value (`values`) | Source Precedence |
|---|---|---|---|---|
| **Canvas** | `nx_canvas_bg` | `#030A0D` | `#F2F8FA` | `banner.svg` / `icon-background.svg` |
| **Canvas Subtle** | `nx_canvas_subtle` | `#07202A` | `#E3F0F5` | `banner.svg` hero center glow |
| **Surface Card** | `nx_surface_card` | `#0A1F29` | `#FFFFFF` | `app-preview.svg` counter cards |
| **Surface Elevated** | `nx_surface_elevated` | `#0B2C36` | `#E9F4F8` | `app-preview.svg` transaction rows |
| **Card Border Stroke** | `nx_surface_stroke` | `#17414F` | `#CBE0E8` | `app-preview.svg` `stroke="#17414F"` |
| **Primary Brand (Cyan)** | `nx_primary_cyan` | `#22D3EE` | `#0284A8` | Official NexOra primary accent |
| **Secondary Brand (Mint)** | `nx_mint` | `#2DF5B0` | `#047857` | Official NexOra verified/online mint |
| **Accent Gold** | `nx_gold` | `#FFC247` | `#B45309` | Official NexOra payment coin gold |
| **Destructive / Offline** | `nx_error` | `#FB7185` | `#BE123C` | High-legibility crimson rose |
| **Text Primary** | `nx_text_primary` | `#E9FBFF` | `#06202A` | High-contrast ink on surface |
| **Text Secondary** | `nx_text_secondary` | `#B7DCE6` | `#284B59` | Body and helper text |
| **Text Muted** | `nx_text_muted` | `#8FB3BF` | `#527584` | Captions, timestamps, subtitles |

All primary, secondary, muted, and badge combinations maintain WCAG 2.1 AA+ contrast (`>= 4.5:1` for text, `>= 3:1` for graphical accents) across both themes.

## 2. Typography Scale

| Style | Size | Weight / Family | Letter Spacing / Settings | Usage |
|---|---|---|---|---|
| `IosLargeTitle` | `28sp` | Bold (`sans-serif`) | `-0.02` tracking | Screen titles (`Home`, `Transactions`, `Settings`) |
| `NxDisplayStat` | `28sp` | Bold (`sans-serif`) | `tnum` tabular figures | Today's count, Today's amount hero KPI |
| `NxHeroStat` | `18sp` | Bold (`sans-serif`) | `tnum` tabular figures | Secondary KPI counters & usage ring |
| `IosSectionHeader` | `12sp` | Bold (`sans-serif`) | `0.06` tracking, uppercase | Grouped settings sections |
| `IosRowTitle` | `15sp` | SemiBold (`sans-serif`) | `textAlignment="viewStart"` | Settings rows, transaction titles, project titles |
| `NxMonospaceToken` | `12sp`–`13sp` | Regular/Bold `monospace` | Forced LTR isolate in RTL | `TrxID`, masked URL hosts, reader keys |
| `IosRowSub` | `12sp`–`13sp` | Regular (`sans-serif`) | `lineSpacingExtra="2dp"` | Row subtitles & helper messages |

## 3. Shape, Elevation, Spacing & Strokes

- **Spacing Grid**: Base `4dp` / `8dp` spatial rhythm (`16dp` outer screen margins, `12dp` card gutter, `16dp` card internal padding).
- **Corner Radii**:
  - Hero Dashboard Card (`bg_hero.xml`): `22dp` corner radius with `1dp` cyan hairline stroke (`nx_hero_stroke`).
  - Content Cards (`IosCard`): `18dp` corner radius (`MaterialCardView` outlined with `1dp` `nx_surface_stroke` and `0dp` elevation in Dark mode, soft `1dp` stroke in Light mode).
  - Bottom Navigation Capsule (`bg_glass_pill.xml`): `28dp` corner radius, `1dp` glass stroke (`nx_nav_glass_stroke`), `8dp` elevation.
  - Input Fields & Search Bar (`bg_input.xml`, `bg_search.xml`): `14dp` radius, `1dp` stroke (`nx_input_stroke`).
  - Chips & Badges (`bg_status_pill.xml`, `IosChip`): `999dp` pill radius on tinted semantic containers (`nx_cyan_surface`, `nx_mint_surface`, `nx_gold_surface`, `nx_error_surface`).
- **Minimum Touch Targets**: Every clickable row, button, switch row, and primary CTA enforces at least `48dp` (`48dp`–`56dp` minHeight).

## 4. Redesigned Screen & Component Summary

- **Cold-Start Splash Overlay (`activity_main.xml`)**: Non-blocking (`clickable="false"`, `focusable="false"`) centered NexOra shield vector (`104dp`), title, and localized tagline that fades cleanly and respects `ANIMATOR_DURATION_SCALE = 0`.
- **Onboarding (`layout_login.xml`)**: Framed emblem showcase (`bg_icon_tile`), tagline, clear subtitle, cyan primary CTA button (`btnAddFirst`), and verified `BrandFooterView`.
- **Home Dashboard (`page_home.xml`)**: Greeting header + Sync CTA button, glowing status beacon pill (`dotStatus` + `tvStatus`), `bg_hero` overview card (`Today's Transactions` + `RingView` usage gauge + Used/Unused cards), 7-day `BarChartView`, Today's Amount card, Queued on Phone card, and error/permission banner.
- **Transactions (`page_sms.xml`, `item_sms.xml`)**: Search bar (`TrxID` or amount), horizontally scrollable filter chips (`All`, `Unused`, `Used`, `Pending`), localized plural counter, `RecyclerView` with outlined rows, left-aligned LTR isolated `TrxID`, color-coded status pills, and centered `emptyStateContainer` with `ic_empty_inbox` vector illustration.
- **Project Dialog (`dialog_project.xml`)**: Preserves the exact 3-input security contract (`Project name`, `Database URL`, `Reader Key`) with vector key hint icon, LTR technical input alignment, and inline `pbVerifying` spinner.
- **Settings (`page_settings.xml`, `item_project.xml`)**: Grouped Material cards for **Projects** (with dynamic connected/re-auth/paused pills), **Appearance** (Dark / Light / System selector with `ic_palette`), **Language** (30-language searchable picker with `ic_language`), **Permissions**, **Actions**, and **Interactive About Card** opening the branded About dialog.
- **Custom Views & Service Notification**: `RingView` and `BarChartView` dynamically read `@color/nx_*` resources per active DayNight theme; `KeepAliveService` notification accents use `R.color.nx_primary_cyan`.
