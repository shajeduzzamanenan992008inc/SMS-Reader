# Reader API Contract & Key-Gen Backend Gap Analysis

**Android Client:** `Api.java`, `ReaderActivation.java`, `HttpError.java`, `Sync.java`, `DashboardDialogs.java`  
**Reference Backend (Read-Only):** `NexOra-Database-key-Gen` (`backend/api/v1/reader.py`, `backend/api/v1/universal.py`, `backend/services/project_service.py`, `backend/errors.py`)

---

## 1. Endpoints Consumed by NexOra-SMS-Reader

| Operation | Method & Path | Request Payload / Headers | Authoritative Response Fields |
|---|---|---|---|
| **One-Time Activation** | `POST /api/v1/reader/activate` | `{"reader_key", "supabase_url", "device_id", "project_name"?}` | `status`, `project_id`, `project_name`, `installation_id`, `device_credential`, `activated_at` (+ optional `key_type`, `key_type_name`, `permissions`, `expires_at`, `reader_id`, `reader_name`) |
| **Universal Key Auth** | `POST /api/v1/access/authenticate` | `{"key", "permission", "project_id"?, "device_id", "device_name", "device_model"}` | `authenticated`, `project{id, name}`, `key{id, hint, fingerprint, type, type_name, permissions[], expires_at}`, `device{id}` |
| **Heartbeat** | `POST /api/v1/reader/heartbeat` | `Authorization: Bearer <device_credential>`, `{"timestamp"?}` | `status`, `project_id`, `project_name`, `timestamp` (`401`/`403` -> fail-closed credential wipe) |
| **Reader Status Check** | `GET /api/v1/reader/status` | `Authorization: Bearer <device_credential>` | `status`, `project_id`, `project_name`, `installation_id` (`401`/`403` -> fail-closed revocation) |

---

## 2. Error Envelope & HTTP Status Mapping

`HttpError` parses the authoritative nested `NexOra-Database-key-Gen` `errors.py` envelope:
```json
{
  "error": {
    "code": "KEY_ALREADY_USED",
    "message": "...",
    "request_id": "...",
    "details": { "retry_after_seconds": 75, "fields": { "supabase_url": "..." } }
  }
}
```
Legacy flat `{"error":"CODE"}` envelopes remain supported. HTTP `429` extracts `Retry-After` header OR `details.retry_after_seconds`. HTTP `422` (`validation_error`) inspects `details.fields` to distinguish `supabase_url`/`database_url` errors from `project_name` or `reader_key` validation errors.

---

## 3. Documented Contract Gaps in `NexOra-Database-key-Gen` (Proposed Patch — Do Not Auto-Apply)

Per Phase 2.7 rules, `NexOra-Database-key-Gen` was NOT modified. Exact backend contract gaps observed in commit `0be7e77ef`:

1. **`POST /api/v1/reader/activate` omits canonical reader & universal key metadata (`project_service.py:1850-2145`):**
   - Currently returns only `{status, project_id, project_name, installation_id, device_credential, activated_at}` and does not check `nexora_key_types` or return `key_type`, `key_type_name`, `permissions`, `expires_at`, `reader_id`, or `reader_name`.
   - **Android Workaround (Implemented):** `Project` safely records `null`/empty `reader_name` as unprovided (`R.string.reader_name_gap`) instead of fabricating a synthetic name, and consumes optional universal fields when present.
2. **`POST /api/v1/access/authenticate` does not issue a `/api/v1/reader/heartbeat` `device_credential` (`universal_service.py:3325`):**
   - Universal authentication validates any of the 20+ key types and registers `nexora_devices`, but does not mint a `device_credential` token accepted by `/api/v1/reader/heartbeat`.
3. **Pooler URI normalization on `/api/v1/reader/activate` (`reader.py`):**
   - Backend rejects raw `postgres://` / `postgresql://` URLs with `400 INVALID_DATABASE_URL`, expecting `https://<ref>.supabase.co`.
   - **Android Handling (Implemented):** `SupabasePoolerConfig` extracts `https://<ref>.supabase.co` from `postgres://postgres.<ref>:...@...pooler.supabase.com...` when supplied in `?supabase_url=`.

### Proposed Owner-Review Patch (`NexOra-Database-key-Gen` — Informational Only)
- Extend `ActivateReaderResponse` in `backend/api/v1/reader.py` & `project_service.activate_reader()` to include `reader_id`, `reader_name`, `key_type`, `key_type_name`, `permissions`, and `expires_at` sourced from `nexora_keys` / `nexora_key_types`.
- Optionally allow `/api/v1/access/authenticate` (when `permission == "device_access"`) to return `installation_id` + scoped `device_credential` so non-`reader` universal key types can execute `/api/v1/reader/heartbeat` directly.
