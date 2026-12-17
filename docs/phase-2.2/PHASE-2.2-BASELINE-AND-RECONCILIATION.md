# PHASE 2.2 — WORKSPACE BASELINE & GITHUB RECONCILIATION

- **App:** `NexOra-SMS-Reader`
- **Package:** `com.omega.nexora`
- **Target GitHub Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader` (`main`)
- **Audited Commit Reference:** `9de27dceaed2e5333bc886459054a61830242e61be33a25a2f33fa31284bc71b`

## 1. Workspace Git & Directory Baseline

| Check | Observed State | Status |
|---|---|---|
| `.git` directory | Absent in AI Studio container (`NO_GIT_DIR_IN_WORKSPACE`) | Locally observed |
| GitHub API (`actions/runs/50025679343`) | HTTP `404` (private / unauthenticated container access) | Blocked / Unverified remotely |
| `Reference/` directory | Absent in container | Preserved / Excluded in `.gitignore` & `security-gate.sh` |
| `NexOra-Database-key-Gen/` directory | Absent in container | Preserved / Excluded in `.gitignore` & `security-gate.sh` |
| Prior phase report directories | `docs/identity-migration/` (8), `docs/phase-2/` (13), `docs/phase-2.1/` (8), `docs/multilingual/` (9) | Locally verified |
| Java + Android Views architecture | Preserved (`MainActivity.java`, XML layouts, AppCompat/Material Views) | Implemented & Verified |
| Bengali (`bn-BD`) + English (`en`) localization | Preserved and extended for Phase 2.2 strings (100% parity) | Locally verified |

## 2. Reconciled Phase 2.2 Findings vs. Prior State

1. **Release Signing Defect (Resolved Locally):** `app/build.gradle` previously lacked `signingConfigs.release` and failed-closed secret enforcement, and `.github/workflows/android-release.yml` omitted `KEY_ALIAS` during `"Build Signed Release APK and AAB"`.
2. **Brand Certificate Verification Gaps (Resolved Locally):** `Brand.CERT` remains `""` (fail-closed `RELEASE_CERTIFICATE_NOT_CONFIGURED`) until the production signing SHA-256 is pinned, and `Brand` now rejects malformed pins, placeholder pins, and debug signing certificates (`INVALID_CERTIFICATE_CONFIGURATION`, `DEBUG_CERTIFICATE_ON_RELEASE`).
3. **Firebase Reader Activation Contract Mismatch (Resolved Locally):** `MainActivity.java` and `Api.java` previously read/wrote legacy root `/readers/{key}`, which `firebase/database.rules.json` explicitly denies (`.read: false, .write: false`). Replaced with fail-closed `ReaderActivation` scoped strictly to `/projects/$projectId/readers/$readerKey` (`ACTIVATION_CONTRACT_BLOCKED` without authenticated project session).
4. **Add/Edit Project Dialog UI Mismatch (Resolved Locally):** `dialog_project.xml` and `MainActivity.java` previously exposed SIM slot (`rgSim`) and payment method (`cbBkash`, `cbNagad`, `cbRocket`) selectors in the UI. Removed from UI leaving strictly **Project Name**, **Database URL**, and **Reader Key**, while preserving internal routing compatibility (`ProjectRouter`, `SimSlot`, `SmsParser`, migrated filters).
