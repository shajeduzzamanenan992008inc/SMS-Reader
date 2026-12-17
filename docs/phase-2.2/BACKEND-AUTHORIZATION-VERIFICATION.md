# BACKEND AUTHORIZATION & DATA PRIVACY VERIFICATION

- **Status Summary:**
  - **Implemented:** `BackendAuthorization.java`, `PaymentPayload.java`, `IntegritySeal.java`, `Sync.java`, `Api.java`, `firebase/database.rules.json`, `supabase/migrations/`.
  - **Locally verified:** `SyncAuthorizationAndHttpSentinelTest`, `OwnershipAndIsolationTest`, `SmsParserAndPayloadTest`, `scripts/security-gate.sh`, `scripts/test-security-gate.mjs` (19/19), `scripts/validate-firebase-rules.mjs`, `scripts/validate-supabase-migrations.mjs`, and `scripts/test-supabase-pglite.mjs`.
  - **Emulator verified:** `scripts/run-firebase-emulator-ci.sh` (42 assertions) & real PostgreSQL PGlite (`PostgreSQL 19.0 / PGlite 0.6.0`).
  - **Owner action required:** Deploy Supabase / Firebase auth backend issuing project-scoped `authToken` and server-resolved `backendProjectId` via Google/Admin provisioning (`firebase/bootstrap/provisionProjectOwner.mjs`).
  - **Blocked / Not verified:** Live production backend uploads (held fail-closed with `SYNC_AUTHORIZATION_BLOCKED` until backend auth contract is deployed).

## 1. Verified Security Invariants

- **Fail-Closed Upload & Activation Gate:** Both `Sync.flush()` (`SYNC_AUTHORIZATION_BLOCKED`) and `ReaderActivation.verify()` (`ACTIVATION_CONTRACT_BLOCKED`) halt with zero unauthorized network traffic unless `backendProjectId` (`^[A-Za-z0-9_-]{3,64}$`) and non-empty `authToken` are present.
- **Single-Project Strict Ownership:** Only `ASSIGNED` incoming credit SMS for a single owner project enter the upload queue (`UNASSIGNED`, `AMBIGUOUS`, `LEGACY_UNVERIFIED` never upload).
- **Unknown SIM Isolation:** `Project.accepts()` prevents unknown SIM (`slot == 0`) from matching SIM 1 or SIM 2 projects.
- **Cross-Project Isolation:** `Api.putProjectScopedPayment()` and `Store.updateForOwner()` enforce `s.isAssignedTo(p.id)`; `Sync.crossBlock()` and cross-project mutations remain completely removed and fail CI checks if reintroduced.
- **Zero Raw SMS / OTP / PIN Egress:** `PaymentPayload`, `check-executable-sms-refs.mjs`, Firebase rules, and PostgreSQL triggers/constraints reject `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, and `auth_code`.
- **Encrypted Local Storage:** Android Keystore AES-256-GCM backs both `Store.java` and `Projects.java` credentials vault.
