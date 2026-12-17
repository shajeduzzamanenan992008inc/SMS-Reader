# PROJECT UI REQUIREMENT RECONCILIATION REPORT

- **Status Summary:**
  - **Implemented:** Simplified `app/src/main/res/layout/dialog_project.xml` and `MainActivity.showProjectDialog()`, updated localized labels in `values/strings.xml`, `values-en/strings.xml`, and `values-bn/strings.xml`.
  - **Locally verified:** `ReaderActivationAndDialogTest` confirms SIM (`rgSim`) and payment method (`cbBkash`, `cbNagad`, `cbRocket`) views are absent from `dialog_project.xml`, new Add Project defaults cleanly while remaining activation-gated, and Edit Project updates only `name` while preserving any existing migrated `slot` and `methods` filters intact. Resource parity verified (172 English / 171 translatable Bengali keys).
  - **Owner action required:** None for UI structure (verified ready).
  - **Blocked / Not verified:** Live visual inspection on Android Streaming Emulator / physical device (headlessly verified via Robolectric layout inflation and `MainActivity` dialog interaction).

## 1. Before vs. After Reconciled Project Dialog

| Control | Before Phase 2.2 | After Phase 2.2 | Status |
|---|---|---|---|
| Project Name (`etPName`) | Present | Present | Preserved |
| Database URL (`etPUrl`) | Present (`boxConn`) | Present (`boxConn`) | Preserved |
| Reader Key (`etPKey`) | Present (`boxConn`) | Present (`boxConn`) | Preserved |
| SIM Filter (`rgSim`, `rbAny`, `rbSim1`, `rbSim2`) | Exposed in UI | Removed from UI | Reconciled |
| Method Filter (`cbBkash`, `cbNagad`, `cbRocket`) | Exposed in UI | Removed from UI | Reconciled |
| Menu Item `project_opt_edit` | `"Edit (Name / SIM / Methods)"` | `"Edit Project"` / `"প্রজেক্ট সম্পাদনা"` | Reconciled |

## 2. Preserved Internal Compatibility

- New projects created via UI default internally to `slot = 0` (any SIM) and `methods = ""` (all supported payment providers).
- Editing an existing project preserves its stored `slot` and `methods` values without clobbering historical routing rules.
- `ProjectRouter`, `SimSlot`, `SmsParser`, `Projects` AES-256-GCM vault, and Firebase RTDB contracts remain untouched and fully compatible.
