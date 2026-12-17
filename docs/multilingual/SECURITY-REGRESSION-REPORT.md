# Multilingual Security Regression Report

## 1. Security Controls Verified Untouched & Enforced
| Control | Status After Multilingual Work | Evidence |
|---|---|---|
| Raw SMS body privacy | **INTACT** | `scripts/lib/check-executable-sms-refs.mjs` & `SmsParserLocalizationTest` confirm zero raw Bengali/English SMS text enters HTTP payloads. |
| Encrypted SMS & credential vaults (`sms_store.enc`, `project_creds.enc`) | **INTACT** | `EncryptedStorageAndCredentialsRobolectricTest` (`7/7`) & `MultilingualAndLocaleRobolectricTest` confirm zero plaintext writes and zero data loss during locale switch. |
| Strict single-project ownership & isolation | **INTACT** | `OwnershipAndIsolationTest` (`7/7`) confirms `OwnershipState` logic and `Project.accepts` are unaffected by UI strings. |
| Fail-closed backend & integrity error tokens | **INTACT** | `SYNC_AUTHORIZATION_BLOCKED`, `REAUTH_REQUIRED`, and `RELEASE_CERTIFICATE_NOT_CONFIGURED` remain canonical untranslated protocol tokens (`Sync.java`, `Brand.java`). |
| Brand credit decryption (`Powered by Shajeduzzaman Enan`) | **INTACT** | `IdentityMigrationTest` (`6/6`) and `BrandPolicyTest` (`3/3`) pass cleanly. |
| Security Gate & Manifest Allowlist | **INTACT** | `bash scripts/security-gate.sh` (`19/19` tests) passes; only `android:localeConfig` and `android:supportsRtl="true"` were added to `AndroidManifest.xml` (no new permissions). |
