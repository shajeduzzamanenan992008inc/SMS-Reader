# Design Reference Catalog — NexOra-SMS-Reader

Visual inspection and design extraction from every primary SVG and icon asset in `assets/` and `android/source/`.

## 1. Visual Grammar Summary

Across all checked-in SVG sources (`assets/app-preview.svg`, `assets/banner.svg`, `assets/logo.svg`, `assets/features.svg`, `assets/sms-stream.svg`, `assets/architecture.svg`, `android/source/icon-foreground.svg`), the NexOra brand system combines **Deep Abyssal Obsidian-Teal surfaces** with **Electric Cyan (`#22D3EE`)**, **Verified Mint (`#2DF5B0`)**, and **Payment Coin Gold (`#FFC247`)** highlights.

| Visual Motif | Reference Source | Geometric / Chromatic Signature |
|---|---|---|
| **Shield + SMS + Coin + Lock Emblem** | `assets/logo.svg`, `android/source/icon-foreground.svg` | Outer shield (`M256,92 L378,128 V250 C378,330 330,386 256,424 C182,386 134,330 134,250 V128 Z`) in Cyan->Mint->Gold gradient; inner SMS speech bubble `#0B2C36`; bottom-right gold coin checkmark `#FFC247`; bottom padlock badge. |
| **Abyssal Gradient Hero** | `assets/app-preview.svg`, `assets/banner.svg`, `assets/features.svg` | Multi-stop vertical/radial backdrop (`#0D3A47` -> `#07202A` -> `#030A0D`) with fine luminous border stroke (`#17414F` or subtle cyan rim). |
| **Live Telemetry Cards** | `assets/app-preview.svg` (`rect rx=16`), `assets/features.svg` (`rect rx=18`) | Rounded `16dp`–`18dp` surface containers (`#0A1F29` / `#0B2A33`) framed by hairline `1dp` strokes (`#17414F`), strong tabular stat numbers (`26sp` bold), muted uppercase/caption labels (`#8FB3BF`). |
| **Beacon Listening Pulse** | `assets/app-preview.svg` (`cx=276 cy=94`, `cx=180 cy=224`) | Mint (`#2DF5B0`) live status dot with expanding concentric stroke pulse (`1.8s` cycle) + Cyan (`#22D3EE`) sonar wave. |
| **Payment Stream Cards** | `assets/sms-stream.svg`, `assets/app-preview.svg` | Coin checkmark medallion (`#FFC247` border on `#2A1C05` fill), bold title (`#E9FBFF`), monospace `TrxID` / account metadata (`#8FB3BF`), right-aligned amount pill (`#FFC247`), and mint security badge (`#2DF5B0` stroke on `#0F2E2A` fill). |
| **Motion Curve & Stagger** | `assets/app-preview.svg` (`keySplines="0.16 1 0.3 1"`) | Snappy exponential ease-out (`cubic-bezier(0.16, 1.0, 0.3, 1.0)`) sliding rows `16px -> 0px` with staggered cadence. |

## 2. Exact Typography & Metric Tokens Found in Reference Art

- **Sans-Serif Family**: Geometric grotesk stack (`Segoe UI`, `Roboto`, `Noto Sans`). In Android this maps cleanly to `sans-serif` with explicit tabular figures (`android:fontFeatureSettings="tnum"`) on numeric counters, currency displays, and timestamps.
- **Monospace Family**: Technical tokens (`TrxID`, masked phone/URL hosts, hex hashes) use Android `android:fontFamily="monospace"` paired with `Ui.ltr(...)` directional isolation for RTL locales.
- **Corner Radii**:
  - Cards & Containers: `16dp`–`20dp` (`rx="16"` / `rx="18"` in reference SVGs)
  - Floating Bottom Nav Capsule & Buttons: `24dp`–`28dp` pill radii
  - Inputs & Search Bars: `14dp`
  - Status & Security Badges: `999dp` / `14dp` full pill

## 3. Concept Mockup vs. Live Application Scope Boundary

The reference files `assets/app-preview.svg`, `assets/sms-stream.svg`, `assets/features.svg`, and `assets/typing.svg` contain illustrative marketing labels (such as `"End-to-end encrypted"`, `"128 SMS read"`, `"14 Payments"`, `"2,500.00"`). As documented in `README.md`:
- The live Android app preserves **truthful copy**: local **AES-256-GCM encryption at rest** via Android Keystore (`about_text`) and explicit **Online / Offline** status tied to real sync telemetry (`Prefs.lastOk` / `Prefs.lastError`).
- `dialog_project.xml` retains strictly the Phase 2.2 3-field security contract (`Project Name`, `Database URL`, `Reader Key`) without re-introducing spoofed filters.
- Zero live device telemetry is faked on screen; empty states render an explicit `ic_empty_inbox` illustration and localized helper hint (`empty_sms_hint`).
