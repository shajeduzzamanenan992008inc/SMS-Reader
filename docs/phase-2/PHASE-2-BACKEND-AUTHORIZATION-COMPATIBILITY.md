# Phase 2 Backend Authorization and Contract Compatibility

## Authoritative Contract Comparison

### 1. Backend Rules & Migrations Inspected
- **Firebase RTDB (`firebase/database.rules.json`):**
  - Legacy `/sms_inbox` and `/readers`: explicit `".read": false, ".write": false` (denied for all clients).
  - Project-scoped payments: `/projects/$projectId/payments/$trx` requires `auth != null` AND membership under `/projects/$projectId/members/$uid/role` (`owner` or `reader`), immutable `projectId == $projectId`, `direction == 'CREDIT'`, `integritySeal` (string 16..128), optional `sender`, `timeDisplay` (note: legacy `time` key is rejected by `$other: ".validate": false`).
  - `/projects/$projectId/readers/$readerId/lastSeen` requires authenticated `owner` or `reader` membership.
- **Supabase PostgreSQL (`supabase/migrations/202611230001..0004`):**
  - Requires Supabase Auth (`auth.uid() IS NOT NULL`), project membership RLS (`FORCE ROW LEVEL SECURITY`, zero `anon` privileges), `idempotency_key`, `integrity_seal`, `direction = 'CREDIT'`, and `created_by = auth.uid()`.
  - Legacy body columns (`sms_body`, `raw_body`, `body`, `message`) quarantined.

### 2. Android Client Capability & Contract Gap
- The Android Java client collects only a Firebase `dbUrl` and a Reader `key`; it contains **no** Firebase Auth / Supabase Auth user sign-in flow, no `authToken` acquisition, and no authenticated mapping to a `$projectId`.
- Legacy `Sync.java` attempted unauthenticated writes to `/sms_inbox/{trx}` and `/readers/{key}/lastSeen`, which are now denied by backend rules.
- Embedding Firebase Admin SDK service accounts, Supabase `service_role` keys, or direct PostgreSQL URLs in Android APK is forbidden.
- Reader Keys alone (`readers/{key}/active`) are **not** trusted as SMS write authorization.

### 3. Fail-Closed Enforcement Implemented
- **Preserved Contract Methods (`Api.java`):** `isReaderActive(db, key)` and `sendHeartbeat(db, key, time)` retained for compatible Activation/Status checks.
- **Authorization Gate (`BackendAuthorization.java`, `Sync.java`, `Api.java`):**
  - `BackendAuthorization.evaluate(project)` returns `REAUTH_REQUIRED` if credentials are locked or `SYNC_AUTHORIZATION_BLOCKED` unless a valid `backendProjectId` and authenticated `authToken` exist.
  - Because current UI/project setup provisions only `dbUrl` and `key`, `Sync.flush()` fails closed with `SYNC_AUTHORIZATION_BLOCKED` and performs **zero** unauthorized `/sms_inbox/` or database writes.
- **Ready Scoped Upload Path (`Api.putProjectScopedPayment`, `PaymentPayload.buildProjectScoped`, `IntegritySeal.compute`):** Implements exact `/projects/{backendProjectId}/payments/{trx}` schema matching `firebase/database.rules.json` for future authenticated flows.

## Verification Status

- **Implemented:** `BackendAuthorization.java`, `PaymentPayload.java`, `IntegritySeal.java`, `Api.java`, `Sync.java`.
- **Locally tested:** `SyncAuthorizationAndHttpSentinelTest` proved `Sync.flush` fails closed with `SYNC_AUTHORIZATION_BLOCKED` and 0 HTTP requests, and `syncAuthorizedProject` writes solely to `/projects/{backendProjectId}/payments/{trx}.json?auth=...` with exact rule-compliant fields.
- **GitHub CI verified:** Pending remote CI run.
- **Backend emulator verified:** `validate-firebase-rules.mjs` (18+ checks), `run-firebase-emulator-ci.sh` (Firebase Database Emulator 33 assertions), `validate-supabase-migrations.mjs`, and `test-supabase-pglite.mjs` (PostgreSQL 19.0 RLS suite) all passed locally.
- **Production verified:** Not verified against live Firebase/Supabase project.
- **Physical device verified:** Not verified.
- **Owner action required:** To re-enable live payment uploads, provision an authenticated client login/token-exchange flow (Firebase Auth or backend session endpoint) that supplies a verified `authToken` and `backendProjectId` to `Project` without shipping privileged server credentials in the APK.
