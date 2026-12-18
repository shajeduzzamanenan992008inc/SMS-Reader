# Reader API End-to-End Contract Report — NexOra-SMS-Reader

---

## 1. Endpoint Coverage

| API Endpoint | Client Entry Point | Auth Header / Payload | Error Handling & Status Transitions |
|---|---|---|---|
| `POST /api/v1/reader/activate` | `Api.activatePlatformReader()` via `ReaderActivation.activateViaNexoraPlatform()` | JSON `{project_name, supabase_url, reader_key, device_id}` | `200 OK` -> stores `project_id`, canonical `project_name`, `installation_id`, `device_credential`; `400 KEY_INVALID_STATE` routes cleanly to `/api/v1/access/authenticate`; `409 KEY_ALREADY_USED` / `410` / `403` / `422` / `429` mapped accurately. |
| `POST /api/v1/access/authenticate` | `Api.authenticateUniversalKey()` via `ReaderActivation` & `Sync.verifyPlatformStatusNow()` | JSON `{key, platform:"android", permission:"device_access", project_id?, device_id, device_name, device_model}` | Validates `authenticated=true`, `project.id`, `key.type`, `device_access` in `key.permissions`, `device.id`, and normalized `project.name` against `expectedProjectName`. Supports 4–200 char keys (`isValidUniversalKey`). |
| `POST /api/v1/reader/heartbeat` | `Api.sendPlatformHeartbeat()` inside `Sync.syncAuthorizedProject()` | `Authorization: Bearer <device_credential>` | Confirms active project ownership (`project_id` match) and canonical project name sync. HTTP `401`/`403`/`410` triggers immediate `Projects.revokePlatformSession()`. |
| `GET /api/v1/reader/status` | `Api.checkPlatformStatus()` via `Sync.verifyPlatformStatusNow()` & `DashboardDialogs` | `Authorization: Bearer <device_credential>` | Verifies installation status on demand from Project Inspect dialog; wipes credentials & marks `REAUTH_REQUIRED` on HTTP `401`/`403`/`410`. |
| `preflight_nexora_reader_key` & `consume_nexora_reader_key` (Supabase RPC) | `ReaderActivation.preflightSupabaseKey()` / `activateViaSupabaseRpc()` | Bearer JWT + `p_reader_key`, `p_device_id`, `p_recovery_proof` | Non-destructive preflight checks name/key/schema before atomic consume; lost HTTP responses (`504`/`IOException`) retain `pending_activation_nonces_v1` and replay identically with `recovered=true`. |

---

## 2. Verified Concurrency & Recovery Evidence
- **Concurrent One-Time Activation Race**: Two parallel worker threads executing `ReaderActivation.activateOneTimeProject()` against an atomic single-redemption backend result in strictly `1 ACTIVATED` and `1 KEY_ALREADY_USED` (`Phase28ProductionCertificationTest.concurrentActivationAndLostResponseNonceRecovery`).
- **Interrupted Activation Recovery**: HTTP `504` mid-activation preserves `pending_activation_nonces_v1` for `(endpoint, keyFingerprint)` and replays the exact `p_recovery_proof` UUID cleanly (`recovered=true`).
- **Runtime Revocation Enforcement**: Both `403 INSTALLATION_REVOKED` (on `reader` `device_credential` heartbeat) and `410 KEY_REVOKED` (on `device` universal key authenticate) wipe sensitive tokens/keys in `project_creds.enc` and block subsequent `Sync.flush()` calls locally with `REAUTH_REQUIRED` and `0` outbound network calls.
- **Limitation**: Executed against local loopback HTTP server mocks in Robolectric; live network execution against deployed Key-Gen infrastructure remains an external owner gate.
