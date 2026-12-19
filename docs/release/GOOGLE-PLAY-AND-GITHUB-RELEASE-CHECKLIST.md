# NexOra-SMS-Reader v1.2 — Google Play & GitHub Public Release Checklist

> **Note:** This checklist organizes technical evidence and required owner actions. It does not guarantee Google Play review approval; final determination rests with Google Play review.

---

## 1. Status Overview

| Track | Status | Owner |
| --- | --- | --- |
| **Phase A — v1.2 Disclosures, 30-Language Strings & Polish** | **Implemented in repo** (pending final local build verification) | Complete |
| **Phase B — Live Firebase RTDB Security Rules** | **Deployed to live project** (per owner confirmation) | Owner (smoke-check recommended) |
| **Phase B — Live Supabase Migrations 0006–0007 + PostgREST reload** | **Pending owner action** | Owner |
| **Phase B — Upstream `NexOra-Database-key-Gen` allowlist & `reader_name`** | **Pending external repo action** | Owner |
| **Phase C — Upload Keystore & 4 GitHub Signing Secrets** | **Pending owner action** | Owner |
| **Phase C — `Brand.CERT` Release Certificate SHA-256 Pin** | **Pending owner action** (fail-closed until set) | Owner |
| **Phase C — Remote GitHub Actions CI, CodeQL & `v1.2` Draft Release** | **Pending push/tag** | Owner |
| **Phase D — Physical Dual-SIM Device QA & Live E2E Acceptance** | **Pending hardware QA** | Owner |
| **Phase E — Play Console Submission & GitHub Public Promotion** | **Pending Phases B–D** | Owner |

---

## 2. Google Play Restricted-Permission & Policy Justifications

### A. SMS & Phone Permissions (`RECEIVE_SMS`, `READ_SMS`, `READ_PHONE_STATE`)
- **In-app prominent disclosure:** Shown before any runtime permission dialog via `PrivacyDisclosures.showSmsDisclosure(...)` and re-viewable in **Settings → Privacy & Permission Disclosures**.
- **Core functionality justification:** Real-time ingestion and routing of verified incoming mobile financial service payment alerts (bKash, Nagad, Rocket) to the merchant/operator's own bound HTTPS database project.
- **Strict minimization:**
  - Read-only inbox access; system SMS Inbox is never modified or deleted.
  - Fail-closed payment-only scope (`PAYMENT_ONLY`). OTPs, PINs, passwords, login codes, and personal SMS are strictly dropped.
  - `READ_PHONE_STATE` is used solely for dual-SIM slot attribution (SIM 1 / SIM 2).

### B. Foreground Service (`FOREGROUND_SERVICE_SPECIAL_USE`, subtype `sms_listener`)
- **In-app prominent disclosure:** Shown via `PrivacyDisclosures.showBackgroundDisclosure(...)` before enabling persistent monitoring or requesting `POST_NOTIFICATIONS`.
- **Subtype declaration:** `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE = "sms_listener"` in `AndroidManifest.xml`.
- **Justification:** Maintains reliable payment SMS receipt monitoring and burst-coalesced inbox fallback while the app is closed, with a visible status notification and instant pause/disable toggle in Settings.

### C. Battery Optimization Exemption (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
- **In-app prominent disclosure:** Shown via `PrivacyDisclosures.showBatteryDisclosure(...)` before launching the system exemption dialog.
- **Justification:** Optional setting requested so merchant payment alerts are processed reliably in real time during Doze mode. Declining leaves periodic WorkManager synchronization active.

### D. App Metadata & Assets
- **Title:** `NexOra-SMS-Reader` (17 characters; within 30-character limit; no emojis, ALL CAPS, or promotional claims).
- **Backup posture:** `allowBackup="false"` with explicit `backup_rules.xml` and `data_extraction_rules.xml` exclusions.
- **Languages in AAB:** `bundle.language.enableSplit = false` (all 30 locales available offline for dynamic in-app switching).

---

## 3. Google Play Data Safety Form Mapping

| Data Type | Collected | Shared | Purpose | Encrypted in Transit | User Deletion |
| --- | --- | --- | --- | --- | --- |
| **Financial info / Purchase history** *(extracted payment SMS fields)* | Yes | No *(sent only to user's bound project)* | App functionality | Yes (HTTPS only) | Yes (Clear Local History / Project Delete / Remote Delete where supported) |
| **App info & performance / Device ID** *(random install UUID)* | Yes | No | Key attribution & security | Yes (HTTPS only) | Yes (Clear app data / uninstall) |
| **Personal messages / OTPs / Contacts / Location / Media** | **No** *(blocked locally)* | **No** | N/A | N/A | N/A |

- **Privacy Policy URL:** Host `/docs/release/PRIVACY-POLICY.md` at a stable public HTTPS URL (e.g., GitHub Pages or public repo view) and enter that URL in Play Console.

---

## 4. Physical Dual-SIM Device QA Matrix (Phase D)

Test using the **signed release build** (not debug) on Android 7–16 hardware:

- [ ] Fresh install shows empty-project zero-state; no silent foreground service starts before background disclosure acceptance.
- [ ] Tapping SMS, Notifications, Battery Optimization, or *Grant All Permissions* displays the localized prominent disclosure **before** each OS prompt.
- [ ] Declining any disclosure (*Not Now*) leaves the app usable without nagging loops.
- [ ] Re-visiting **Settings → Privacy & Permission Disclosures** displays all four notice sections cleanly (including RTL Arabic/Urdu/Persian/Pashto spot-check).
- [ ] Add Project dialog has exactly **3 inputs** (`Project Name`, `Database URL`, `Reader Key`) and binds cleanly with live backend.
- [ ] Verified **bKash**, **Nagad**, and **Rocket** payment SMS parse and sync with correct SIM slot attribution.
- [ ] **OTP, PIN, password, login code, and personal SMS** are strictly rejected and never uploaded.
- [ ] Original Android SMS Inbox remains **100% unmodified**.
- [ ] Offline capture → reconnect drains queue automatically without duplicates.
- [ ] Doze mode, process kill, and device reboot recover monitoring and pending syncs.
- [ ] Closing the app keeps the project; deleting the project revokes/stops syncing cleanly.
- [ ] Clean upgrade install from prior version preserves encrypted records and preferences.

---

## 5. GitHub Releases & Play Staged Rollout (Phase E)

1. **GitHub Secrets** *(Repository Settings → Secrets → Actions)*:
   - `ANDROID_UPLOAD_KEYSTORE_BASE64`
   - `ANDROID_UPLOAD_STORE_PASSWORD`
   - `ANDROID_UPLOAD_KEY_ALIAS`
   - `ANDROID_UPLOAD_KEY_PASSWORD`
2. **Certificate Pin:** Copy SHA-256 fingerprint of the upload/release certificate (lowercase hex, no colons) into `Brand.CERT` before tagging `v1.2`.
3. **CI & Tag:** Push clean baseline to `main` → verify `android-ci.yml` (including Ruby YAML AST check) and `codeql.yml` are green → push tag `v1.2` to trigger `android-release.yml` Draft Release.
4. **GitHub Release Promotion:** Verify `app-release.apk`, `app-release.aab`, `SHA256SUMS.txt`, R8 mapping archive, and build provenance attestation → publish Draft → Public.
5. **Google Play Rollout:** Internal Testing → Closed Testing → Production staged rollout (**10% → 50% → 100%**).

### Rollback Triggers (Pause Rollout Immediately If Any Occur)
- Play Console policy or restricted-permission warning.
- Crash-free session rate drop or ANR spike.
- Release certificate pin mismatch blocking valid syncs (`TAMPERED_CERTIFICATE` / `RELEASE_CERTIFICATE_NOT_CONFIGURED`).
- Any non-payment/OTP message detected in parser or sync telemetry.
