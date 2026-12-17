# Phase 2.1 — Encrypted Storage & Credential Vault Verification

## 1. Local Implementation Verified
- **Engine (`AndroidKeyStoreCipher.java` & `CryptoEngine.java`):** Uses `AndroidKeyStore` (`AES/GCM/NoPadding`, 256-bit key, random 12-byte IV, 128-bit authentication tag) wrapped in a versioned binary envelope (`NXRA`, version `1`). No plaintext fallback exists on hardware/keystore failure (`throws GeneralSecurityException`).
- **SMS Storage (`Store.java`):** Persists SMS records solely in encrypted binary file `sms_store.enc` under `Context.getFilesDir()`. Plaintext `sms_store.json` is never written (`security-gate.sh` actively enforces absence of `FileOutputStream.*sms_store.json`). On migration from pre-existing legacy `sms_store.json`, multi-target or uncertain ownership records are forced to `OwnershipState.LEGACY_UNVERIFIED` with `syncState = SYNC_DISABLED`, and the legacy plaintext file is deleted/blocked from re-sync.
- **Project Credentials (`Projects.java` & `Project.java`):**
  - `Project.toMetadataJson()` serializes only `id`, `name`, `slot`, `methods`, `active`, `lastOk`, `lastError`, `requiresReauth`. `dbUrl` and `key` (`Reader Key`) are excluded.
  - Sensitive credentials (`dbUrl`, `key`) are stored encrypted inside `project_creds.enc` under `getFilesDir()`.
  - `Prefs.sp(ctx)` stores only non-sensitive metadata (`projects_meta_v2`) and clears legacy `projects` preference entries after migration.
  - If decryption of `project_creds.enc` or `sms_store.enc` fails (corrupted file, tampered ciphertext, keystore key loss), `Store.isIntegrityFailed()` / `Project.requiresReauth` triggers **fail-closed** stoppage (`SYNC_STOPPED` / `REAUTH_REQUIRED`).

## 2. Local Automated Test Evidence
- **`EncryptedStorageAndCredentialsRobolectricTest` (7/7 passed):**
  - Verifies AES-GCM ciphertext uniqueness across encryptions and tamper detection (`GeneralSecurityException` on flipped ciphertext byte).
  - Verifies `sms_store.enc` on disk contains zero plaintext TrxIDs, phone numbers, or SMS bodies; swapping/corrupting keystore sets `Store.isIntegrityFailed() == true` and yields zero queued uploads.
  - Verifies `project_creds.enc` contains zero plaintext `dbUrl` or `Reader Key`, `SharedPreferences` `projects` key is absent, `maskedEndpoint()` never reveals full host or key, and corrupted vaults transition projects to `requiresReauth = true` (`REAUTH_REQUIRED`).
- **`MultilingualAndLocaleRobolectricTest` (4/4 passed):** Proves switching languages preserves `project_creds.enc`, `dbUrl`, `key`, and encrypted `sms_store.enc` records cleanly.
- **`security-gate.sh`:** Confirms zero `.put("dbUrl"`, `.put("key"`, `putString("projects"`, or plaintext `sms_store.json` writes exist in production Java code.

## 3. Verification Boundaries
- **Verified locally:** Robolectric SDK 36 + `EphemeralTestEngine` AES-256-GCM storage/vault tests and static security gates.
- **Not verified here:** Hardware-backed `StrongBox` / `TEE` KeyStore execution on physical Android devices (Robolectric does not include hardware TEE).
- **Not verified remotely:** GitHub `main` (`ade67e16...`) comparison via live git clone.
