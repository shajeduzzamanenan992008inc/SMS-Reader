# Phase 2.1 — Security Gate & Release Signing Verification

## 1. Security Gate (`scripts/security-gate.sh`) Verification
- **Executed directly:** `bash scripts/security-gate.sh` -> **EXIT 0 (`SECURITY GATE PASSED`)**.
- **Self-test harness (`scripts/test-security-gate.mjs`):** **19/19 passed** (`node --test scripts/test-security-gate.mjs`).
- **Confirmed Active Checks:**
  1. Strict `AndroidManifest.xml` permission allowlist (blocks `SEND_SMS`, `READ_EXTERNAL_STORAGE`, etc.) + `allowBackup="false"` + `usesCleartextTraffic="false"`.
  2. Confinement of `READ_SMS` / `RECEIVE_SMS` / `content://sms` references outside `Api.java`, `Sync.java`, `Store.java`, `Projects.java`, `Project.java`, `PaymentPayload.java`.
  3. Zero embedded private keys, API keys (`AIza...`), JWTs, `service_role` secrets, or DB connection strings across source/config.
  4. Zero unredacted `Log.*`, `printStackTrace()`, or `System.out|err` calls in `app/src/main/java/`.
  5. Comment-aware AST/scanner check (`scripts/lib/check-executable-sms-refs.mjs`) confirming zero executable `s.body` usage in network/payload layers (`Api.java`, `Sync.java`, `PaymentPayload.java`, `BackendAuthorization.java`).
  6. Plaintext storage/credential & isolation guards (`crossBlock`, `"other-project"`, `sms_inbox/`, `slot != 0 && smsSlot != 0`, `putString("projects"`, `.put("dbUrl"`, `FileOutputStream.*sms_store.json` blocked).
  7. Exclusion check blocking `.env`, keystores (`*.jks`), `google-services.json`, `Reference/`, `NexOra-Database-key-Gen/`, and scratch artifacts.

## 2. Release Signing Verifier (`scripts/verify-release-signing.sh`) Verification
- **Self-test harness (`scripts/test-verify-release-signing.mjs`):** **13/13 passed**, covering matching/mismatched APK & AAB certificates, missing keystore/alias/password redaction, missing/empty R8 `mapping.txt`, `--allow-debug` enforcement, and Windows `apksigner.bat` / `.exe` tool discovery.
- **Live Debug Build Signing Verification:**
  ```
  STORE_PASS=android bash scripts/verify-release-signing.sh \
    --apk app/build/outputs/apk/debug/app-debug.apk \
    --mapping app/build/outputs/mapping/release/mapping.txt \
    --keystore debug.keystore --alias androiddebugkey --allow-debug
  ```
  - Result: `Signing verification completed cleanly.` (`V2 Signer: SHA-256 3938601903479982d86ea8b5b3b94c13ee0df3e96bd63ab3ea4ee4c885a3113c` verified against `debug.keystore` + R8 release `mapping.txt` verified non-empty; temporary `release-checksums.sha256` deleted afterward).

## 3. Release Pinning & Keystore Status
- `Brand.CERT` remains `""` intentionally so release builds fail closed (`RELEASE_CERTIFICATE_NOT_CONFIGURED`) until the app owner configures their real production release signing certificate SHA-256 and keystore secrets in GitHub Actions.
- **Not verified:** Actual production `.aab`/`.apk` signing with the owner's private upload/release keystore (kept outside container/repository for security).
