# Phase 2 Credential Protection

## Sensitive Credentials Hardened
Legacy `Project.java` and `Projects.java` serialized `dbUrl` and Reader `key` directly into `SharedPreferences` (`"projects"`). That exposed endpoint URLs and secrets in XML preferences and backup surfaces.

## Split Storage Design
1. **Non-Sensitive Metadata (`projects_meta_v2` in `SharedPreferences`):**
   - `Project.toMetadataJson()` writes only `id`, `name`, `slot`, `methods`, `active`, `lastOk`, `lastError`, and `requiresReauth`.
   - `Project.java` never writes `"dbUrl"` or `"key"` to `SharedPreferences` JSON.
2. **Encrypted Credential Vault (`project_creds.enc` in `filesDir`):**
   - `Projects.java` encrypts `{ projectId: { dbUrl, key } }` under `AndroidKeyStore` AES-256-GCM (`nexora_project_creds_aes_v1`, AAD `nexora:project_creds:v1`, `"NXE2"` envelope) with atomic `.tmp` + `fsync` + read-back verification.
3. **Legacy Migration & Fail-Closed Re-Authentication:**
   - Existing `"projects"` entry in `SharedPreferences` is parsed once via `Project.fromLegacyJson`, written and verified in `project_creds.enc`, saved as `projects_meta_v2`, and stripped via `commit()`.
   - If `project_creds.enc` is missing, tampered, or undecryptable under Keystore, projects are marked `requiresReauth = true` with `lastError = REAUTH_REQUIRED` (clear error prompt shown in UI; credentials are never guessed).
4. **Exposure Prevention:**
   - `Project.maskedEndpoint()` masks hosts in `MainActivity.java` (`ab***domain`) and displays re-verification state when `requiresReauth` is set.
   - `AndroidManifest.xml` preserves `android:allowBackup="false"` and `android:usesCleartextTraffic="false"`.
   - `Api.java` sanitizes errors and never interpolates keys or tokens into exception messages.

## Verification Status

- **Implemented:** `Project.java`, `Projects.java`, `MainActivity.java`, `AndroidManifest.xml`.
- **Locally tested:** `EncryptedStorageAndCredentialsRobolectricTest.projectCredentialsAreNeverStoredPlaintextAndFailClosedOnCorruption` and `projectsMigratesLegacyPlaintextPreferencesToEncryptedVault` passed cleanly; `security-gate.sh` checks prohibit `putString("projects")` and credential JSON keys.
- **GitHub CI verified:** Pending remote CI run.
- **Backend emulator verified:** Not applicable.
- **Production verified:** Not verified.
- **Physical device verified:** Not verified on hardware `AndroidKeyStore`.
- **Owner action required:** Verify `project_creds.enc` creation and project credential re-entry UX on physical hardware.
