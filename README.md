<a id="readme-top"></a>

<div align="center">

<img src="./assets/banner.svg" alt="NexOra-SMS-Reader animated hero banner" width="100%" />

<br />

<img src="./assets/logo-wordmark.svg" alt="NexOra SMS Reader wordmark" width="560" />

<h1>NexOra-SMS-Reader</h1>

<p>
  <strong>Android SMS Intake · Mobile Financial Service Payment Reader</strong><br />
  <em>Read Locally. Route Precisely. Fail Closed.</em>
</p>

<p><sub><strong>ANDROID READER · PAYMENT CLASSIFICATION · PROJECT OWNERSHIP · ENCRYPTED LOCAL STORAGE</strong></sub></p>

<p>
  <img src="./assets/badges.svg" alt="Android SMS intake, AES-256-GCM local storage, Android and payment processing badges" />
</p>

<p>
  <img src="https://img.shields.io/badge/PLATFORM-Android%2024%2B-22D3EE?style=for-the-badge&labelColor=07111F&logo=android&logoColor=22D3EE" alt="Android 24 and newer" />
  <img src="https://img.shields.io/badge/LANGUAGE-Java%2017-4D7CFF?style=for-the-badge&labelColor=07111F&logo=openjdk&logoColor=4D7CFF" alt="Java 17" />
  <img src="https://img.shields.io/badge/BUILD-Gradle%209.9.4-3FFFA0?style=for-the-badge&labelColor=07111F&logo=gradle&logoColor=3FFFA0" alt="Gradle 9.9.4" />
  <img src="https://img.shields.io/badge/STORAGE-AES--256--GCM-FFC247?style=for-the-badge&labelColor=07111F" alt="AES 256 GCM local encrypted storage" />
</p>

<p>
  <a href="#overview"><strong>Overview</strong></a> ·
  <a href="#feature-highlights"><strong>Features</strong></a> ·
  <a href="#flowchart-atlas"><strong>Flowcharts</strong></a> ·
  <a href="#architecture"><strong>Architecture</strong></a> ·
  <a href="#quick-start"><strong>Build</strong></a> ·
  <a href="#security-and-privacy"><strong>Security</strong></a> ·
  <a href="#known-integration-gates"><strong>Integration Gates</strong></a> ·
  <a href="#design-system--asset-reference"><strong>Design System</strong></a> ·
  <a href="#visual-identity-and-assets"><strong>Assets</strong></a>
</p>

</div>

<table align="center">
  <tr>
    <td align="center">📩<br /><sub><strong>SMS INTAKE</strong><br />Broadcast + Inbox fallback</sub></td>
    <td align="center">৳<br /><sub><strong>PAYMENT PARSING</strong><br />bKash · Nagad · Rocket</sub></td>
    <td align="center">🔐<br /><sub><strong>LOCAL PROTECTION</strong><br />AES-256-GCM</sub></td>
    <td align="center">🧭<br /><sub><strong>STRICT ROUTING</strong><br />Single-project ownership</sub></td>
    <td align="center">🌐<br /><sub><strong>SCOPED SYNC</strong><br />Authenticated contract required</sub></td>
  </tr>
</table>

<table align="center">
  <tr>
    <td align="center"><h3>68</h3><sub>root design &amp;<br />icon assets</sub></td>
    <td align="center"><h3>52</h3><sub>production Java<br />classes</sub></td>
    <td align="center"><h3>20</h3><sub>Java unit test<br />classes</sub></td>
    <td align="center"><h3>192</h3><sub>engineering<br />documents</sub></td>
    <td align="center"><h3>7</h3><sub>Supabase SQL<br />migrations</sub></td>
    <td align="center"><h3>30</h3><sub>implemented<br />UI languages</sub></td>
  </tr>
</table>

<p align="center"><img src="./assets/divider-pulse.svg" alt="" width="100%" /></p>

<details>
<summary><strong>Full table of contents</strong></summary>

1. [Overview](#overview) · [Project Identity](#project-identity) · [Core Principles](#core-principles)
2. [Feature Highlights](#feature-highlights) · [Dashboard and Reader UX](#dashboard-and-reader-ux)
3. [Quick Start](#quick-start) · [Prerequisites](#prerequisites) · [Build and Run](#build-and-run)
4. [Flowchart Atlas](#flowchart-atlas)
5. [Architecture](#architecture) · [System Layers](#system-layers) · [Repository Boundary](#repository-boundary)
6. [SMS Intake and Payment Parsing](#sms-intake-and-payment-parsing) · [Supported Providers](#supported-providers) · [Rejection Rules](#rejection-rules)
7. [Project Routing and Ownership](#project-routing-and-ownership) · [SIM and Provider Filters](#sim-and-provider-filters)
8. [Local Storage and Credential Protection](#local-storage-and-credential-protection) · [Migration](#legacy-storage-migration)
9. [Backend Contract and Synchronization](#backend-contract-and-synchronization) · [Firebase Rules](#firebase-realtime-database-rules) · [Supabase Schema Track](#supabase-schema-track)
10. [Security and Privacy](#security-and-privacy) · [Android Permissions](#android-permissions)
11. [Localization](#localization)
12. [Build, Tests and CI](#build-tests-and-ci) · [Verification Boundaries](#verification-boundaries)
13. [Known Integration Gates](#known-integration-gates) · [Owner Actions](#owner-actions-before-production)
14. [Repository Layout](#repository-layout) · [Documentation](#documentation)
15. [Design System & Asset Reference](#design-system--asset-reference) · [Visual Identity and Assets](#visual-identity-and-assets) · [Complete Asset Index](#complete-asset-index)
16. [Deployment and Release](#deployment-and-release) · [Troubleshooting](#troubleshooting)
17. [Roadmap and Governance](#roadmap-and-governance) · [License](#license-and-attribution)

</details>

<p align="center"><img src="./assets/divider.svg" alt="" width="100%" /></p>

## Overview

<p align="center"><img src="./assets/typing.svg" alt="NexOra SMS and payment intelligence animated tagline" width="760" /></p>

**NexOra-SMS-Reader** is a native Android application that watches supported mobile financial service (MFS) SMS senders, identifies incoming-credit notifications, extracts validated payment fields, assigns each record to at most one configured project, and protects retained local data with Android Keystore-backed encryption.

The canonical Android implementation is **Java 17 with AndroidX and Material Components**, not Kotlin/Jetpack Compose. The UI is an Android Views application with Home, Transactions, and Settings sections. The repository also contains Firebase Realtime Database rules, a trusted-server owner bootstrap script, Supabase SQL migrations, security/test scripts, and engineering reports.

> [!IMPORTANT]
> Local capture, `PAYMENT_ONLY` parsing, single-project ownership, encrypted Room + Keystore storage, encrypted Supabase Auth session management (`SupabaseAuthManager`), read-only Reader Key preflight checks, deep PostgreSQL schema validation (`schema_version = 7`), payload sanitization, and fail-closed authorization logic are all implemented and verified offline in the repository. **Live cloud synchronization, live Supabase Cloud project provisioning, and physical dual-SIM OEM hardware QA have NOT been executed in this container** and require owner deployment of migrations `0001`–`0007`, production `Brand.CERT` pinning, and release keystore signing. See [Known Integration Gates](#known-integration-gates).

### Project Identity

| Property | Value |
|---|---|
| **Product name** | NexOra-SMS-Reader |
| **Package / application ID** | `com.omega.nexora` |
| **Build version** | `1.2` (`versionCode 3`, matching `app/build.gradle` and `about_text`) |
| **About-screen label** | `v1.2` (synchronized with `app/build.gradle`) |
| **Category** | Android SMS Reader / MFS Payment Intake |
| **Supported providers** | bKash · Nagad · Rocket (including Rocket/DBBL sender patterns) |
| **Android** | `minSdk 24` · `compileSdk 36` · `targetSdk 36` |
| **Language** | Java 17 |
| **UI** | Android Views · AndroidX AppCompat · Material Components · RecyclerView |
| **Build system** | Android Gradle Plugin `9.5.3` · Gradle Wrapper `9.9.4` |
| **Local encryption** | Android Keystore-backed AES-256-GCM |
| **Remote data contract** | Firebase Realtime Database REST, project-scoped payment path (requires authenticated scoped credentials) |
| **Additional schema track** | Supabase PostgreSQL migrations with RLS and immutable payment facts |
| **Founder & Builder** | Shajeduzzaman Enan |
| **Repository** | [`SMS-Reader`](https://github.com/shajeduzzamanenan992008inc/SMS-Reader) (public) |

### Core Principles

| Principle | Implementation meaning |
|---|---|
| **Local-first capture** | SMS intake and classification happen on the Android device. |
| **Provider allowlist** | Only the supported bKash, Nagad, and Rocket sender patterns enter payment parsing. |
| **Credit-only classification** | Incoming credits are eligible; OTP/PIN/auth, debit, failed, reversed, and promotional messages are rejected. |
| **Single-project ownership** | A payment is assigned only when exactly one active project matches. Zero or multiple matches fail closed. |
| **Encryption at rest** | Local history and project credentials use separate Android Keystore-backed AES-256-GCM files. |
| **Payload minimization** | Outbound payload builders prohibit raw SMS body, OTP, PIN, and authentication-code fields. |
| **Server-side authorization** | A Reader Key alone is not treated as authorization to write payment data. |
| **Fail-closed behavior** | Missing scoped credentials, invalid release identity, tampered storage, or ambiguous ownership blocks upload. |

<p align="center"><img src="./assets/features.svg" alt="NexOra-SMS-Reader feature overview" width="100%" /></p>

<p align="center"><img src="./assets/headers/features.svg" alt="Features" width="100%" /></p>

## Feature Highlights

<table>
  <tr>
    <td align="center" valign="top" width="33%"><img src="./assets/logo.svg" alt="NexOra shield emblem" width="82" /><br /><strong>Supported SMS Intake</strong><br /><sub>SMS_RECEIVED receiver plus a READ_SMS Inbox fallback for devices that miss broadcasts.</sub></td>
    <td align="center" valign="top" width="33%"><img src="./assets/icon-192.png" alt="NexOra app icon" width="82" /><br /><strong>Payment Classification</strong><br /><sub>Provider detection, Bangla digit normalization, TrxID extraction, amount validation, and credit-only parsing.</sub></td>
    <td align="center" valign="top" width="33%"><img src="./android/ic_launcher-playstore.png" alt="NexOra Android launcher icon" width="82" /><br /><strong>Encrypted Local History</strong><br /><sub>Android Keystore AES-256-GCM storage with authenticated read-back and tamper fail-closed behavior.</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><strong>Project Routing</strong><br /><sub>SIM and provider filters with ASSIGNED, UNASSIGNED, AMBIGUOUS, and LEGACY_UNVERIFIED states.</sub></td>
    <td align="center" valign="top"><strong>Scoped Payment Contract</strong><br /><sub>Whitelisted fields, project ID binding, integrity seal, and server-side immutable financial facts.</sub></td>
    <td align="center" valign="top"><strong>Multilingual &amp; Themed UI</strong><br /><sub>30 translated languages, full RTL support (ar/ur/fa/ps), and System/Dark/Light NexOra themes.</sub></td>
  </tr>
</table>

### Dashboard and Reader UX

<p align="center"><img src="./assets/app-preview.svg" alt="Illustrative NexOra-SMS-Reader concept artwork (not a live device screenshot)" width="360" /></p>

The redesigned app contains a non-blocking cold-start splash overlay, onboarding screen, and three bottom-navigation destinations:

| Screen | Capabilities present in source |
|---|---|
| **Onboarding** | Animated emblem card on **CosmicBackgroundView**, glowing primary CTA button, and visible header **Language pill** (`btnLangLogin`) opening the searchable 30-language selector immediately on first launch. |
| **Home** | Greeting header in Orbitron/script-safe display type + visible **Language pill** (`btnLangHome`) + spinning **Sync** CTA, animated status beacon, glowing cosmic overview card (`Today’s Transactions` + `RingView` gauge), animated KPI counters, 7-day `BarChartView`, Today's Amount, pending local queue count, last-sync status, and error banners. |
| **Transactions** | Visible header **Language pill** (`btnLangSms`), glow-focused search by TrxID or amount, All/Unused/Used/Pending chips, staggered outlined transaction rows with semantic pills, empty-inbox vector state, glow detail modal, and copy TrxID action. |
| **Settings** | Project list, 3-field add/re-auth/edit dialog with verification spinner, Appearance selector (Dark / Light / System), searchable 30-language picker, **Reduce Motion** toggle (`swReducedMotion`), SMS/battery/notification permissions, keep-alive switch, Sync Now, Clear History, and interactive About card. |

<p align="center"><img src="./assets/sms-stream.svg" alt="Illustrative payment SMS filtering animation; sample values are not live data" width="100%" /></p>

> **Illustration & screenshot notice:** `assets/app-preview.svg` and `assets/sms-stream.svg` are conceptual vector illustrations whose sample numbers and masked phone numbers are illustrative placeholders. Live hardware/emulator screenshots are not captured in the headless build container (marked `NOT VERIFIED` in `docs/phase-2.3.2/VISUAL-QA-REPORT.md`).

---

<p align="center"><img src="./assets/headers/installation.svg" alt="Installation" width="100%" /></p>

## Quick Start

### Prerequisites

| Requirement | Version / note |
|---|---|
| **JDK** | JDK 21 for the Gradle / Android 16 Robolectric toolchain |
| **Java source compatibility** | Java 17 |
| **Android SDK** | Platform / Build Tools suitable for SDK 36 |
| **Gradle** | Use the checked-in Wrapper (`9.9.4`) |
| **Android Gradle Plugin** | `9.5.3` |
| **IDE** | Android Studio with SDK 36 support (recommended) |
| **Device** | Android 7.0 / API 24 or newer; SMS and telephony behavior requires a real telephony-capable device or suitable emulator setup |

### Build and Run

**1. Clone the repository**

```bash
git clone https://github.com/shajeduzzamanenan992008inc/SMS-Reader.git
cd SMS-Reader
```

**2. Configure JDK 21 and Android SDK**

```bash
# Linux / macOS — adjust these paths for your installation
export JAVA_HOME="/path/to/jdk-21"
export ANDROID_HOME="/path/to/android-sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
```

```powershell
# Windows PowerShell — adjust these paths
$env:JAVA_HOME = "C:\Path\To\jdk-21"
$env:ANDROID_HOME = "C:\Path\To\Android\Sdk"
$env:Path = "$env:JAVA_HOMEin;$env:ANDROID_HOME\platform-tools;$env:Path"
```

**3. Run tests and lint**

```bash
./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain
./gradlew :app:lintDebug --no-daemon --max-workers=1 --console=plain
```

**4. Assemble a debug APK**

```bash
./gradlew :app:assembleDebug --no-daemon --max-workers=1 --console=plain
```

Output (when successful):

```text
app/build/outputs/apk/debug/app-debug.apk
```

**5. Compile the minified release variant (unsigned unless release signing is wired)**

```bash
./gradlew :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 --no-daemon --max-workers=1 --console=plain
```

> [!WARNING]
> `app/build.gradle` defines both `debugConfig` and `signingConfigs.release` and fails closed with `RELEASE_SIGNING_NOT_CONFIGURED` if `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, or `KEY_PASSWORD` is missing. In GitHub Actions, `.github/workflows/android-release.yml` requires all four `ANDROID_UPLOAD_*` secrets for `signed_release` (and supports manual `build_mode: test_apk` for debug-signed test APKs). Production release signing remains blocked until owner-provided upload secrets and `Brand.CERT` certificate pinning are configured.

## Flowchart Atlas

Every flowchart below is derived from the checked-in Java, Firebase rules, SQL migrations, or CI configuration. The source diagrams use stable edge IDs and animated dashed route classes in the same visual style as the supplied OMEGA NEX-ORA README reference. **Explicit rejection / “No” branches remain static** so that denied paths are visually distinct from active processing routes.

**Visual palette:** cyan = primary route, blue = processing, violet = decision, emerald = successful state / data, crimson = rejected or fail-closed, amber = warning / future integration gate.

**Animation compatibility:** the Mermaid source uses `classDef` route animation (`stroke-dasharray` + `animation:dash`) directly in Markdown as the single source of truth; referenced external `.gif` flowchart renders do not exist in the repository.

| # | Diagram | Area |
|---|---|---|
| **01** | [System Context & Trust Boundaries](#flowchart-01-system-context-trust-boundaries) | Architecture |
| **02** | [SMS Capture & Inbox Recovery](#flowchart-02-sms-capture-inbox-recovery) | SMS Intake |
| **03** | [Payment Classification & Sensitive-Message Rejection](#flowchart-03-payment-classification-sensitive-message-rejection) | SMS Intake |
| **04** | [Strict Single-Project Routing](#flowchart-04-strict-single-project-routing) | Project Isolation |
| **05** | [Encrypted Local Storage & Legacy Migration](#flowchart-05-encrypted-local-storage-legacy-migration) | Storage & Credentials |
| **06** | [Reader-Key Setup vs Checked-in Firebase Rules](#flowchart-06-reader-key-setup-vs-checked-in-firebase-rules) | Integration Gate |
| **07** | [Fail-Closed Synchronization Gate](#flowchart-07-fail-closed-synchronization-gate) | Backend & Sync |
| **08** | [Sanitized Project-Scoped Payment Write & Acknowledgement](#flowchart-08-sanitized-project-scoped-payment-write-acknowledgement) | Backend & Sync |
| **09** | [Firebase Membership, Roles & Owner Bootstrap](#flowchart-09-firebase-membership-roles-owner-bootstrap) | Backend & Sync |
| **10** | [Foreground Monitoring & Boot Lifecycle](#flowchart-10-foreground-monitoring-boot-lifecycle) | Android Application |
| **11** | [Bengali / English Runtime Language Switching](#flowchart-11-bengali-english-runtime-language-switching) | Android Application |
| **12** | [Build, Test, CI & Release Verification](#flowchart-12-build-test-ci-release-verification) | Build & Release |

<p align="center"><a href="#readme-top">↑ Back to top</a></p>

### Flowchart 01: System Context & Trust Boundaries

*The Android Reader captures and classifies locally; the current upload path is conditional on a separate authenticated project contract.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart LR
    OWNER["Device Owner"] f01e01@--> DEVICE["Android Device<br/>SMS inbox"]
    DEVICE f01e02@--> APP["NexOra-SMS-Reader<br/>Java · AndroidX Views"]
    APP f01e03@--> LOCAL[("Android Keystore<br/>Encrypted local files")]
    APP f01e04@--> GATE{"Project-scoped auth<br/>available?"}
    GATE f01e05@-->|"Yes"| API["Firebase RTDB<br/>project-scoped payments"]
    GATE f01e06@-->|"No"| BLOCK["Fail closed<br/>no payment write"]
    ADMIN["Trusted Admin / bootstrap"] f01e07@--> API
    class OWNER,DEVICE,APP nxCore;
    class LOCAL nxData;
    class GATE nxDecision;
    class API nxSuccess;
    class ADMIN nxExternal;
    class BLOCK nxDanger;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f01e01,f01e02,f01e03,f01e04,f01e07 nxAnimated;
    class f01e05 nxAnimatedGreen;
    class f01e06 nxStaticRed;
```

### Flowchart 02: SMS Capture & Inbox Recovery

*Broadcast capture and the optional Inbox fallback converge on the same provider/parser pipeline.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    START(["Incoming SMS"])
    START f02e01@--> BROADCAST["SMS_RECEIVED<br/>SmsReceiver"]
    START f02e02@--> FALLBACK["Inbox safety-net scan<br/>READ_SMS · first scan: 3 days"]
    BROADCAST f02e03@--> EXTRACT["Extract sender, body,<br/>timestamp and SIM slot"]
    FALLBACK f02e04@--> EXTRACT
    EXTRACT f02e05@--> PROVIDER{"Supported sender?"}
    PROVIDER f02e06@-->|"Yes"| NORMALIZE["Normalize Unicode<br/>and Bangla digits"]
    PROVIDER f02e07@-->|"No"| IGNORE(["Ignore unsupported sender"])
    NORMALIZE f02e08@--> PARSE["SmsParser.parse()"]
    class START,BROADCAST,FALLBACK nxCore;
    class EXTRACT,NORMALIZE,PARSE nxProcess;
    class PROVIDER nxDecision;
    class IGNORE nxDanger;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f02e01,f02e02,f02e03,f02e04,f02e05,f02e06,f02e08 nxAnimated;
    class f02e07 nxStaticRed;
```

### Flowchart 03: Payment Classification & Sensitive-Message Rejection

*The parser accepts supported incoming credit messages with a valid TrxID and amount; OTP, PIN, debit, failure and promotional content are rejected.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    RAW["Normalized SMS text"] f03e01@--> SENSITIVE{"OTP / PIN / auth<br/>or login marker?"}
    SENSITIVE f03e02@-->|"Yes"| DROP1(["Discard sensitive message"])
    SENSITIVE f03e03@-->|"No"| NEGATIVE{"Debit / failed / reversed<br/>or promotional?"}
    NEGATIVE f03e04@-->|"Yes"| DROP2(["Discard non-credit message"])
    NEGATIVE f03e05@-->|"No"| CREDIT{"Incoming credit phrase?"}
    CREDIT f03e06@-->|"No"| DROP3(["Ignore non-payment SMS"])
    CREDIT f03e07@-->|"Yes"| FIELDS{"Valid TrxID +<br/>positive amount?"}
    FIELDS f03e08@-->|"Yes"| PAYMENT(["Create CREDIT payment record"])
    FIELDS f03e09@-->|"No"| DROP4(["Reject malformed payment"])
    class RAW nxCore;
    class SENSITIVE,NEGATIVE,CREDIT,FIELDS nxDecision;
    class PAYMENT nxSuccess;
    class DROP1,DROP2,DROP3,DROP4 nxDanger;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f03e01,f03e03,f03e05,f03e07,f03e08 nxAnimated;
    class f03e02,f03e04,f03e06,f03e09 nxStaticRed;
```

### Flowchart 04: Strict Single-Project Routing

*A record is upload-eligible only when exactly one active project matches the configured provider and SIM filters.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    PAY["Parsed payment"] f04e01@--> CANDIDATES["Collect active project candidates<br/>provider + SIM filters"]
    CANDIDATES f04e02@--> COUNT{"How many matches?"}
    COUNT f04e03@-->|"Exactly one"| ASSIGNED(["ASSIGNED<br/>one ownerProjectId"])
    COUNT f04e04@-->|"Zero"| UNASSIGNED(["UNASSIGNED<br/>no upload"])
    COUNT f04e05@-->|"More than one"| AMBIGUOUS(["AMBIGUOUS<br/>no upload"])
    ASSIGNED f04e06@--> QUEUE{"Payment + pending<br/>and owner still matches?"}
    QUEUE f04e07@-->|"Yes"| ELIGIBLE(["Eligible for scoped upload gate"])
    QUEUE f04e08@-->|"No"| HOLD(["Keep out of upload queue"])
    class PAY nxCore;
    class CANDIDATES nxProcess;
    class COUNT,QUEUE nxDecision;
    class ASSIGNED,ELIGIBLE nxSuccess;
    class UNASSIGNED,HOLD nxDanger;
    class AMBIGUOUS nxWarning;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f04e01,f04e02,f04e03,f04e06,f04e07 nxAnimated;
    class f04e04,f04e08 nxStaticRed;
    class f04e05 nxStaticAmber;
```

### Flowchart 05: Encrypted Local Storage & Legacy Migration

*SMS history and project credentials are stored in separate Android Keystore-backed AES-256-GCM files; integrity errors fail closed.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    RECORD["Accepted payment SMS record"] f05e01@--> STORE["Serialize local history"]
    STORE f05e02@--> ENC["AES-256-GCM<br/>Android Keystore key"]
    ENC f05e03@--> FILE[("sms_store.enc + Room<br/>unbounded capacity")]
    LEGACY[("Legacy sms_store.json")] f05e04@--> MIGRATE["Read + validate legacy JSON"]
    MIGRATE f05e05@--> WRITE["Encrypt to temp file<br/>atomic rename + read-back"]
    WRITE f05e06@--> FILE
    FILE f05e07@--> VERIFY{"Authenticated decrypt<br/>and integrity OK?"}
    VERIFY f05e08@-->|"Yes"| READY(["History available"])
    VERIFY f05e09@-->|"No"| LOCK(["Fail closed<br/>block mutation and sync"])
    CREDS["Project metadata"] f05e10@--> VAULT[("project_creds.enc<br/>AES-256-GCM")]
    class RECORD,STORE,MIGRATE,WRITE,ENC nxProcess;
    class FILE,VAULT nxData;
    class VERIFY nxDecision;
    class LEGACY nxWarning;
    class READY nxSuccess;
    class LOCK nxDanger;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f05e01,f05e02,f05e03,f05e04,f05e05,f05e06,f05e07,f05e08,f05e10 nxAnimated;
    class f05e09 nxStaticRed;
```

### Flowchart 06: Reader-Key Setup vs Checked-in Firebase Rules

*The current UI checks the legacy root /readers/{key} path, while the checked-in rules deny root /readers. This is a real contract mismatch, not a working setup flow.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    OWNER["Owner adds project"] f06e01@--> FORM["Current UI collects<br/>Database URL + Reader Key<br/>SIM + provider filters"]
    FORM f06e02@--> LOOKUP["Legacy verification request<br/>GET /readers/{key}"]
    LOOKUP f06e03@--> RULES{"Do checked-in rules<br/>allow root /readers?"}
    RULES f06e04@-->|"No · .read=false"| BLOCK(["Project verification is denied<br/>until contract is aligned"])
    RULES f06e05@-->|"Only after backend migration"| FUTURE["Use project-scoped<br/>/projects/{id}/readers/{key}"]
    FUTURE f06e06@--> TOKEN["Provision verified project ID<br/>and user-scoped auth token"]
    class OWNER,FORM,LOOKUP nxProcess;
    class RULES nxDecision;
    class BLOCK nxDanger;
    class FUTURE,TOKEN nxWarning;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f06e01,f06e02,f06e03 nxAnimated;
    class f06e04 nxStaticRed;
    class f06e05,f06e06 nxAnimated;
```

### Flowchart 07: Fail-Closed Synchronization Gate

*Brand policy, local-store integrity, active project state and authenticated project-scoped credentials are all checked before a remote write.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    START["Sync.flush()"] f07e01@--> BRAND{"Brand / release<br/>certificate valid?"}
    BRAND f07e02@-->|"No"| CERT(["RELEASE_CERTIFICATE_NOT_CONFIGURED<br/>or tamper failure"])
    BRAND f07e03@-->|"Yes"| STORAGE{"Encrypted store<br/>integrity valid?"}
    STORAGE f07e04@-->|"No"| INTEGRITY(["Stop sync<br/>storage integrity failure"])
    STORAGE f07e05@-->|"Yes"| PROJECTS{"Active project<br/>available?"}
    PROJECTS f07e06@-->|"No"| EMPTY(["No active project<br/>no write"])
    PROJECTS f07e07@-->|"Yes"| AUTH{"backendProjectId +<br/>authToken valid?"}
    AUTH f07e08@-->|"No"| BLOCK(["SYNC_AUTHORIZATION_BLOCKED<br/>zero remote write"])
    AUTH f07e09@-->|"Yes"| PAYLOAD["Build project-scoped<br/>sanitized payload"]
    PAYLOAD f07e10@--> UPLOAD["PUT project payment<br/>HTTPS + auth token"]
    class START,PAYLOAD,UPLOAD nxCore;
    class BRAND,STORAGE,PROJECTS,AUTH nxDecision;
    class CERT,INTEGRITY,EMPTY,BLOCK nxDanger;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f07e01,f07e03,f07e05,f07e07,f07e09,f07e10 nxAnimated;
    class f07e02,f07e04,f07e06,f07e08 nxStaticRed;
```

### Flowchart 08: Sanitized Project-Scoped Payment Write & Acknowledgement

*Only assigned incoming-credit records with a valid provider, transaction ID and amount can enter the project-scoped payload.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    SMS["ASSIGNED payment"] f08e01@--> VALIDATE["Validate owner + provider<br/>TrxID + amount + timestamp"]
    VALIDATE f08e02@--> PAYLOAD["PaymentPayload allowlist"]
    PAYLOAD f08e03@--> FORBIDDEN{"Contains body / OTP / PIN<br/>or raw message key?"}
    FORBIDDEN f08e04@-->|"Yes"| REJECT(["Reject payload"])
    FORBIDDEN f08e05@-->|"No"| SEAL["Compute SHA-256 integrity seal"]
    SEAL f08e06@--> PUT["HTTPS PUT + If-Match: null_etag"]
    PUT f08e07@--> PATH[("/projects/{id}/payments/{trx}")]
    PATH f08e08@--> CHECK["Reconcile used flag"]
    CHECK f08e09@--> USED{"Server marks used?"}
    USED f08e10@-->|"Yes"| ACK(["Mark local record USED"])
    USED f08e11@-->|"No"| WAIT(["Keep uploaded / pending state"])
    class SMS,VALIDATE,PAYLOAD,SEAL,PUT,CHECK nxProcess;
    class FORBIDDEN,USED nxDecision;
    class PATH nxData;
    class ACK nxSuccess;
    class REJECT nxDanger;
    class WAIT nxWarning;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f08e01,f08e02,f08e03,f08e05,f08e06,f08e07,f08e08,f08e09,f08e10 nxAnimated;
    class f08e04 nxStaticRed;
    class f08e11 nxStaticAmber;
```

### Flowchart 09: Firebase Membership, Roles & Owner Bootstrap

*The privileged bootstrap runs only on a trusted server, verifies a Firebase ID token and never overwrites an existing project owner.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    CALLER["Authenticated owner"] f09e01@--> TOKEN["Firebase ID token"]
    TOKEN f09e02@--> SERVER["Trusted Admin SDK bootstrap"]
    SERVER f09e03@--> VERIFY["verifyIdToken(revocation check)"]
    VERIFY f09e04@--> EXISTS{"Project already exists?"}
    EXISTS f09e05@-->|"Yes"| DENY(["ALREADY_EXISTS<br/>never replace owner"])
    EXISTS f09e06@-->|"No"| TX["Atomic project transaction"]
    TX f09e07@--> OWNER["ownerUid + owner membership"]
    OWNER f09e08@--> RULES["Firebase RTDB membership rules"]
    RULES f09e09@--> ROLES["Owner / Reader / Viewer"]
    class CALLER,TOKEN,SERVER,VERIFY,TX nxProcess;
    class EXISTS nxDecision;
    class OWNER,ROLES nxSuccess;
    class RULES nxData;
    class DENY nxDanger;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f09e01,f09e02,f09e03,f09e04,f09e06,f09e07,f09e08,f09e09 nxAnimated;
    class f09e05 nxStaticRed;
```

### Flowchart 10: Foreground Monitoring & Boot Lifecycle

*The optional keep-alive service is visible through a foreground notification and starts only when a project exists and the setting is enabled.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    PROJECT["Project configured"] f10e01@--> PREF{"Keep-alive enabled?"}
    PREF f10e02@-->|"No"| OFF(["Service remains stopped"])
    PREF f10e03@-->|"Yes"| START["Start foreground service"]
    BOOT["BOOT_COMPLETED"] f10e04@--> CHECK{"Project exists and<br/>preference enabled?"}
    CHECK f10e05@-->|"Yes"| START
    CHECK f10e06@-->|"No"| OFF
    START f10e07@--> NOTIF["Persistent notification"]
    NOTIF f10e08@--> OBSERVER["SMS content observer"]
    OBSERVER f10e09@--> LOOP["Sync flush loop<br/>20-second interval"]
    class PROJECT,BOOT,START,NOTIF,OBSERVER,LOOP nxProcess;
    class PREF,CHECK nxDecision;
    class OFF nxWarning;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f10e01,f10e03,f10e04,f10e05,f10e07,f10e08,f10e09 nxAnimated;
    class f10e02,f10e06 nxStaticAmber;
```

### Flowchart 11: 30-Language Runtime Switching

*All 30 languages are selectable anytime from Onboarding (`btnLangLogin`), Home Dashboard (`btnLangHome`), Transactions (`btnLangSms`), and Settings (`rowLanguage`), preserving active screen state and encrypted data.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    BOOT["First launch"] f11e01@--> DEFAULT["Resolve system locale<br/>(fallback: en)"]
    SETTINGS["Language pill /<br/>Settings → Language"] f11e02@--> CHOOSE{"User choice?"}
    CHOOSE f11e03@-->|"বাংলা"| BN["Apply bn-BD resources"]
    CHOOSE f11e04@-->|"English"| EN["Apply en resources"]
    CHOOSE f11e05@-->|"System"| SYS["Resolve Android system locale"]
    DEFAULT f11e06@--> SCREEN["Recreate Activity"]
    BN f11e07@--> SCREEN
    EN f11e08@--> SCREEN
    SYS f11e09@--> SCREEN
    SCREEN f11e10@--> KEEP["Preserve selected tab<br/>and encrypted data"]
    class BOOT,SETTINGS,DEFAULT,SCREEN nxCore;
    class CHOOSE nxDecision;
    class BN,EN,SYS nxProcess;
    class KEEP nxSuccess;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class f11e01,f11e02,f11e03,f11e04,f11e05,f11e06,f11e07,f11e08,f11e09,f11e10 nxAnimated;
```

### Flowchart 12: Build, Test, CI & Release Verification

*Local build/test reports, remote Actions state, and production owner prerequisites are deliberately reported as separate verification domains.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    PUSH["Push / pull request"] g12e01@--> CI["GitHub Android CI"]
    CI g12e02@--> GATE["Security + Firebase + Supabase checks"]
    GATE g12e03@--> TEST["JUnit / Robolectric tests"]
    TEST g12e04@--> LINT["Android lint"]
    LINT g12e05@--> DEBUG["Debug APK + Release R8 compile"]
    DEBUG g12e06@--> PASS["CI verification complete"]
    TAG["Release tag / manual dispatch"] g12e07@--> SECRETS{"Keystore + passwords<br/>configured?"}
    SECRETS g12e08@-->|"No"| STOP(["Release workflow blocked"])
    SECRETS g12e09@-->|"Yes"| SIGN["Signed APK + AAB"]
    SIGN g12e10@--> VERIFY["Signature + mapping + secrets check"]
    class PUSH,CI,GATE,TEST,LINT,DEBUG,TAG,SIGN,VERIFY nxProcess;
    class SECRETS nxDecision;
    class PASS nxSuccess;
    class STOP nxDanger;
    classDef nxCore fill:#092b49,stroke:#00e5ff,stroke-width:2.5px,color:#e9fbff;
    classDef nxProcess fill:#102b45,stroke:#3dbcf5,stroke-width:1.6px,color:#e9f6ff;
    classDef nxDecision fill:#2b2050,stroke:#b38cff,stroke-width:2px,color:#f3edff;
    classDef nxSuccess fill:#0d3b2c,stroke:#3fffa0,stroke-width:2px,color:#e0fff0;
    classDef nxDanger fill:#451d30,stroke:#ff6688,stroke-width:2px,color:#fff0f3;
    classDef nxData fill:#12352d,stroke:#63e6be,stroke-width:2px,color:#e1fff5;
    classDef nxExternal fill:#2b2149,stroke:#c4a5ff,stroke-width:2px,color:#f3ecff;
    classDef nxWarning fill:#453116,stroke:#fbbf24,stroke-width:2px,color:#fff6d6;
    classDef nxAnimated stroke:#35dcff,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxAnimatedGreen stroke:#3fffa0,stroke-width:2.5px,stroke-dasharray:8\,6,stroke-dashoffset:1008,animation:dash 18s linear infinite;
    classDef nxStaticRed stroke:#ff6688,stroke-width:2.2px;
    classDef nxStaticAmber stroke:#fbbf24,stroke-width:2.2px;
    class g12e01,g12e02,g12e03,g12e04,g12e05,g12e06,g12e07,g12e09,g12e10 nxAnimated;
    class g12e08 nxStaticRed;
```

<p align="center"><img src="./assets/headers/how-it-works.svg" alt="How it works" width="100%" /></p>

## Architecture

The Android application is the client-side Reader. Firebase Realtime Database is the currently described REST contract for project-scoped payment records. A separate Admin / trusted-server boundary is responsible for issuing owner membership and authenticated project access. The Supabase SQL migrations describe an additional server-side schema and policy track; the Android `Sync` implementation inspected here uses Firebase RTDB REST rather than a Supabase Android SDK.

### System Layers

| Layer | Responsibility | Main files |
|---|---|---|
| **Android presentation** | Dashboard, transaction list, detail, project setup, permissions, language picker | `MainActivity.java`, `SmsAdapter.java`, `res/layout/` |
| **SMS intake** | Broadcast capture, Inbox fallback, sender / SIM extraction | `SmsReceiver.java`, `SmsInbox.java`, `SimSlot.java` |
| **Classification** | Provider recognition, Unicode normalization, credit parser | `SmsParser.java`, `Sms.java` |
| **Ownership** | Active-project matching and one-owner assignment | `Project.java`, `ProjectRouter.java`, `Projects.java` |
| **Local persistence** | Encrypted payment history and credentials | `Store.java`, `AndroidKeyStoreCipher.java`, `Projects.java` |
| **Remote API** | HTTPS REST, scoped payload, authorization and reconciliation | `Api.java`, `PaymentPayload.java`, `BackendAuthorization.java`, `Sync.java` |
| **Backend policy** | RTDB rules and trusted owner provisioning | `firebase/database.rules.json`, `firebase/bootstrap/` |
| **Additional database contract** | PostgreSQL project/membership/payments RLS and migration logic | `supabase/migrations/` |

### Repository Boundary

- **This repository:** Android Reader app, Java sources, Android resources, Firebase database rules/bootstrap, Supabase migrations, CI and verification scripts, engineering documentation.
- **External integration:** the Admin application / trusted server that authenticates the owner, provisions a project, and provides a project-scoped identity to the Reader.
- **Never embed in the APK:** Firebase Admin credentials, service-account JSON, Supabase `service_role` key, PostgreSQL password, or other privileged backend secrets.

---

## SMS Intake and Payment Parsing

### Supported Providers

The current parser recognizes provider address patterns for:

| Provider | Sender matching |
|---|---|
| **bKash** | Sender identifier containing `bkash` |
| **Nagad** | Sender identifier containing `nagad` |
| **Rocket** | Sender identifier containing `rocket`, `16216`, or `dbbl` |

### Capture Paths

1. `SmsReceiver` receives `android.provider.Telephony.SMS_RECEIVED` and checks the app's brand/integrity policy and project presence.
2. The receiver extracts the originating address and multipart message body, determines the SIM slot where possible, then delegates work off the broadcast callback using `goAsync()`.
3. `SmsInbox.scan()` provides an OEM safety-net path when `READ_SMS` is granted. On first scan it looks back three days, then advances a stored date watermark.
4. Both routes call the same ingestion / synchronization intake, and the provider allowlist prevents unsupported sender messages from becoming payment records.

### Rejection Rules

`SmsParser` normalizes Bangla digits, non-breaking spaces, and zero-width formatting characters before classification. It rejects messages containing OTP, PIN, authentication/security/login codes, debit/send/cash-out/recharge, failed/reversed/declined, and promotional markers. It requires an incoming-credit phrase, a transaction reference, and a positive finite amount within the configured upper bound.

A parseable payment record is still not automatically uploadable: project ownership, sync state, payload validation, release integrity and backend authorization are checked separately.

---

## Project Routing and Ownership

Each local SMS record has one ownership state:

| State | Meaning | Upload eligibility |
|---|---|---|
| `ASSIGNED` | Exactly one active project matches the configured provider and SIM filters, and a single owner ID is stored. | Potentially eligible; all later gates must still pass. |
| `UNASSIGNED` | No project matched. | Never eligible. |
| `AMBIGUOUS` | More than one project matched. | Never eligible. |
| `LEGACY_UNVERIFIED` | Historical ownership could not be safely reconstructed. | Never eligible until safely reconciled. |

`ProjectRouter.route()` enforces single-owner routing. A project can filter by SIM 1, SIM 2, or Any SIM and by bKash / Nagad / Rocket methods. A SIM-specific project does not accept unknown SIM attribution as a match. This intentionally avoids silently routing a transaction to the wrong merchant/project.

### SIM and Provider Filters

Each project can be configured for Any SIM, SIM 1, or SIM 2 and can independently allow bKash, Nagad, Rocket, or all supported methods. The router combines these filters before assigning an owner. Unknown SIM attribution is never guessed for a SIM-specific project, and overlapping project filters produce an `AMBIGUOUS` result instead of selecting an arbitrary destination.

---

## Local Storage and Credential Protection

| File / store | Contents | Protection |
|---|---|---|
| `sms_store.enc` | Local payment history (including the accepted SMS record/body held on device) | AES-256-GCM via Android Keystore-backed key and authenticated data |
| `project_creds.enc` | Sensitive project credentials, including database URL and Reader Key | Separate AES-256-GCM Android Keystore key |
| `projects_meta_v2` | Non-sensitive project metadata and UI configuration | Private app SharedPreferences; secrets are not serialized into this metadata JSON |

The local history is bounded to the latest **500 records**. Encrypted files are authenticated on read. If encrypted data cannot be authenticated or parsed, the store marks an integrity failure and fails closed rather than silently falling back to old plaintext.

### Legacy Storage Migration

- Legacy `sms_store.json` is parsed and validated, encrypted to a temporary file, promoted, then read back and checked before the legacy file is deleted best-effort.
- Legacy project metadata/credentials are split: non-sensitive metadata moves to `projects_meta_v2`, while credentials are written to `project_creds.enc` and read-back verified before plaintext legacy fields are removed.
- Ambiguous legacy SMS ownership is not guessed. Records with multiple historical targets become `LEGACY_UNVERIFIED`.
- Flash-storage wear-leveling may retain stale physical blocks after file deletion; logical migration/deletion is not a forensic secure-erase guarantee.

---

## Backend Contract and Synchronization

### Current Project-Scoped Payment Contract

When all authorization prerequisites are present, the app's scoped writer targets:

```text
/projects/{backendProjectId}/payments/{trx}
```

The API path uses HTTPS and the configured project-scoped auth token. The write uses create-if-absent semantics (`If-Match: null_etag`) to avoid overwriting an existing payment. `PaymentPayload` validates ownership, provider, TrxID, amount and timestamp before building the allowlisted object.

Core payload fields:

| Field | Purpose |
|---|---|
| `trx` | Transaction reference |
| `method` | `bkash`, `nagad`, or `rocket` |
| `amount` | Validated positive amount |
| `receivedAt` | SMS receive timestamp |
| `used` | Starts as `false`; remote consumption may later be reconciled |
| `projectId` | Must match the target backend project ID |
| `integritySeal` | SHA-256 digest over the canonical project/transaction/provider/amount/time values |
| `direction` | `CREDIT` |
| `timeDisplay` | Display-formatted timestamp |
| `sender` | Optional sender value, if present and within length limit |

The outbound payload explicitly rejects `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`, and `smsBody`. The raw SMS body may exist only in the encrypted local history; it is not an outbound payment field.

### Firebase Realtime Database Rules

The checked-in `firebase/database.rules.json` is deny-by-default at the root and explicitly denies legacy root paths `/sms_inbox` and `/readers`. Project data is nested under `/projects/{projectId}`. Project membership is required for reads, and owner/reader-level authorization is required for payment writes. Payment records enforce required fields, project ID equality, uniqueness by path, forbidden sensitive fields, and immutable financial facts; `used` may transition from false to true but not back.

### Trusted Owner Bootstrap

`firebase/bootstrap/provisionProjectOwner.mjs` is designed for a trusted server / Cloud Function with Firebase Admin SDK. It verifies a Firebase ID token (including revocation checks), validates the project ID, and uses an atomic transaction that refuses to overwrite an existing project owner. It must never be packaged into the Android app with Admin credentials.

### Supabase Schema Track

The repository contains four SQL migrations for project ownership/memberships, project-scoped payments, and subsequent security/compatibility hardening. The migrations use PostgreSQL RLS, membership helpers, uniqueness constraints, and payment immutability. They are a documented schema track; do not assume the Android client currently writes to Supabase.

---

<p align="center"><img src="./assets/headers/security.svg" alt="Security" width="100%" /></p>

## Security and Privacy

### Security Controls Present in Source

- Android Keystore-backed AES-256-GCM encryption for local SMS history and project credentials.
- Fail-closed encrypted-store handling; no plaintext fallback after encrypted-file authentication failure.
- Provider allowlist and incoming-credit parser with OTP/PIN/auth/debit/failure/promotion rejection.
- Single-project ownership states; no upload for unassigned, ambiguous, or legacy-unverified records.
- Outbound payment payload allowlist; raw body and authentication fields are forbidden.
- HTTPS-required API validation and project-scoped auth gate.
- Firebase Realtime Database rules deny unauthenticated root access and legacy root write paths.
- `allowBackup="false"` and `usesCleartextTraffic="false"` in the Android manifest.
- Brand footer / app credit integrity checks; release certificate pin policy requires an actual configured certificate fingerprint.

### Encryption Terminology

The app implements **encryption at rest** for locally saved data. This README does **not** claim end-to-end encryption. `AES-256-GCM` protects local files with Android Keystore-backed keys. HTTPS protects transport when a valid, authorized remote connection is available; the current missing project-scoped credential provisioning means successful production sync is not yet established.

### Android Permissions

The manifest declares permissions related to these functions:

| Permission | Reason |
|---|---|
| `INTERNET` | Remote API access |
| `ACCESS_NETWORK_STATE` | Connection-state inspection |
| `RECEIVE_SMS` | Receive supported incoming payment SMS broadcasts |
| `READ_SMS` | Optional Inbox safety-net scan for OEM broadcast gaps |
| `READ_PHONE_STATE` | SIM subscription / slot attribution when permitted |
| `POST_NOTIFICATIONS` | Visible foreground-service notification on supported Android versions |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | User-directed battery optimization guidance / request |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Optional visible keep-alive service |
| `RECEIVE_BOOT_COMPLETED` | Restart the optional service when configured and a project exists |
| `BROADCAST_SMS` | Receiver protection requirement |

Grant only permissions required by the workflow. Android/OEM battery managers may still stop background activity; the user-facing Autostart guide is advisory and varies by vendor.

---

<p align="center"><img src="./assets/headers/usage.svg" alt="Usage" width="100%" /></p>

## Localization

All **30 target languages** are implemented with 100% resource parity (validated automatically by `scripts/validate-localization.mjs` and `ThirtyLanguageLocalizationTest`):

| Behavior | Details |
|---|---|
| **30 Supported Locales** | `bn`, `en`, `hi`, `ar`, `ur`, `es`, `fr`, `de`, `pt`, `ru`, `zh-CN`, `zh-TW`, `ja`, `ko`, `tr`, `id` (`values-in`), `ms`, `th`, `vi`, `it`, `nl`, `pl`, `fa`, `ps`, `ne`, `si`, `gu`, `mr`, `ta`, `sw`. |
| **System Default & Fallback** | First launch resolves Android's system locale cleanly and falls back safely to English (`en`) for unmapped system locales. |
| **RTL & Bidi Isolation** | Full RTL layout support for `ar`, `ur`, `fa`, `ps` paired with `Ui.ltr(...)` directional isolation on technical `TrxID`, URLs, and currency tokens. |
| **Searchable Picker** | Settings opens a searchable single-choice language list (`30` locales + `System Default`), recreating the activity while preserving the active tab, foreground notification text, and encrypted project/SMS stores. |

---

## Build, Tests and CI

### Test Coverage in the Repository

The Phase 2.5 repository includes **85 unit and Robolectric tests** across **16 test classes**:

| Test class | Tests | Coverage |
|---|---:|---|
| `BrandPolicyTest` | 5 | Debug/release certificate policy and tamper status |
| `IdentityMigrationTest` | 6 | Package identity and app credit integrity |
| `OwnershipAndIsolationTest` | 7 | Single-owner routing, SIM filters and legacy ownership migration |
| `SmsParserAndPayloadTest` | 4 | English parser, rejected content, sanitized payload and forbidden-field guard |
| `SmsParserLocalizationTest` | 3 | Bengali/English incoming credit parsing and Bangla digits |
| `EncryptedStorageAndCredentialsRobolectricTest` | 7 | AES-GCM store/vault, migration, tamper and fail-closed behavior |
| `SyncAuthorizationAndHttpSentinelTest` | 3 | No upload without auth; project-scoped HTTP contract and payload privacy |
| `MultilingualAndLocaleRobolectricTest` | 4 | Multilingual parity, system fallback, RTL and safe language switching |
| `ReaderActivationAndDialogTest` | 6 | Project-scoped `ReaderActivation` fail-closed contract & 3-field dialog enforcement |
| `ThirtyLanguageLocalizationTest` | 8 | Full 30-language resource parity, RTL/LTR behavior, and plurals |
| `DesignSystemAndThemeTest` | 7 | `ThemeManager` Light/Dark/System tokens, `MotionHelper`, and UI state tests |
| `Phase232UiAndAnimationTest` | 6 | Visible Language pills across screens, `CosmicBackgroundView`, typography, RTL & KPI counters |
| `Phase233AuditTest` | 5 | Audit & Phase 2.3.3 structural verification checks |
| `ProductionUpgradeVerificationTest` | 5 | Telemetry breakdown, transaction filtering & production storage checks |
| `Phase24LifecycleAndSyncTest` | 5 | One-time Reader Key lifecycle, Supabase Pooler formats, Room offline storage (>65 records), WorkManager sync & quarantine |
| `Phase25GapClosureTest` | 4 | `SupabaseAuthManager` encrypted session + 401 refresh retry, preflight name/`reader_name` gates, deep schema v7 diagnostics & Cloud Auth UI |
| **Total** | **85** | **Verified locally via Gradle + Robolectric (`@Config(sdk = 36)`)** |

### Local Verification Commands

```bash
# Localization resource parity across all 30 locales
node scripts/validate-localization.mjs

# JVM + Robolectric tests
./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain

# Android lint
./gradlew :app:lintDebug --no-daemon --max-workers=1 --console=plain

# Debug APK
./gradlew :app:assembleDebug --no-daemon --max-workers=1 --console=plain

# Release Java compilation
./gradlew :app:compileReleaseJavaWithJavac --no-daemon --max-workers=1 --console=plain

# Repo security gate and its Node regression suite
./scripts/security-gate.sh
node --test scripts/test-security-gate.mjs

# Firebase rules and Supabase PostgreSQL validation
node scripts/validate-firebase-rules.mjs
node scripts/validate-supabase-migrations.mjs
node scripts/test-supabase-pglite.mjs
```

### Verification Boundaries

| Domain | Status |
|---|---|
| 30-language resource validator (`validate-localization.mjs`) | Verified locally (`0` errors across `30` locales, `330` keys, and `4` plurals blocks). |
| Unit + Robolectric (`85/85`) | Verified locally (`compileSdk 36`, Robolectric SDK 36). |
| Android lint & debug APK build | Verified locally (`assembleDebug` + `lintDebug`). |
| Visual rendering on live Android Emulator / OEM hardware | **NOT VERIFIED** in container environment (no emulator/ADB available). |
| Firebase rule validation / Supabase migrations (`0001`–`0007`) | Automated local checks (`PGlite` PostgreSQL `19.0`); live production cloud deployment is not verified here. |
| Physical dual-SIM OEM QA, `Brand.CERT`, & release keystore signing | Owner-side configuration and physical-device QA required prior to distribution. |

---

## Known Integration Gates

These material items reflect the current checked-in source and must be resolved on the owner/backend side before describing the Reader as production-synchronized.

### 1. Live Supabase Cloud & External `NexOra-Database-key-Gen` Deployment

In-app Supabase Authentication (`SupabaseAuthManager`, Onboarding `btnAuthLogin`, Settings `cardCloudAuth`) and Supabase preflight/activation RPCs (`preflight_nexora_reader_key`, `consume_nexora_reader_key`, `inspect_and_init_nexora_schema` v7) are implemented and verified against local HTTP mocks and `PGlite` PostgreSQL `19.0`. Firebase RTDB fallback (`GET /projects/{backendProjectId}/readers/{readerKey}`) remains fail-closed when unauthenticated (`ACTIVATION_CONTRACT_BLOCKED`), and live end-to-end tests against deployed Supabase Cloud + external `NexOra-Database-key-Gen` require owner-side migration deployment.

### 2. Release certificate fingerprint (`Brand.CERT`) is not configured

`Brand.java` currently contains an empty `CERT` constant. Debug builds pass `OK_DEBUG`, whereas a non-debuggable release build returns `RELEASE_CERTIFICATE_NOT_CONFIGURED` until the owner configures the actual production release signer SHA-256 fingerprint. Do not label release pinning as active before this is set.

### 3. Release signing secrets are externalized to CI/environment variables

`app/build.gradle` configures `signingConfigs.release` via `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` (and fails release packaging if unset). Supply verified release secrets in protected CI environments before publishing signed APK/AAB artifacts.

### 4. GitHub Actions Run `50262314065` Pre-Runner Allocation Failure

Previously observed CI failure (`Runner ID: 0`, `Steps: empty`, `Conclusion: failure`) occurred before any workflow step executed on GitHub Actions (runner-allocation / account billing or quota / repo Actions permissions gate). Both `.github/workflows/android-ci.yml` and `.github/workflows/android-release.yml` also now enforce `node scripts/validate-localization.mjs` alongside security, signing, Firebase, and PGlite gates.

---

## Owner Actions Before Production

1. **Implement authenticated project identity:** deploy Supabase migrations `0001`–`0007` and live `NexOra-Database-key-Gen` provisioning so `backendProjectId` + scoped tokens + `reader_name` are populated on live projects.
2. **Configure `Brand.CERT`:** enter the actual production signing-certificate SHA-256 after release key creation and verify mismatch/tamper behavior.
3. **Supply release signing secrets:** configure `ANDROID_UPLOAD_KEYSTORE_BASE64`, `ANDROID_UPLOAD_STORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS`, and `ANDROID_UPLOAD_KEY_PASSWORD` in protected GitHub Actions secrets (mapped to `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` inside `app/build.gradle`) and verify the generated APK and AAB signatures.
4. **Restore GitHub Actions runner availability & re-run CI:** verify repository Actions permissions/runner quota so `.github/workflows/android-ci.yml` executes beyond `Runner ID: 0` on `main`.
5. **Perform physical-device QA:** verify live visual rendering (Light/Dark + RTL), bKash/Nagad/Rocket sender formats, Bengali SMS parsing, SIM slot attribution, and OEM background behavior on supported Android devices.

---

## Repository Layout

```text
SMS-Reader/
├── app/
│   ├── src/main/java/com/omega/nexora/   # Java Android application (52 classes)
│   ├── src/main/res/                    # Cosmic UI layouts, Day/Night tokens, Orbitron/Inter fonts, 30 locales
│   ├── src/test/java/com/omega/nexora/  # JUnit + Robolectric unit tests (20 suites)
│   ├── src/androidTest/java/com/omega/nexora/ # Android instrumentation tests (3 classes)
│   └── build.gradle
├── assets/                              # 35 root brand & README SVG/PNG/Web assets + assets/headers/
├── android/                             # Play Store icon, adaptive mipmap layers, themed icons & SVG sources
├── docs/
│   ├── design-system/                   # Design System, Asset Inventory, Animation & Theme specs
│   ├── identity-migration/              # Package / identity reports
│   ├── multilingual/                    # Multilingual / RTL reports
│   ├── phase-2/                         # Security reconstruction reports
│   ├── phase-2.1/                       # Phase 2.1 acceptance reports
│   ├── phase-2.2/                       # Firebase Reader Activation & Dialog hardening reports
│   ├── phase-2.3/                       # 30-Language globalization & QA reports
│   ├── phase-2.3.2/                     # Cosmic animated UI, Glow system, Typography & Language repair reports
│   ├── phase-2.4/                       # One-Time Reader Key, Pooler, Room & WorkManager reports
│   ├── phase-2.5/                       # Phase 2.5 Gap Matrix, Security Audit, CI Analysis & Verification reports
│   ├── phase-2.7/                       # Phase 2.7 Universal Reader Key & System Verification reports
│   └── phase-2.8/                       # Phase 2.8 Final Production Certification & Acceptance reports
├── firebase/
│   ├── database.rules.json
│   └── bootstrap/provisionProjectOwner.mjs
├── supabase/migrations/                 # Seven SQL migrations (0001–0007)
├── scripts/                             # Security, localization, emulator, migration, signing checks
├── .github/workflows/                   # Android CI, signed release, emulator E2E & CodeQL workflows
├── gradle/wrapper/                      # Gradle 9.9.4 wrapper
├── README-usage.md                      # Root asset guide
├── build.gradle
├── settings.gradle
└── README.md
```

---

## Documentation

### Phase 2.8 Final Production Certification

- [Phase 2.8 Final 100% Acceptance](docs/phase-2.8/FINAL-100-PERCENT-ACCEPTANCE.md)
- [Phase 2.7 Independent Audit](docs/phase-2.8/PHASE-2.7-INDEPENDENT-AUDIT.md)
- [Universal Key Final Certification](docs/phase-2.8/UNIVERSAL-KEY-FINAL-CERTIFICATION.md)
- [Reader API End-to-End Report](docs/phase-2.8/READER-API-END-TO-END-REPORT.md)
- [Project Identity Certification](docs/phase-2.8/PROJECT-IDENTITY-CERTIFICATION.md)
- [Provider Integration Certification](docs/phase-2.8/PROVIDER-INTEGRATION-CERTIFICATION.md)
- [Payment-Only Security Certification](docs/phase-2.8/PAYMENT-ONLY-SECURITY-CERTIFICATION.md)
- [Project Isolation Report](docs/phase-2.8/PROJECT-ISOLATION-REPORT.md)
- [Offline Sync Recovery Report](docs/phase-2.8/OFFLINE-SYNC-RECOVERY-REPORT.md)
- [Security Final Audit](docs/phase-2.8/SECURITY-FINAL-AUDIT.md)
- [Localization Final Report](docs/phase-2.8/LOCALIZATION-FINAL-REPORT.md)
- [Automated Regression Report](docs/phase-2.8/AUTOMATED-REGRESSION-REPORT.md)
- [CI/CD Certification](docs/phase-2.8/CI-CD-CERTIFICATION.md)
- [Production Release Certification](docs/phase-2.8/PRODUCTION-RELEASE-CERTIFICATION.md)
- [Physical Device Acceptance](docs/phase-2.8/PHYSICAL-DEVICE-ACCEPTANCE.md)
- [Owner Action Checklist](docs/phase-2.8/OWNER-ACTION-CHECKLIST.md)

### Phase 2.5 Gap Closure & End-to-End Payment Integration

- [Phase 2.5 Gap Matrix](docs/phase-2.5/PHASE-2.5-GAP-MATRIX.md)
- [Phase 2.5 Verification Report](docs/phase-2.5/PHASE-2.5-VERIFICATION-REPORT.md)
- [Phase 2.5 Security Audit](docs/phase-2.5/SECURITY-AUDIT-PHASE-2.5.md)
- [CI Run 50262314065 Analysis](docs/phase-2.5/CI-RUN-50262314065-ANALYSIS.md)

### Phase 2.3.2 Cosmic Animated UI, Typography & Language Control

- [Phase 2.3.2 Final Acceptance](docs/phase-2.3.2/FINAL-ACCEPTANCE.md)
- [Baseline UI Audit](docs/phase-2.3.2/BASELINE-UI-AUDIT.md)
- [Global Animation Implementation](docs/phase-2.3.2/GLOBAL-ANIMATION-IMPLEMENTATION.md)
- [Glow Component System](docs/phase-2.3.2/GLOW-EFFECT-IMPLEMENTATION.md)
- [Typography & Script-Safe Fonts](docs/phase-2.3.2/TYPOGRAPHY-AND-FONT-REPORT.md)
- [Animated Background System](docs/phase-2.3.2/BACKGROUND-EFFECT-REPORT.md)
- [Dashboard Redesign Report](docs/phase-2.3.2/DASHBOARD-REDESIGN-REPORT.md)
- [Visible Language Button Repair](docs/phase-2.3.2/LANGUAGE-BUTTON-REPAIR.md)
- [30-Language Regression Report](docs/phase-2.3.2/30-LANGUAGE-REGRESSION-REPORT.md)
- [Performance & Lifecycle Report](docs/phase-2.3.2/PERFORMANCE-AND-LIFECYCLE-REPORT.md)
- [Visual QA Report](docs/phase-2.3.2/VISUAL-QA-REPORT.md)

### Design System & Visual Redesign (Phase 2.3)

- [Design System Specification](docs/design-system/DESIGN-SYSTEM.md)
- [Asset Inventory](docs/design-system/ASSET-INVENTORY.md)
- [Design Reference Catalog](docs/design-system/DESIGN-REFERENCE-CATALOG.md)
- [Asset Usage Map](docs/design-system/ASSET-USAGE-MAP.md)
- [Animation Specification](docs/design-system/ANIMATION-SPECIFICATION.md)
- [Theme Specification](docs/design-system/THEME-SPECIFICATION.md)
- [Visual QA Report](docs/design-system/VISUAL-QA-REPORT.md)

### Phase 2.3 & Phase 2.2 Delivery

- [Phase 2.3 Final Acceptance](docs/phase-2.3/PHASE-2.3-FINAL-ACCEPTANCE.md)
- [30-Language Implementation Report](docs/phase-2.3/30-LANGUAGE-IMPLEMENTATION-REPORT.md)
- [Phase 2.2 Security & Activation Acceptance](docs/phase-2.2/PHASE-2.2-FINAL-ACCEPTANCE.md)

### Phase 2.1 — Acceptance and owner actions

- [Phase 2.1 Final Acceptance](docs/phase-2.1/PHASE-2.1-FINAL-ACCEPTANCE.md)
- [Test, Lint & Build Verification](docs/phase-2.1/TEST-AND-BUILD-VERIFICATION.md)
- [Backend Authorization Verification](docs/phase-2.1/BACKEND-AUTHORIZATION-VERIFICATION.md)
- [Encrypted Storage Verification](docs/phase-2.1/ENCRYPTED-STORAGE-VERIFICATION.md)
- [Project Isolation Verification](docs/phase-2.1/PROJECT-ISOLATION-VERIFICATION.md)
- [Security Gate & Signing Verification](docs/phase-2.1/SECURITY-GATE-AND-SIGNING-VERIFICATION.md)
- [Remaining Owner Actions](docs/phase-2.1/REMAINING-OWNER-ACTIONS.md)

### Phase 2 — Security reconstruction

- [Phase 2 Final Acceptance](docs/phase-2/PHASE-2-FINAL-ACCEPTANCE.md)
- [Backend Authorization Compatibility](docs/phase-2/PHASE-2-BACKEND-AUTHORIZATION-COMPATIBILITY.md)
- [Encrypted Storage & Migration](docs/phase-2/PHASE-2-ENCRYPTED-STORAGE-AND-MIGRATION.md)
- [Cross-Project Isolation](docs/phase-2/PHASE-2-CROSS-PROJECT-ISOLATION.md)
- [Raw SMS Privacy Tests](docs/phase-2/PHASE-2-RAW-SMS-PRIVACY-TESTS.md)
- [Credential Protection](docs/phase-2/PHASE-2-CREDENTIAL-PROTECTION.md)
- [Brand Integrity](docs/phase-2/PHASE-2-BRAND-INTEGRITY.md)
- [CI Forensics](docs/phase-2/PHASE-2-CI-FORENSICS.md)

### Identity and multilingual delivery

- [Final Identity Acceptance](docs/identity-migration/FINAL-IDENTITY-ACCEPTANCE-REPORT.md)
- [Legacy Reference Audit](docs/identity-migration/LEGACY-REFERENCE-AUDIT.md)
- [Package Migration Report](docs/identity-migration/PACKAGE-MIGRATION-REPORT.md)
- [Final Multilingual Acceptance](docs/multilingual/FINAL-MULTILINGUAL-ACCEPTANCE.md)
- [Multilingual Architecture](docs/multilingual/MULTILINGUAL-ARCHITECTURE.md)
- [Bengali Translation Completeness](docs/multilingual/BENGALI-TRANSLATION-COMPLETENESS.md)
- [English Translation Completeness](docs/multilingual/ENGLISH-TRANSLATION-COMPLETENESS.md)
- [RTL Readiness](docs/multilingual/RTL-READINESS-REPORT.md)

---

# Design System & Asset Reference

The entire NexOra visual identity is derived from the checked-in asset archives under [`assets/`](./assets/), [`android/`](./android/), and [`README-usage.md`](./README-usage.md). Original source assets remain untouched in place while adaptive Android icons and vector emblems are integrated into `app/src/main/res/`.

- **Core Color Tokens**: Cosmic Deep Dark `#060913` / Dark Navy `#0D1426` / Light Canvas `#F2F8FA`; Electric Cyan `#00E5FF` (Dark) / `#0284C7` (Light); Neon Blue `#4D7CFF` (Dark) / `#2563EB` (Light); Aqua Glow `#00FFD1` / Verified Mint `#2DF5B0`; Purple Accent `#9B5CFF`; Soft White `#EAF7FF`.
- **Cosmic Motion, Glow & Typography**: Shared `CosmicBackgroundView` canvas behind all screens, unified `GlowStyleHelper` components, script-safe `NexoraTypography` (`Orbitron` + `Inter` with automatic non-Latin system sans-serif fallback), System/Dark/Light theming via `ThemeManager`, and Reduce Motion compliance (`ANIMATOR_DURATION_SCALE` + Settings `swReducedMotion`).
- **Full Documentation**: See [Phase 2.3.2 Final Acceptance](docs/phase-2.3.2/FINAL-ACCEPTANCE.md), [Design System](docs/design-system/DESIGN-SYSTEM.md), [Asset Inventory](docs/design-system/ASSET-INVENTORY.md), [Animation Spec](docs/design-system/ANIMATION-SPECIFICATION.md), [Theme Spec](docs/design-system/THEME-SPECIFICATION.md), and [Phase 2.3.2 Visual QA Report](docs/phase-2.3.2/VISUAL-QA-REPORT.md).

## Visual Identity and Assets

<p align="center"><img src="./assets/architecture.svg" alt="Conceptual separation between the Android Reader and Admin/backend project boundary" width="100%" /></p>

The full user-supplied asset archive lives under [`assets/`](./assets/), [`android/`](./android/), and [`README-usage.md`](./README-usage.md). It includes animated SVG artwork, raster fallbacks, section headers, badges, app/architecture illustrations, web icons, complete Android launcher density resources, Android 13+ themed monochrome icons, and editable SVG icon source layers.

### Complete Asset Index

| Asset group | Exact Repository Paths & Purpose |
|---|---|
| **Hero and brand** | `assets/banner.svg` (`1280x400`), `assets/banner.png` (`2560x800`), `assets/logo.svg` (`512x512`), `assets/logo.png` (`1024x1024`), `assets/logo-wordmark.svg` (`820x250`), `assets/logo-wordmark.png` (`1640x500`) |
| **Badges and dividers** | `assets/badges.svg` (`616x42`), `assets/divider.svg` (`1200x44`), `assets/divider-pulse.svg` (`1200x64`), `assets/footer.svg` (`1200x240`), `assets/typing.svg` (`900x68`) |
| **Product illustrations** | `assets/features.svg` (`1200x516`), `assets/architecture.svg` (`1200x370`), `assets/sms-stream.svg` (`800x480`), `assets/app-preview.svg` (`360x700` concept art) |
| **Section headers (`1200x84`)** | `assets/headers/{features,how-it-works,security,download,installation,setup,usage,roadmap,contributing,license}.svg` |
| **Web / shortcut icons** | `assets/favicon.svg`, `assets/favicon.ico`, `assets/favicon-{16,32,48}.png`, `assets/icon-192.png`, `assets/icon-512.png`, `assets/apple-touch-icon.png` |
| **Social preview** | `assets/social-preview.svg`, `assets/social-preview.png` (`1280x640`) |
| **Android launcher (deployed to `app/src/main/res/`)** | `android/res/mipmap-{anydpi-v26,mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/` adaptive XML & raster density icons |
| **Themed icon (deployed to `app/src/main/res/`)** | `android/optional-themed-icon/res/mipmap-{anydpi-v33,mdpi..xxxhdpi}/` Android 13+ monochrome layers |
| **Editable icon layers** | `android/source/icon-background.svg`, `android/source/icon-foreground.svg`, `android/source/icon-monochrome.svg` (`432x432`; ported to `app/src/main/res/drawable/ic_logo*.xml`) |
| **Store listing icon** | `android/ic_launcher-playstore.png` (`512x512`) |

---

<p align="center"><img src="./assets/headers/download.svg" alt="Download" width="100%" /></p>

## Deployment and Release

The Android Reader is not a stand-alone production ingestion service. A production deployment requires a compatible Admin/trusted-server project provisioning and token exchange flow, deployed Firebase policies, verified signing certificate, release keystore, and real-device QA. The Android app must contain only user-scoped credentials intended for the client—not privileged backend credentials.

Before a public or production release:

- Confirm the version number and package identity.
- Complete the project-scoped Reader-Key verification and authenticated token lifecycle.
- Deploy rules/migrations through an approved migration process.
- Configure release certificate pinning and protected CI signing secrets.
- Verify APK/AAB signature and R8 mapping.
- Validate all requested permissions and privacy disclosures against current Google Play policies.
- Complete physical-device SMS / dual-SIM / OEM battery behavior QA.

## Troubleshooting

| Symptom | Likely cause / action |
|---|---|
| No messages appear | Check `RECEIVE_SMS`; verify sender is a supported MFS provider; inspect whether the OEM delivered the broadcast. |
| Some OEM messages are missed | Grant `READ_SMS` for the Inbox fallback; verify the app has the required user permission. |
| SIM-specific project is not matched | Confirm `READ_PHONE_STATE` and SIM slot attribution; unknown SIM is intentionally not guessed for SIM-specific projects. |
| Payment becomes `UNASSIGNED` | No active project matches provider + SIM filters. |
| Payment becomes `AMBIGUOUS` | More than one active project matches; adjust filters until exactly one project owns it. |
| `SYNC_AUTHORIZATION_BLOCKED` | Authenticated `backendProjectId` + `authToken` have not been provisioned. |
| `REAUTH_REQUIRED` | Project credentials are absent, corrupted, or require owner re-verification. |
| `RELEASE_CERTIFICATE_NOT_CONFIGURED` | Set the real release signing SHA-256 in `Brand.CERT`; debug policy does not prove release pinning. |
| Local integrity failure | Stop sync, preserve the encrypted file for investigation, and do not delete the legacy data as a workaround. |

---

<p align="center"><img src="./assets/headers/roadmap.svg" alt="Roadmap" width="100%" /></p>

## Roadmap and Governance

The README does not present unfinished integration as a shipped feature. The next engineering milestones are: align project enrollment with the project-scoped rules, implement the authenticated token exchange, configure release signing / certificate pinning, repair the red CI run, reconcile app version metadata, and complete physical-device QA.

### License and Attribution

This repository is licensed under the **NexOra Public Attribution Non-Commercial License v1.1** ([LICENSE](./LICENSE); identifier `LicenseRef-NexOra-PANC-1.1`).

- **Non-commercial use only:** viewing, studying, copying, modifying, building, running, deploying, and sharing are permitted only for a Non-Commercial Purpose, subject to the full license.
- **Attribution required:** retain the NexOra-SMS-Reader project identity, original copyright and author notices, this complete license, and the official repository link; clearly identify modifications.
- **Commercial use prohibited:** business or commercial deployment, monetization, paid services, resale, or use for commercial advantage requires prior written permission.
- **AI/ML training prohibited:** training, fine-tuning, distillation, or model improvement using Covered Materials requires prior written permission. Non-commercial AI-assisted coding is permitted only under the conditions in the LICENSE.
- **Data and privacy boundary:** this license does not grant rights to read, collect, transmit, or use a person's SMS, OTP/PIN/authentication messages, payment records, transaction details, credentials, Reader Keys, databases, or other User Data. Any permitted SMS processing must be lawful, user-authorized, and limited to supported payment notifications; unrelated or uncertain messages must not be treated as payment data.
- **Third-party components and assets:** remain under their own licenses and terms.

The license is source-available and non-commercial; **it is not an OSI-approved Open Source license**. Read the complete [LICENSE](./LICENSE) before copying, modifying, deploying, or redistributing.

- **Project:** NexOra-SMS-Reader
- **Founder & Builder:** Shajeduzzaman Enan
- **Brand family:** OMEGA Future Experience
- **Platform:** Android / Java
- **Attribution:** Copyright and product credits are retained in the source and app UI.

<p align="center"><img src="./assets/footer.svg" alt="NexOra-SMS-Reader visual footer" width="100%" /></p>

<p align="center"><sub>Built around local data protection, strict project ownership, and fail-closed authorization.</sub></p>

<p align="center"><a href="#readme-top">↑ Back to top</a></p>
