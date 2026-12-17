# NEX-ORA SMS Reader - asset pack

`assets/` holds self-contained animated SVGs (no JavaScript, no external fonts or images), so the animation plays in a GitHub README.
`android/` holds the launcher icon set for the Android app. Launcher icons cannot animate; the animated emblem is `assets/logo.svg` for README and web use.

## 1. README header

```html
<p align="center">
  <img src="docs/assets/banner.svg" alt="OMEGA NEX-ORA SMS Reader" width="100%">
</p>
<p align="center">
  <img src="docs/assets/typing.svg" alt="SMS & Payment Intelligence" width="760">
</p>
<p align="center">
  <img src="docs/assets/badges.svg" alt="Reader online, end-to-end encrypted, Android, SMS and payments">
</p>
<img src="docs/assets/divider.svg" alt="" width="100%">
```

## 2. Section skeleton

```html
<img src="docs/assets/headers/features.svg" alt="Features" width="100%">
<img src="docs/assets/features.svg" alt="Features" width="100%">

<img src="docs/assets/headers/how-it-works.svg" alt="How it works" width="100%">
<p align="center"><img src="docs/assets/sms-stream.svg" alt="SMS stream demo" width="720"></p>
<img src="docs/assets/architecture.svg" alt="Architecture" width="100%">

<img src="docs/assets/headers/security.svg" alt="Security" width="100%">
<p align="center"><img src="docs/assets/app-preview.svg" alt="App preview" width="300"></p>

<img src="docs/assets/headers/download.svg" alt="Download" width="100%">
<img src="docs/assets/headers/installation.svg" alt="Installation" width="100%">
<img src="docs/assets/headers/setup.svg" alt="Setup" width="100%">
<img src="docs/assets/headers/usage.svg" alt="Usage" width="100%">
<img src="docs/assets/headers/roadmap.svg" alt="Roadmap" width="100%">
<img src="docs/assets/headers/contributing.svg" alt="Contributing" width="100%">
<img src="docs/assets/headers/license.svg" alt="License" width="100%">

<img src="docs/assets/divider-pulse.svg" alt="" width="100%">
<img src="docs/assets/footer.svg" alt="NEX-ORA SMS Reader" width="100%">
```

## 3. File guide

| File | Use |
|---|---|
| `logo.svg`, `logo.png` | Square emblem: shield, SMS bubble being scanned, payment coin, lock. |
| `logo-wordmark.svg`, `.png` | Horizontal lockup. |
| `banner.svg`, `banner.png` | README hero (1280 x 400). |
| `social-preview.svg`, `.png` | GitHub social preview (1280 x 640). Upload the PNG in Settings > General > Social preview. |
| `favicon.svg`, `favicon.ico`, `favicon-16/32/48.png`, `icon-192/512.png`, `apple-touch-icon.png` | Web icons. |
| `sms-stream.svg` | Demo: messages scroll by, payment messages are found and turned into encrypted records. |
| `app-preview.svg` | Concept mock of the Android app screen. |
| `architecture.svg` | SMS inbox, Reader app, encrypted link across the repository boundary, Admin, reader key. |
| `features.svg`, `typing.svg`, `badges.svg` | Feature cards, typewriter tagline, status chips. |
| `divider.svg`, `divider-pulse.svg`, `footer.svg` | Dividers and footer. |
| `headers/*.svg` | Section headers: features, how-it-works, security, download, installation, setup, usage, roadmap, contributing, license. |

## 4. Android launcher icon

1. Copy everything in `android/res/` into `app/src/main/res/` (merge the folders).
2. In `AndroidManifest.xml`: `<application android:icon="@mipmap/ic_launcher" android:roundIcon="@mipmap/ic_launcher_round" ...>`
3. Play Store listing icon: `android/ic_launcher-playstore.png` (512 x 512).
4. Themed icon (Android 13+), optional: copy `android/optional-themed-icon/res/` as well. It needs `compileSdk 33` or newer.
5. Sources of the three layers are in `android/source/` (foreground, background, monochrome SVG).

## 5. Notes

- Wide assets work best with `width="100%"`. Use an `<img>` tag or Markdown `![alt](path.svg)`; inline SVG source pasted into a README is stripped by GitHub.
- On GitHub use relative paths. On PyPI or other sites that do not know your repo, use absolute raw URLs:
  `https://raw.githubusercontent.com/<user>/<repo>/<branch>/docs/assets/banner.svg` (public repo).
- Places that never animate SVG (chat link previews, some registries): use `logo.png`, `banner.png`, `social-preview.png`.
- Sample content: the messages, amounts and masked numbers in `sms-stream.svg`, the numbers in `app-preview.svg`, feature copy and
  architecture labels are placeholders. Plain text can be edited in the SVG; the title letters and banner text come from the generator.
- Regenerate: `python tools/build_assets.py out` (SVGs need only the standard library; PNG/ICO/Android export needs Playwright with Chromium and Pillow).
- In-app Android UI styling builds on these cosmic brand assets with `CosmicBackgroundView`, `GlowStyleHelper`, locally bundled `app/src/main/res/font/orbitron.ttf` + `inter.ttf` (`NexoraTypography`), and visible Language switcher pills across Onboarding (`btnLangLogin`), Dashboard (`btnLangHome`), Transactions (`btnLangSms`), and Settings (`rowLanguage`).

