# Asset Usage Map — NexOra-SMS-Reader

Traceability matrix mapping source assets in `assets/` and `android/` to their adapted Android runtime resources (`app/src/main/res/`) and documentation references.

## 1. Source Asset -> Android App Adaptation Map

| Reference Source | Adapted App Resource(s) | Screens / Components Using It | Notes |
|---|---|---|---|
| `android/res/mipmap-*/*` | `app/src/main/res/mipmap-{anydpi-v26,mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/*` | Launcher Home Screen, App Info, Task Switcher | Byte-identical adaptive icon layers (`AndroidManifest.xml` `@mipmap/ic_launcher` & `@mipmap/ic_launcher_round`) |
| `android/optional-themed-icon/res/*` | `app/src/main/res/mipmap-anydpi-v33/*` + `ic_launcher_monochrome.png` | Android 13+ Dynamic Themed Icons | Automatically adapts when the user enables Material You themed icons |
| `android/source/icon-foreground.svg` & `assets/logo.svg` | `drawable/ic_logo.xml`, `drawable/ic_logo_fg.xml` | Splash Overlay (`activity_main.xml`), Onboarding (`layout_login.xml`), About Card (`page_settings.xml`), About Dialog | Hand-ported Android `VectorDrawable` preserving Cyan->Mint->Gold gradients and Shield+Bubble+Coin+Lock silhouette |
| `assets/app-preview.svg` | `values-night/colors.xml`, `bg_hero.xml`, `bg_glass_pill.xml`, `MotionHelper.java` | All screens (dark palette), Home Hero card, Floating Bottom Nav, Tab & Row transitions | Extracted Abyssal Obsidian-Teal palette, radial/linear hero backdrop, concentric beacon pulse, and `(0.16, 1, 0.3, 1)` motion curve |
| `assets/sms-stream.svg` | `drawable/bg_status_pill.xml`, `drawable/ic_empty_inbox.xml`, `layout/item_sms.xml` | Transactions List (`page_sms.xml`), SMS rows, Empty state | Coin-inspired provider accents (`RingView`, `SmsAdapter`), outlined pill badges, empty inbox illustration |
| `assets/architecture.svg` | `drawable/ic_key.xml`, `drawable/bg_icon_tile.xml`, `layout/dialog_project.xml` | Add/Edit Project Dialog, Settings Rows | Clean encrypted-endpoint badge & 3-field scoped dialog presentation |

## 2. README & Repository Documentation Assets (`assets/` & `android/`)

| Asset(s) | Used In | Reason Not Packaged in APK |
|---|---|---|
| `assets/banner.svg`, `assets/banner.png`, `assets/logo-wordmark.svg`, `assets/logo-wordmark.png`, `assets/typing.svg`, `assets/badges.svg` | `README.md` top header & overview | Wide desktop Markdown aspect ratios; Android app uses vector `ic_logo.xml` + native `TextView` headings |
| `assets/features.svg`, `assets/architecture.svg`, `assets/sms-stream.svg`, `assets/app-preview.svg` | `README.md` overview, UX, and architecture sections | Animated SMIL GitHub documentation graphics; native Canvas/RecyclerView renders live device data inside APK |
| `assets/divider.svg`, `assets/divider-pulse.svg`, `assets/footer.svg` | `README.md` section separators and footer | GitHub README layout ornaments |
| `assets/headers/*.svg` | `README.md` section banners (`features`, `how-it-works`, `security`, `download`, `installation`, `usage`, `roadmap`); `setup`, `contributing`, `license` documented in inventory | README header ribbons |
| `assets/social-preview.*`, `assets/favicon*`, `assets/icon-192.png`, `assets/icon-512.png`, `assets/apple-touch-icon.png` | GitHub / Web meta icons & `README.md` feature card (`icon-192.png`) | Android launcher uses density-bucketed `mipmap-*` resources instead of web favicons |
| `android/ic_launcher-playstore.png` | `README.md` feature card & Google Play Console listing | Store listing upload asset (512x512); not needed in `res/` |
