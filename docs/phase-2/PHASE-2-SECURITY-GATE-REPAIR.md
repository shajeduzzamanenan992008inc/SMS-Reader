# Phase 2 Security Gate Repair

## Prior Defect
`scripts/security-gate.sh` and `scripts/test-security-gate.mjs` previously expected Kotlin/Compose packages (`core/network`, `domain/sync`, `BuildConfig`) and banned `READ_SMS` globally inside `AndroidManifest.xml` without inspecting the actual Java + Android Views architecture (`app/src/main/java/com/omega/nexora/`).

## Repaired Gate Rules (`scripts/security-gate.sh` & `scripts/lib/check-executable-sms-refs.mjs`)
1. **Explicit Java Path Verification:** Validates `app/src/main/AndroidManifest.xml` and `app/src/main/java/com/omega/nexora/`.
2. **Manifest Permission Allowlist & Confinement:**
   - Permits only the app's documented permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_SMS`, `READ_SMS`, `READ_PHONE_STATE`, `POST_NOTIFICATIONS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`, `BROADCAST_SMS`).
   - Enforces `android:allowBackup="false"` and `android:usesCleartextTraffic="false"`.
   - Prohibits referencing `READ_SMS`, `RECEIVE_SMS`, or `content://sms` in `Api.java`, `Sync.java`, `Store.java`, `Projects.java`, `Project.java`, or `PaymentPayload.java`.
3. **Secrets & Credential Scanning:** Blocks embedded PEM private keys, Google API keys (`AIza...`), JWTs, Supabase keys/`service_role`, `firebase-adminsdk`, and PostgreSQL connection URIs across `app/src/main`, `firebase`, `supabase`, `.github`, `public`, and `.env.example`, plus strict `\bservice_role\b` in Java sources.
4. **Logging & Comment-Aware Outbound Raw SMS Gate:**
   - Rejects `Log.*`, `printStackTrace()`, and `System.out`/`System.err` calls across `app/src/main/java/`.
   - Runs `check-executable-sms-refs.mjs` (updated for Java `s.body` / `sms.body` / forbidden JSON puts) on `Api.java`, `Sync.java`, `PaymentPayload.java`, and `BackendAuthorization.java`, failing closed on unexpected `grep` errors (`rc >= 2`).
5. **Phase 2 Structural Regression Checks:**
   - Forbids `"dbUrl"` / `"key"` metadata serialization and unknown-SIM bypass (`slot != 0 && smsSlot != 0`) in `Project.java`.
   - Forbids plaintext `putString("projects")` in `Projects.java`.
   - Forbids `crossBlock(`, `"other-project"`, and `sms_inbox/` in `Sync.java`; requires `BackendAuthorization` and `ProjectRouter.route`.
   - Requires `AndroidKeyStoreCipher|CryptoEngine` and forbids plaintext `sms_store.json` writes in `Store.java`.
6. **Git / Workspace Exclusion:** Rejects tracked `.env`, `local.properties`, keystores, `Reference/`, `NexOra-Database-key-Gen/`, `google-services.json`, `release-checksums.sha256`, and unapproved `public/` assets (`filter-public-assets.mjs`), while tolerating an empty all-whitespace container `.env` locally (never if tracked or non-empty).

## Verification Status

- **Implemented:** `scripts/security-gate.sh`, `scripts/test-security-gate.mjs`, `scripts/lib/check-executable-sms-refs.mjs`.
- **Locally tested:** `bash scripts/security-gate.sh` (exit 0) and `node --test scripts/test-security-gate.mjs` (**19/19 passed**, including `--require-git` synthetic fixtures, bypass attempts, comment false-positive checks, and fail-closed `grep` error handling).
- **GitHub CI verified:** Pending remote CI run (`--require-git` runs against live Git checkout in `android-ci.yml` and `android-release.yml`).
- **Backend emulator verified:** Not applicable.
- **Production verified:** Not applicable.
- **Physical device verified:** Not applicable.
- **Owner action required:** Ensure CI passes `--require-git` on branch `main`.
