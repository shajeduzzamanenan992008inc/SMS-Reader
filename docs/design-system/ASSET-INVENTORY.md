# Asset Inventory — NexOra-SMS-Reader

Complete file-level inventory of every visual asset, icon resource, vector graphic, animation, and styling token discovered in the repository across `assets/`, `android/`, and `app/src/main/res/`. Original source assets under `assets/` and `android/` remain untouched at their checked-in paths.

## 1. Repository Root Art Pack (`assets/` — 35 files + `README-usage.md`)

| Relative Path | Type | Dimensions / ViewBox | Motion | Role | Classification | App Usage / Reason if Unused |
|---|---|---|---|---|---|---|
| `assets/banner.svg` | Animated SVG | `1280x400` | Animated SMIL | README Hero Banner | Official Brand Asset | Embedded in `README.md` hero; desktop GitHub header too wide for mobile launcher |
| `assets/banner.png` | Raster PNG | `2560x800` | Static | Hero Banner Raster Fallback | Official Brand Asset | Non-SVG / chat preview fallback |
| `assets/logo.svg` | Animated SVG | `512x512` | Animated SMIL | Animated Brand Emblem | Official Brand Asset | Geometry adapted into `app/src/main/res/drawable/ic_logo.xml` & `ic_logo_fg.xml`; embedded in `README.md` |
| `assets/logo.png` | Raster PNG | `1024x1024` | Static | Brand Emblem Raster | Official Brand Asset | Master raster emblem |
| `assets/logo-wordmark.svg` | Animated SVG | `820x250` | Animated SMIL | Horizontal OMEGA NEX-ORA Lockup | Official Brand Asset | Embedded in `README.md` header |
| `assets/logo-wordmark.png` | Raster PNG | `1640x500` | Static | Wordmark Raster Fallback | Official Brand Asset | Raster fallback for static renderers |
| `assets/social-preview.svg` | Animated SVG | `1280x640` | Animated SMIL | Social / OpenGraph Preview | Official Brand Asset | GitHub social preview vector master |
| `assets/social-preview.png` | Raster PNG | `1280x640` | Static | Social Preview Raster | Official Brand Asset | Uploadable GitHub Social Preview |
| `assets/badges.svg` | Animated SVG | `616x42` | Animated SMIL | Capability Strip Badges | Official Brand Asset | Embedded in `README.md` |
| `assets/typing.svg` | Animated SVG | `900x68` | Animated SMIL | Tagline Typewriter Banner | Official Brand Asset | Embedded in `README.md` Overview & copy extracted to `splash_tagline` |
| `assets/divider.svg` | Animated SVG | `1200x44` | Animated SMIL | Subtle Horizon Divider | Official Brand Asset | Embedded in `README.md` |
| `assets/divider-pulse.svg` | Animated SVG | `1200x64` | Animated SMIL | Pulsing Energy Divider | Official Brand Asset | Embedded in `README.md` |
| `assets/footer.svg` | Animated SVG | `1200x240` | Animated SMIL | README Visual Footer | Official Brand Asset | Embedded in `README.md` footer |
| `assets/features.svg` | Animated SVG | `1200x516` | Animated SMIL | Feature Grid Illustration | Official Brand Asset | Embedded in `README.md` |
| `assets/architecture.svg` | Animated SVG | `1200x370` | Animated SMIL | Trust Boundary Illustration | Official Brand Asset | Embedded in `README.md` |
| `assets/sms-stream.svg` | Animated SVG | `800x480` | Animated SMIL | Illustrative SMS Filter Stream | Reference Artwork | Embedded in `README.md`; color/pill tokens guided `item_sms.xml` |
| `assets/app-preview.svg` | Animated SVG | `360x700` | Animated SMIL | Mobile App Concept Mockup | Reference UI Mockup | Embedded in `README.md`; primary palette, pulse, and animation curve extracted into Android app |
| `assets/favicon.svg` | Animated SVG | `64x64` | Animated SMIL | Web Favicon Vector | Web Asset | Not used in Android APK; web favicon only |
| `assets/favicon.ico` | Multi-res ICO | `16/32/48` | Static | Browser Shortcut Icon | Web Asset | Not used in Android APK; web favicon only |
| `assets/favicon-16.png` | Raster PNG | `16x16` | Static | Web Favicon 16px | Web Asset | Web favicon only |
| `assets/favicon-32.png` | Raster PNG | `32x32` | Static | Web Favicon 32px | Web Asset | Web favicon only |
| `assets/favicon-48.png` | Raster PNG | `48x48` | Static | Web Favicon 48px | Web Asset | Web favicon only |
| `assets/icon-192.png` | Raster PNG | `192x192` | Static | Web / PWA App Icon 192px | Official Brand Asset | Embedded in `README.md` feature card; Android uses mipmaps instead |
| `assets/icon-512.png` | Raster PNG | `512x512` | Static | Web / PWA App Icon 512px | Official Brand Asset | Web manifest icon; Android uses mipmaps instead |
| `assets/apple-touch-icon.png` | Raster PNG | `180x180` | Static | iOS Web Clip Icon | Web Asset | iOS/Safari only; not used in Android APK |
| `assets/headers/features.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Features | Official Brand Asset | Embedded in `README.md` |
| `assets/headers/how-it-works.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — How It Works | Official Brand Asset | Embedded in `README.md` |
| `assets/headers/security.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Security | Official Brand Asset | Embedded in `README.md` |
| `assets/headers/download.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Download | Official Brand Asset | Embedded in `README.md` |
| `assets/headers/installation.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Installation | Official Brand Asset | Embedded in `README.md` |
| `assets/headers/setup.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Setup | Official Brand Asset | Linked in `docs/design-system/ASSET-USAGE-MAP.md` |
| `assets/headers/usage.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Usage | Official Brand Asset | Embedded in `README.md` |
| `assets/headers/roadmap.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Roadmap | Official Brand Asset | Embedded in `README.md` |
| `assets/headers/contributing.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — Contributing | Official Brand Asset | Documented in inventory; no Contributing section yet |
| `assets/headers/license.svg` | Animated SVG | `1200x84` | Animated SMIL | Section Header — License | Official Brand Asset | Documented in inventory; License section lives under Roadmap & Governance |

## 2. Official Android Icon Pack (`android/` — 32 files)

| Relative Path | Type | Dimensions | Role | App Deployment Status |
|---|---|---|---|---|
| `android/ic_launcher-playstore.png` | Raster PNG | `512x512` | Play Store Console Icon | Preserved at `android/`; embedded in `README.md` |
| `android/source/icon-background.svg` | Vector SVG | `432x432` | Adaptive Background Master | Preserved; radial dark obsidian-teal layer `#030A0D`–`#0D3A47` |
| `android/source/icon-foreground.svg` | Vector SVG | `432x432` | Adaptive Foreground Master | Preserved & ported to `app/src/main/res/drawable/ic_logo.xml` & `ic_logo_fg.xml` |
| `android/source/icon-monochrome.svg` | Vector SVG | `432x432` | Adaptive Monochrome Master | Preserved & paired with Android 13+ monochrome mipmaps |
| `android/res/mipmap-anydpi-v26/ic_launcher.xml` | Adaptive XML | AnyDPI | Standard Adaptive Launcher | Deployed into `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` |
| `android/res/mipmap-anydpi-v26/ic_launcher_round.xml` | Adaptive XML | AnyDPI | Round Adaptive Launcher | Deployed into `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml` |
| `android/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher*.png` | Raster PNG (20 files) | `48px`–`432px` | Legacy + Adaptive PNG layers | Deployed into `app/src/main/res/mipmap-{mdpi..xxxhdpi}/` |
| `android/optional-themed-icon/res/mipmap-anydpi-v33/ic_launcher*.xml` | Adaptive v33 XML (2 files) | AnyDPI | Android 13+ Material You Monotone Launcher | Deployed into `app/src/main/res/mipmap-anydpi-v33/` |
| `android/optional-themed-icon/res/mipmap-{mdpi..xxxhdpi}/ic_launcher_monochrome.png` | Raster PNG (5 files) | `108px`–`432px` | Monochrome Tint Layer | Deployed into `app/src/main/res/mipmap-{mdpi..xxxhdpi}/` |

## 3. Compiled Android Application Resources (`app/src/main/res/`)

- **Vector & Shape Drawables (`app/src/main/res/drawable/` — 26 XML files)**:
  - Brand & Empty State: `ic_logo.xml`, `ic_logo_fg.xml`, `ic_empty_inbox.xml`
  - Navigation & Action Icons: `ic_home.xml`, `ic_sms.xml`, `ic_person.xml`, `ic_sync.xml`, `ic_search.xml`, `ic_chevron.xml`, `ic_bolt.xml`, `ic_palette.xml`, `ic_language.xml`, `ic_key.xml`, `ic_info.xml`
  - Surface Containers & Pills: `bg_hero.xml`, `bg_glass_pill.xml`, `bg_icon_tile.xml`, `bg_status_pill.xml`, `bg_chip_glass.xml`, `bg_input.xml`, `bg_search.xml`, `bg_error.xml`, `bg_dot.xml`, `bg_nav.xml`, `bg_sync.xml`, `bg_btn_tint.xml`
- **Motion Resources (`app/src/main/res/anim/` — 4 XML files)**:
  - `nexora_dialog_enter.xml`, `nexora_dialog_exit.xml`, `nexora_enter_fade_slide.xml`, `nexora_exit_fade.xml`
- **Adaptive Selectors (`app/src/main/res/color/` — 4 XML files)**:
  - `ios_chip_bg.xml`, `ios_chip_text.xml`, `ios_switch_track.xml`, `ios_tab.xml`
- **Themed Color & Style Definitions**:
  - `values/attrs.xml`, `values/colors.xml`, `values/themes.xml`
  - `values-night/colors.xml`, `values-night/themes.xml`, `values-v31/themes.xml`
- **Layouts & Menus**:
  - `activity_main.xml`, `layout_login.xml`, `page_home.xml`, `page_sms.xml`, `page_settings.xml`, `item_sms.xml`, `item_project.xml`, `dialog_project.xml`, `menu/bottom_nav.xml`
