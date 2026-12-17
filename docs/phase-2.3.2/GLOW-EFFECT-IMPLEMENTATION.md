# Phase 2.3.2 Glow Component System Report

**Repository:** `shajeduzzamanenan992008inc/SMS-Reader` (`NexOra-SMS-Reader`)  
**Package:** `com.omega.nexora`  

---

## 1. Centralized Glow Engine (`GlowStyleHelper.java`)

All glowing UI affordances are styled consistently through `GlowStyleHelper.java` paired with Day/Night XML drawables so Dark mode displays deep-space neon cyan/blue illumination while Light mode remains clean, crisp, and high-contrast without washout.

| Component Type | Drawable / Helper | Visual & Interactive Treatment | Where Applied |
|---|---|---|---|
| **Glow Cards** | `GlowStyleHelper.applyGlowCard`, `GlowStyleHelper.startCardBorderGlowPulse`, `bg_hero.xml`, `IosCard` style | Animated border luminance sweep (`3400ms`, `#00E5FF` <-> `#00FFD1` in Dark; restrained oceanic cyan in Light), gradient surface (`#0D1426` dark), soft elevation | `heroCard` (Home hero), `cardLogin` (Onboarding), `cardUnused`, `cardUsed`, `cardAmount`, `cardPending`, `cardWeekly`, Settings & Transaction cards |
| **Glow Buttons** | `GlowStyleHelper.attachPressFeedback`, `nx_cta_bg` + `nx_aqua_glow` stroke (`bg_glow_button.xml` selector available) | Neon aqua/cyan outline, electric gradient/tint fill, press scale micro-feedback (`0.98f`), accessible >=48dp touch height | `btnAddFirst` (Onboarding), `btnSync` (Dashboard), Settings action buttons & rows (`btnAddProject`, `btnAllPerm`, `btnSyncNow`, `btnClear`, `btnShutdown`), dialog action buttons |
| **Glow Chips / Language Pills** | `bg_glow_chip.xml`, `bg_chip_glass.xml` | Translucent cosmic glass surface (`#140D1C34` / `#E6EAF7FF`) with cyan border rim and state-list selection indicator | `btnLangLogin`, `btnLangHome`, `btnLangSms`, filter chips (`chipAll`, `chipUnused`, `chipUsed`, `chipPending`) |
| **Glow Icons** | `bg_icon_tile.xml`, `MotionHelper.animateEmblemPop` | Subtle cyan halo rim on emblem tiles and active status icons (`ivLoginLogo`, `ivSyncIcon`, header language icons) | Onboarding, Dashboard, Settings, Dialog titles |
| **Glow Dividers** | `bg_glow_divider.xml` | Horizontal gradient fade divider (`transparent -> cyan tint -> transparent`) replacing flat solid separators | Settings section dividers (`cardAppearance`, `cardPermissions`, `cardActions`) |
| **Glow Inputs** | `bg_input.xml`, `bg_search.xml`, `GlowStyleHelper.attachInputFocusGlow` | Animated focus scale + border transition between idle border (`nx_input_stroke`) and focused electric cyan (`#00E5FF`), keyboard-safe contrast | `etSearch` (`page_sms.xml`), `etPName`, `etPUrl`, `etPKey` (`dialog_project.xml`), `etSearchLang` (`showLanguageDialog`) |
| **Glow Dialogs** | `bg_glow_dialog.xml`, `GlowStyleHelper.styleDialog`, `IosAlertDialog` | Translucent cosmic surface (`#0D1426` dark / `#FAFFFFFF` light) with cyan-blue illuminated border (`nx_dialog_glow_stroke`), animated enter/exit (`NxDialogAnimation`), full `NexoraTypography` tree pass + display title + `>=48dp` button feedback | Language picker, Theme picker, Project editor, Transaction details, About, Clear/Delete confirmations |
| **Glow Status Indicators** | `bg_status_pill.xml`, `bg_dot.xml`, `GlowStyleHelper.styleGlowPill`, `MotionHelper.startBeaconPulse` | Layered semantic status pill + icon/text label + optional beacon pulse when live (never color alone) | Online/Offline banner, Sync state, Permission pills, Transaction Unused/Used/Pending badges |

---

## 2. Color Palette Tokens (`values/colors.xml` & `values-night/colors.xml`)

| Token | Dark Mode (`values-night`) | Light Mode (`values`) | Purpose |
|---|---|---|---|
| `nx_cosmic_deep` | `#060913` | `#EEF5FA` | Base cosmic backdrop start/end |
| `nx_cosmic_navy` | `#0D1426` | `#DFEEF7` | Elevated cosmic surface & backdrop midpoint |
| `nx_electric_cyan` | `#00E5FF` | `#0284C7` | Primary neon border & action accent |
| `nx_neon_blue` | `#4D7CFF` | `#2563EB` | Secondary cosmic gradient & orbit accent |
| `nx_aqua_glow` | `#00FFD1` | `#059669` | Verified / healthy / active accent |
| `nx_purple_accent` | `#9B5CFF` | `#7C3AED` | Deep-space secondary radial orb |
| `nx_soft_white` | `#EAF7FF` | `#0F172A` | High-contrast star & foreground highlight |
| `nx_glow_stroke` | `#7000E5FF` | `#480284C7` | Card & button illuminated outline |
| `nx_dialog_glow_stroke` | `#9900E5FF` | `#660284C7` | Dialog frame illuminated outline |
