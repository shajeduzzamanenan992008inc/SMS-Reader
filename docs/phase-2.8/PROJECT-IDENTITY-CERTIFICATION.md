# Project Identity Certification — NexOra-SMS-Reader

---

## 1. Canonical Project & Reader Identity Model

`Project` tracks and encrypts/persists authoritative server identity fields without client-side fabrication:
- `backendProjectId` (`project_id`, stored inside AES-256-GCM `project_creds.enc`)
- `canonicalProjectName` (`project_name`)
- `readerId` (`reader_id`, defaulting cleanly to `installation_id` when returned by `/api/v1/reader/activate`)
- `readerName` (`reader_name` — strictly nullable; remains `""` when omitted by Key-Gen backend and displays localized `reader_name_gap` `"Not configured on server"` in UI, NEVER fabricated locally)
- `readerKeyId` (`reader_key_id` / `key_id`)
- `installationId` (`installation_id` / bound `device.id`)
- `keyTypeId`, `keyTypeName`, `keyPermissions`, `keyExpiresAt`
- `activationStatus`, `keyStatus`, `databaseProvider`, `schemaVersion`, `schemaCheckStatus`, `lastValidatedAt`

---

## 2. Fail-Closed Identity Alignment Checks
1. **Activation Name Check**: Both Supabase RPC (`p_expected_project_name`) and Key-Gen `/api/v1/reader/activate` + `/api/v1/access/authenticate` fallback reject mismatched project names with `PROJECT_NAME_MISMATCH` (`Status.PROJECT_NAME_MISMATCH`) and surface the canonical project name hint without consuming the key locally.
2. **Pre-Sync Identity Verification**: `BackendAuthorization.evaluate(p)` invokes `p.hasCanonicalIdentityMismatch()` checking `REVOKED`/`INACTIVE`/`DELETED`/`MISMATCH` states and comparing `canonicalProjectName` vs `p.name`. Mismatches halt upload with `IDENTITY_MISMATCH`.
3. **Runtime Heartbeat / Schema Drift**: `Sync.verifyPlatformStatusNow()` and `Sync.verifySchemaAndIdentityNow()` compare returned `project_id`, `project_name`, `reader_id`, and `reader_name` against local project state, locking down immediately on mismatch while allowing owner inspection/rename recovery via `BackendAuthorization.canVerifyOrManageSupabaseProject()`.
4. **Documented External Gap (`reader_name`)**: `NexOra-Database-key-Gen`'s `backend/services/project_service.py` `/api/v1/reader/activate` does not currently emit a `reader_name` column (it stores `installation_id` / `device_id`). Client handling is verified 100%; emitting custom reader labels requires an owner patch on the read-only Key-Gen server.
