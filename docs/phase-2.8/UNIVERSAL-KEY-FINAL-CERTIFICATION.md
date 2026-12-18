# Universal Key Final Certification — NexOra-SMS-Reader

**Reference Backend:** `NexOra-Database-key-Gen` (`db/migrations/009_universal_key_platform.sql`, `013_lifecycle_enhancements.sql`, `backend/services/universal_service.py`, `backend/services/project_service.py`)

---

## 1. Authoritative Key-Type Matrix (Zero Prefix Inference)

`ReaderActivation` and `Project` NEVER infer privileges from key prefixes (`RDR-`, `LIC-`, `DEV-`, `API-`, etc.). Capability evaluation relies 100% on server-returned `key.type`, `key.type_name`, `key.permissions`, `lifecycle`, and `device_policy`.

| Key Type ID | Default Permissions (`009_universal_key_platform.sql`) | Client Path in `NexOra-SMS-Reader` | One-Time Consumed Locally? | Verified Behavior |
|---|---|---|---|---|
| `reader` | `["read","device_access"]` (`binds=true, max_devices=1, can_regenerate=false`) | `POST /api/v1/reader/activate` -> `device_credential` + `installation_id` | **Yes (`USED`)** (when server metadata omits reusable flags) | Tested (`Phase27` + `Phase28`) |
| `device` | `["read","device_access"]` (`binds=true, max_devices=3, can_regenerate=true`) | `/reader/activate` `400 KEY_INVALID_STATE` -> fallback `POST /api/v1/access/authenticate` (`permission="device_access"`) | **No (`ACTIVE`)** | Tested (`Phase28`) |
| `custom` (configured with `device_access`) | Admin-configured `permissions` array | `/reader/activate` fallback or direct `authenticateUniversalKey()` | Derived from `isAuthoritativeOneTimeResult()` | Tested (`Phase27` + `Phase28`) |
| Remaining 18 built-in types (`license`, `api`, `admin`, `service`, `webhook`, `user`, `temporary`, `custom` default, `oauth_client`, `enterprise`, `trial`, `subscription`, `sandbox`, `production`, `developer`, `partner`, `access_token`, `ai_service`) | Default sets lack `device_access` (unless explicitly granted by server admin) | Fallback `POST /api/v1/access/authenticate` returns `403 PERMISSION_DENIED`; client also rejects missing `device_access` token | **No** (never consumed on failure) | **All 18 denied types tested in `Phase28ProductionCertificationTest`** |

---

## 2. Lifecycle & Storage Safety Guarantees

- **Strict One-Time Permanence (`reader`)**: Recorded in `Projects.recordConsumedReaderKey()` via SHA-256 fingerprint (`consumed_reader_key_hashes_v1`). Survives cache resets (`Projects.resetCacheForTesting()`), app restarts, and project deletion (`Projects.remove()`).
- **Non-One-Time Preservation (`device` / `one_time: false` / `max_devices > 1` / `can_regenerate: true`)**: Never written to `consumed_reader_key_hashes_v1`; encrypted in `project_creds.enc` under `AndroidKeyStoreCipher` AES-256-GCM (`key` never appears in `SharedPreferences` `projects_meta_v2`).
- **Failure Safety**: Network timeouts, `IOException`, `504` gateway failures, `KEY_NOT_FOUND`, `KEY_REVOKED`, `PERMISSION_DENIED`, `PROJECT_NAME_MISMATCH`, `DEVICE_LIMIT_REACHED`, and `RATE_LIMITED` never burn or mark a key consumed locally.
- **Prefix Downgrade Test**: Even keys prefixed with `RDR-` fail closed with `Status.PERMISSION_DENIED` if server JSON omits `device_access`; keys prefixed with `LIC-` pass ONLY when server JSON grants `device_access`.
