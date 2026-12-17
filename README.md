<a id="readme-top"></a>

<div align="center">

<img src="./docs/assets/banner.svg" alt="NexOra-SMS-Reader animated hero banner" width="100%" />

<br />

<img src="./docs/assets/logo-wordmark.svg" alt="NexOra SMS Reader wordmark" width="560" />

<h1>NexOra-SMS-Reader</h1>

<p>
  <strong>Android SMS Intake · Mobile Financial Service Payment Reader</strong><br />
  <em>Read Locally. Route Precisely. Fail Closed.</em>
</p>

<p><sub><strong>ANDROID READER · PAYMENT CLASSIFICATION · PROJECT OWNERSHIP · ENCRYPTED LOCAL STORAGE</strong></sub></p>

<p>
  <img src="./docs/assets/badges.svg" alt="Android SMS intake, AES-256-GCM local storage, Android and payment processing badges" />
</p>

<p>
  <img src="https://img.shields.io/badge/PLATFORM-Android%2024%2B-22D3EE?style=for-the-badge&labelColor=07111F&logo=android&logoColor=22D3EE" alt="Android 24 and newer" />
  <img src="https://img.shields.io/badge/LANGUAGE-Java%2017-4D7CFF?style=for-the-badge&labelColor=07111F&logo=openjdk&logoColor=4D7CFF" alt="Java 17" />
  <img src="https://img.shields.io/badge/BUILD-Gradle%209.3.1-3FFFA0?style=for-the-badge&labelColor=07111F&logo=gradle&logoColor=3FFFA0" alt="Gradle 9.3.1" />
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
    <td align="center"><h3>159</h3><sub>tracked repository<br />files</sub></td>
    <td align="center"><h3>30</h3><sub>production Java<br />classes</sub></td>
    <td align="center"><h3>8</h3><sub>Java test<br />classes</sub></td>
    <td align="center"><h3>38</h3><sub>engineering<br />documents</sub></td>
    <td align="center"><h3>4</h3><sub>Supabase SQL<br />migrations</sub></td>
    <td align="center"><h3>2</h3><sub>implemented<br />UI languages</sub></td>
  </tr>
</table>

<p align="center"><img src="./docs/assets/divider-pulse.svg" alt="" width="100%" /></p>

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
15. [Visual Identity and Assets](#visual-identity-and-assets) · [Complete Asset Index](#complete-asset-index)
16. [Deployment and Release](#deployment-and-release) · [Troubleshooting](#troubleshooting)
17. [Roadmap and Governance](#roadmap-and-governance) · [License](#license-and-attribution)

</details>

<p align="center"><img src="./docs/assets/divider.svg" alt="" width="100%" /></p>

## Overview

<p align="center"><img src="./docs/assets/typing.svg" alt="NexOra SMS and payment intelligence animated tagline" width="760" /></p>

**NexOra-SMS-Reader** is a native Android application that watches supported mobile financial service (MFS) SMS senders, identifies incoming-credit notifications, extracts validated payment fields, assigns each record to at most one configured project, and protects retained local data with Android Keystore-backed encryption.

The canonical Android implementation is **Java 17 with AndroidX and Material Components**, not Kotlin/Jetpack Compose. The UI is an Android Views application with Home, Transactions, and Settings sections. The repository also contains Firebase Realtime Database rules, a trusted-server owner bootstrap script, Supabase SQL migrations, security/test scripts, and engineering reports.

> [!IMPORTANT]
> The local capture, parser, project ownership, encrypted storage, payload validation, and fail-closed authorization logic are present in the repository. **The current app UI does not provision the complete authenticated project-scoped upload credentials**, and its Reader-Key verification path conflicts with the checked-in Firebase rules. Therefore, do not interpret the presence of upload code as proof that production payment sync is currently active. See [Known Integration Gates](#known-integration-gates).

### Project Identity

| Property | Value |
|---|---|
| **Product name** | NexOra-SMS-Reader |
| **Package / application ID** | `com.omega.nexora` |
| **Build version** | `1.0` (`versionCode 1`, from `app/build.gradle`) |
| **About-screen label** | `v1.1` in the current string resource — metadata mismatch to reconcile |
| **Category** | Android SMS Reader / MFS Payment Intake |
| **Supported providers** | bKash · Nagad · Rocket (including Rocket/DBBL sender patterns) |
| **Android** | `minSdk 24` · `compileSdk 36` · `targetSdk 36` |
| **Language** | Java 17 |
| **UI** | Android Views · AndroidX AppCompat · Material Components · RecyclerView |
| **Build system** | Android Gradle Plugin `9.1.1` · Gradle Wrapper `9.3.1` |
| **Local encryption** | Android Keystore-backed AES-256-GCM |
| **Remote data contract** | Firebase Realtime Database REST, project-scoped payment path (requires authenticated scoped credentials) |
| **Additional schema track** | Supabase PostgreSQL migrations with RLS and immutable payment facts |
| **Founder / Builder** | Shajeduzzaman Enan |
| **Repository** | [`SMS-Reader`](https://github.com/shajeduzzamanenan992008inc/SMS-Reader) (private) |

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

<p align="center"><img src="./docs/assets/features.svg" alt="NexOra-SMS-Reader feature overview" width="100%" /></p>

<p align="center"><img src="./docs/assets/headers/features.svg" alt="Features" width="100%" /></p>

## Feature Highlights

<table>
  <tr>
    <td align="center" valign="top" width="33%"><img src="./docs/assets/logo.svg" alt="NexOra shield emblem" width="82" /><br /><strong>Supported SMS Intake</strong><br /><sub>SMS_RECEIVED receiver plus a READ_SMS Inbox fallback for devices that miss broadcasts.</sub></td>
    <td align="center" valign="top" width="33%"><img src="./docs/assets/icon-192.png" alt="NexOra app icon" width="82" /><br /><strong>Payment Classification</strong><br /><sub>Provider detection, Bangla digit normalization, TrxID extraction, amount validation, and credit-only parsing.</sub></td>
    <td align="center" valign="top" width="33%"><img src="./docs/assets/android/ic_launcher-playstore.png" alt="NexOra Android launcher icon" width="82" /><br /><strong>Encrypted Local History</strong><br /><sub>Android Keystore AES-256-GCM storage with authenticated read-back and tamper fail-closed behavior.</sub></td>
  </tr>
  <tr>
    <td align="center" valign="top"><strong>Project Routing</strong><br /><sub>SIM and provider filters with ASSIGNED, UNASSIGNED, AMBIGUOUS, and LEGACY_UNVERIFIED states.</sub></td>
    <td align="center" valign="top"><strong>Scoped Payment Contract</strong><br /><sub>Whitelisted fields, project ID binding, integrity seal, and server-side immutable financial facts.</sub></td>
    <td align="center" valign="top"><strong>Multilingual UI</strong><br /><sub>Bengali (bn-BD) default, English, and System Default selection.</sub></td>
  </tr>
</table>

### Dashboard and Reader UX

<p align="center"><img src="./docs/assets/app-preview.svg" alt="Illustrative NexOra-SMS-Reader app preview concept" width="360" /></p>

The current app contains three bottom-navigation destinations:

| Screen | Capabilities present in source |
|---|---|
| **Home** | Today’s payment count and amount, used/unused totals, pending local queue count, weekly chart, last-sync status, and error banners. |
| **Transactions** | Search by TrxID or amount; All, Unused, Used, and Pending filters; transaction detail view; copy TrxID action. |
| **Settings** | Project list, add/edit/pause/delete project, SIM/provider filters, language selection, SMS/battery/notification permissions, keep-alive switch, Sync Now, and Clear Local History. |

<p align="center"><img src="./docs/assets/sms-stream.svg" alt="Illustrative payment SMS filtering animation; sample values are not live data" width="100%" /></p>

> **Illustration notice:** The SMS stream and app preview are visual examples. Their amounts, masked numbers, message samples, and counts are placeholders—not live telemetry or screenshots from a production device.

---

<p align="center"><img src="./docs/assets/headers/installation.svg" alt="Installation" width="100%" /></p>

## Quick Start

### Prerequisites

| Requirement | Version / note |
|---|---|
| **JDK** | JDK 21 for the Gradle / Android 16 Robolectric toolchain |
| **Java source compatibility** | Java 17 |
| **Android SDK** | Platform / Build Tools suitable for SDK 36 |
| **Gradle** | Use the checked-in Wrapper (`9.3.1`) |
| **Android Gradle Plugin** | `9.1.1` |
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
> `app/build.gradle` currently defines only `debugConfig`; it does not define `signingConfigs.release` or connect the `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` environment variables to a release signing configuration. The separate Android release workflow expects a signed APK/AAB. Do not assume the current release pipeline is production-ready until those configurations are aligned.

## Flowchart Atlas

Every flowchart below is derived from the checked-in Java, Firebase rules, SQL migrations, or CI configuration. The source diagrams use stable edge IDs and animated dashed route classes in the same visual style as the supplied OMEGA NEX-ORA README reference. **Explicit rejection / “No” branches remain static** so that denied paths are visually distinct from active processing routes.

**Visual palette:** cyan = primary route, blue = processing, violet = decision, emerald = successful state / data, crimson = rejected or fail-closed, amber = warning / future integration gate.

**Animation compatibility:** the Mermaid source uses `classDef` route animation (`stroke-dasharray` + `animation:dash`). GitHub's Mermaid renderer and SVG sanitization can affect animation. The three main route GIFs below are included as visible fallback animations; Mermaid remains the editable source of truth.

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

<p align="center"><img src="./docs/assets/flowcharts/sms-intake.gif" alt="Animated SMS Capture & Inbox Recovery flowchart" width="100%" /></p>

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

<p align="center"><img src="./docs/assets/flowcharts/project-routing.gif" alt="Animated Strict Single-Project Routing flowchart" width="100%" /></p>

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
    ENC f05e03@--> FILE[("sms_store.enc<br/>max 500 records")]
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

<p align="center"><img src="./docs/assets/flowcharts/secure-sync.gif" alt="Animated Fail-Closed Synchronization Gate flowchart" width="100%" /></p>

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

### Flowchart 11: Bengali / English Runtime Language Switching

*Bengali (bn-BD) is the first-launch default. English and System Default are available; future languages remain disabled until translated.*

```mermaid
%%{init: {"theme":"base","themeVariables":{"darkMode":true,"background":"#07111f","primaryColor":"#102744","primaryTextColor":"#e8f7ff","primaryBorderColor":"#00d9ff","lineColor":"#7297c8","secondaryColor":"#261d45","secondaryTextColor":"#f3eaff","secondaryBorderColor":"#a78bfa","tertiaryColor":"#12332b","tertiaryTextColor":"#e0fff1","tertiaryBorderColor":"#41e6a2","fontFamily":"Inter, Segoe UI, sans-serif","edgeLabelBackground":"#101d34"},"flowchart":{"curve":"basis","htmlLabels":true,"nodeSpacing":44,"rankSpacing":56}}}%%
flowchart TD
    BOOT["First launch"] f11e01@--> DEFAULT["Select Bengali bn-BD"]
    SETTINGS["Settings → Language"] f11e02@--> CHOOSE{"User choice?"}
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

<p align="center"><img src="./docs/assets/headers/how-it-works.svg" alt="How it works" width="100%" /></p>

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

<p align="center"><img src="./docs/assets/headers/security.svg" alt="Security" width="100%" /></p>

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

<p align="center"><img src="./docs/assets/headers/usage.svg" alt="Usage" width="100%" /></p>

## Localization

Two UI languages are implemented:

| Locale | Behavior |
|---|---|
| **Bengali (`bn-BD`)** | Default on first launch; native Bangladesh Bengali resources. |
| **English (`en`)** | Full translated UI and fallback for unavailable translations. |
| **System Default** | Resolves the Android system language; unimplemented language strings safely fall back to English while RTL layout support is enabled. |

The language selector is in Settings and recreates the activity while preserving the selected tab and leaving encrypted project/payment data untouched. Hindi, Arabic, Urdu, Chinese, French and Spanish are future-ready placeholders, **not currently implemented translations**.

---

## Build, Tests and CI

### Test Coverage in the Repository

The latest committed engineering report documents **37/37 unit and Robolectric tests passing locally** across eight test classes:

| Test class | Reported tests | Coverage |
|---|---:|---|
| `BrandPolicyTest` | 3 | Debug/release certificate policy and tamper status |
| `IdentityMigrationTest` | 6 | Package identity and app credit integrity |
| `OwnershipAndIsolationTest` | 7 | Single-owner routing, SIM filters and legacy ownership migration |
| `SmsParserAndPayloadTest` | 4 | English parser, rejected content, sanitized payload and forbidden-field guard |
| `SmsParserLocalizationTest` | 3 | Bengali/English incoming credit parsing and Bangla digits |
| `EncryptedStorageAndCredentialsRobolectricTest` | 7 | AES-GCM store/vault, migration, tamper and fail-closed behavior |
| `SyncAuthorizationAndHttpSentinelTest` | 3 | No upload without auth; project-scoped HTTP contract and payload privacy |
| `MultilingualAndLocaleRobolectricTest` | 4 | Bengali/English parity, system fallback, RTL and safe language switching |
| **Total** | **37** | **As recorded in `docs/phase-2.1/TEST-AND-BUILD-VERIFICATION.md`** |

> These are **repository-reported local results**, not tests re-executed during this README audit. The latest GitHub Actions Android CI run on `main` (commit `9de27dc`) is recorded as **failed**. The connector did not expose its job log/step breakdown, so the exact failing step is not asserted here.

### Local Verification Commands

```bash
# JVM + Robolectric tests
./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain

# Android lint
./gradlew :app:lintDebug --no-daemon --max-workers=1 --console=plain

# Debug APK
./gradlew :app:assembleDebug --no-daemon --max-workers=1 --console=plain

# Release Java compilation + R8 shrinking (not equivalent to a signed release)
./gradlew :app:compileReleaseJavaWithJavac :app:minifyReleaseWithR8 --no-daemon --max-workers=1 --console=plain

# Repo security gate and its Node regression suite
./scripts/security-gate.sh
node --test scripts/test-security-gate.mjs

# Firebase rules and emulator verification
node scripts/validate-firebase-rules.mjs
./scripts/run-firebase-emulator-ci.sh

# Supabase migration / PGlite validation
node scripts/validate-supabase-migrations.mjs
node scripts/test-supabase-pglite.mjs
```

### Verification Boundaries

| Domain | Status in checked-in reports / current repo state |
|---|---|
| Unit + Robolectric | 37/37 reported locally in the latest test report; not re-run in this README task. |
| Android lint / debug APK / R8 compile | Reported successful in the latest local verification report; not re-run here. |
| Firebase rule validation / emulator | Reported locally as passing in the Phase 2.1 report; production Firebase deployment is not verified. |
| Supabase migration / PostgreSQL PGlite | Reported locally as passing in the Phase 2.1 report; production Supabase deployment is not verified. |
| GitHub Actions | Latest Android CI run on the current `main` commit is failed; remote green status is not established. |
| Physical Android / dual-SIM OEM QA | Not verified by the checked-in reports. |
| Production auth, certificate pinning and release signing | Not verified; required owner-side configuration remains. |

---

## Known Integration Gates

These are material issues visible in the current checked-in source and must be resolved before describing the Reader as production-synchronized.

### 1. Reader-Key verification path conflicts with Firebase rules

`MainActivity.showProjectDialog()` currently verifies a Reader Key by requesting the legacy root path:

```text
GET /readers/{readerKey}
```

The checked-in `firebase/database.rules.json` sets root `readers` to `.read: false` and `.write: false`. The newer rules place reader records under `/projects/{projectId}/readers/{readerKey}`. The UI request and rules therefore do not describe the same contract. Project setup must be aligned with the project-scoped backend contract; this README does not pretend that the current combination is operational.

### 2. The UI does not provision project-scoped upload credentials

`BackendAuthorization` requires both `backendProjectId` and `authToken`. The current add/edit-project UI collects a database URL, Reader Key, SIM filter and provider filter, but does not provide a verified authenticated project ID/token exchange. In that state, `Sync` returns `SYNC_AUTHORIZATION_BLOCKED` and intentionally performs **zero unauthorized payment writes**.

A trusted authenticated sign-in / token-exchange / project-provisioning flow must issue a verifiable scoped identity to the app. Do not substitute the Reader Key for a Firebase ID token or backend authorization token.

### 3. Release certificate fingerprint is not configured

`Brand.java` currently contains an empty `CERT` constant. Debug builds can pass the debug policy, but a non-debuggable release build returns `RELEASE_CERTIFICATE_NOT_CONFIGURED` until the owner configures the actual release signer SHA-256 fingerprint. Do not label release pinning as active before this is done.

### 4. Release signing wiring is incomplete

`app/build.gradle` defines `debugConfig` only. The release workflow expects a signed release APK and AAB plus signing secrets, but the app build file has no `signingConfigs.release` wired to those environment variables. Add and validate the release signing configuration before relying on the signed release workflow.

### 5. Version label mismatch

`app/build.gradle` declares `versionName "1.0"`, while the current `about_text` resource displays `v1.1`. Pick one canonical version and align Gradle and UI metadata.

### 6. Current GitHub Actions status is red

Two recent Android CI runs were visible for the current `main` history and both completed with `failure`. The latest run corresponds to commit `9de27dc` on 17 December 2026. The remote step logs were not available through the connected GitHub response, so the README avoids guessing which exact command caused the failure.

---

## Owner Actions Before Production

1. **Align project enrollment:** change the Reader-Key activation lookup to the actual project-scoped contract and ensure Firebase rules / server bootstrap agree.
2. **Implement authenticated project identity:** provision and refresh `backendProjectId` plus a scoped `authToken`; keep privileged Admin/service credentials on the trusted server only.
3. **Configure `Brand.CERT`:** enter the actual production signing-certificate SHA-256 after release key creation and verify mismatch/tamper behavior.
4. **Wire release signing:** add `signingConfigs.release` through protected environment variables / CI secrets and verify the generated APK and AAB signatures.
5. **Reconcile version metadata:** align Gradle `versionName` and the About-screen version string.
6. **Repair and rerun CI:** inspect the latest failed Actions job, fix the failing step, and require a green main-branch run.
7. **Deploy backend policy:** deploy and test Firebase RTDB rules and the appropriate Supabase schema track in their target environments.
8. **Perform physical-device QA:** verify bKash/Nagad/Rocket sender formats, Bengali SMS parsing, SIM slot attribution and OEM background behavior on supported Android devices.

---

## Repository Layout

```text
SMS-Reader/
├── app/
│   ├── src/main/java/com/omega/nexora/   # Java Android application
│   ├── src/main/res/                    # Layouts, strings, drawables, icons
│   ├── src/test/java/com/omega/nexora/  # JUnit + Robolectric tests
│   └── build.gradle
├── docs/
│   ├── identity-migration/              # Package / identity reports
│   ├── multilingual/                    # Bengali / English / RTL reports
│   ├── phase-2/                         # Security and integration reports
│   ├── phase-2.1/                       # Latest acceptance and owner actions
│   └── assets/                          # README art pack (in this delivery)
├── firebase/
│   ├── database.rules.json
│   └── bootstrap/provisionProjectOwner.mjs
├── supabase/migrations/                 # Four SQL migrations
├── scripts/                             # Security, emulator, migration, signing checks
├── .github/workflows/                   # Android CI and signed release workflows
├── gradle/wrapper/                      # Gradle 9.3.1 wrapper
├── build.gradle
├── settings.gradle
└── README.md
```

---

## Documentation

### Phase 2.1 — Latest acceptance and owner actions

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

## Visual Identity and Assets

<p align="center"><img src="./docs/assets/architecture.svg" alt="Conceptual separation between the Android Reader and Admin/backend project boundary" width="100%" /></p>

The full user-supplied asset archive is preserved under [`docs/assets/`](docs/assets/README-usage.md). It includes animated SVG artwork, raster fallbacks, section headers, badges, app/architecture illustrations, web icons, complete Android launcher density resources, optional themed icons, editable icon source layers, and this README's animated flowchart previews.

### Complete Asset Index

| Asset group | Files / purpose |
|---|---|
| **Hero and brand** | `banner.svg`, `banner.png`, `logo.svg`, `logo.png`, `logo-wordmark.svg`, `logo-wordmark.png` |
| **Badges and dividers** | `badges.svg`, `divider.svg`, `divider-pulse.svg`, `footer.svg` |
| **Product illustrations** | `features.svg`, `architecture.svg`, `sms-stream.svg`, `app-preview.svg`, `typing.svg` |
| **Section headers** | `headers/features.svg`, `how-it-works.svg`, `security.svg`, `download.svg`, `installation.svg`, `setup.svg`, `usage.svg`, `roadmap.svg`, `contributing.svg`, `license.svg` |
| **Web / shortcut icons** | `favicon.svg`, `favicon.ico`, `favicon-16.png`, `favicon-32.png`, `favicon-48.png`, `icon-192.png`, `icon-512.png`, `apple-touch-icon.png` |
| **Social preview** | `social-preview.svg`, `social-preview.png` |
| **Android launcher** | `android/res/` density icons, adaptive icon XML, round icons and backgrounds |
| **Optional themed icon** | `android/optional-themed-icon/res/` monochrome resources and adaptive icon XML |
| **Editable icon layers** | `android/source/icon-background.svg`, `icon-foreground.svg`, `icon-monochrome.svg` |
| **Store listing icon** | `android/ic_launcher-playstore.png` |
| **Generated animated routes** | `flowcharts/sms-intake.gif`, `project-routing.gif`, `secure-sync.gif` |

All source files from the supplied asset ZIP are retained. The visual-copy corrections remove unsupported “end-to-end encrypted” and “reader online” claims: the actual implementation documents local AES-256-GCM encryption at rest and conditional authenticated sync.

---

<p align="center"><img src="./docs/assets/headers/download.svg" alt="Download" width="100%" /></p>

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

<p align="center"><img src="./docs/assets/headers/roadmap.svg" alt="Roadmap" width="100%" /></p>

## Roadmap and Governance

The README does not present unfinished integration as a shipped feature. The next engineering milestones are: align project enrollment with the project-scoped rules, implement the authenticated token exchange, configure release signing / certificate pinning, repair the red CI run, reconcile app version metadata, and complete physical-device QA.

### License and Attribution

No root-level `LICENSE` file was present in the checked-in repository tree at the audited commit. Until a license is added, reuse and redistribution terms should be confirmed with the project owner rather than inferred from the README or asset pack.

- **Project:** NexOra-SMS-Reader
- **Founder & Builder:** Shajeduzzaman Enan
- **Brand family:** OMEGA Future Experience
- **Platform:** Android / Java
- **Attribution:** Copyright and product credits are retained in the source and app UI.

<p align="center"><img src="./docs/assets/footer.svg" alt="NexOra-SMS-Reader visual footer" width="100%" /></p>

<p align="center"><sub>Built around local data protection, strict project ownership, and fail-closed authorization.</sub></p>

<p align="center"><a href="#readme-top">↑ Back to top</a></p>
