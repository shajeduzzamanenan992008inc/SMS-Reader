# MULTILINGUAL REGRESSION REPORT

- **Status Summary:**
  - **Implemented:** Full Phase 2.2 Bengali (`bn-BD`) and English (`en`) resource parity for updated Project edit labels, Firebase activation errors, and Brand integrity diagnostics.
  - **Locally verified:** Resource parity script + `MultilingualAndLocaleRobolectricTest` + `SmsParserLocalizationTest` passing inside `testDebugUnitTest`.

## 1. Resource Parity Verification

Checked XML resource sets across `app/src/main/res/`:
- `values/strings.xml`: **172** string entries (**171** translatable, `app_name` marked `translatable="false"`).
- `values-en/strings.xml`: **172** string entries (100% key match with default strings).
- `values-bn/strings.xml`: **171** translatable Bengali string entries (0 missing keys, 0 extra keys).

## 2. Phase 2.2 String Reconciliation

- Reconciled `project_opt_edit`: `"Edit Project"` (`en`) / `"প্রজেক্ট সম্পাদনা"` (`bn`), removing stale `SIM / Methods` text and removing unused dialog filter strings (`label_sim_filter`, `sim_option_any`, `label_method_filter`, `method_bkash`, `method_nagad`, `method_rocket`).
- Added localized diagnostics:
  - `err_activation_contract_blocked`
  - `err_invalid_reader_key_format`
  - `tamper_invalid_cert_config_msg_fmt`
  - `tamper_debug_cert_on_release_msg_fmt`
- `MultilingualAndLocaleRobolectricTest` verified every `R.string.*` entry loads non-empty in both `bn-BD` and `en`, future language tags remain unimplemented with English fallback, RTL direction resolves for `ar`/`ur`, and Activity locale switching preserves encrypted Projects and SMS records.
