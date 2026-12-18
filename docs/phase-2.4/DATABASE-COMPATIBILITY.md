# Database Compatibility & Schema Governance

This document records exact schema contracts across Android local Room persistence, Supabase PostgreSQL migrations (`0001`–`0005`), and Firebase Realtime Database rules, plus compatibility with the separate key-generation system (`NexOra-Database-key-Gen`, left completely unmodified).

---

## 1. Local Android Database (`NexoraDatabase`, Version `1`)

- **Exported Schema:** `app/schemas/com.omega.nexora.NexoraDatabase/1.json` (`exportSchema = true`).
- **Tables & Columns:**
  - `sms_records` (PK: `id`):
    - `idempotency_key` (unique index `index_sms_records_idempotency_key`)
    - `trx`, `method`, `amount`, `time_ms`, `slot`
    - `ownership_state`, `owner_project_id`, `sync_state`, `candidate_count`
    - `lifecycle_state`, `scope_category`, `retry_count`, `last_attempt_at`, `last_sync_error`, `server_ack_ref`
    - `encrypted_envelope` (AES-256-GCM Base64 ciphertext holding `address`, `body`, `from`)
    - `created_at`, `updated_at`
    - Composite indices: `(sync_state, time_ms)`, `(owner_project_id, sync_state)`, `(lifecycle_state, time_ms)`, `(trx)`.
  - `deleted_project_tombstones` (PK: `project_id`):
    - `project_id`, `deleted_at`, `reason`.
- **Upgrades & Backward Compatibility**:
  - Legacy `sms_store.json` is automatically migrated on startup into `sms_store.enc` + `sms_records` without data loss; multi-target legacy items are downgraded fail-closed to `LEGACY_UNVERIFIED`.
  - Future Room schema bumps must provide explicit `Migration(1, 2)` paths (no `fallbackToDestructiveMigration()` is enabled).

---

## 2. Supabase PostgreSQL Schema (`supabase/migrations/202611230001..202612170005`)

| Migration | Responsibility | Compatibility & Hardening |
|---|---|---|
| `0001` | `nexora_projects`, `nexora_project_members`, `nexora_reader_installations` | `FORCE ROW LEVEL SECURITY`, zero `anon` privileges, role helpers (`is_nexora_project_member`, `can_write_nexora_project`, `is_nexora_project_owner`), unnamed `UNIQUE (project_id, device_id)` constraint `nexora_reader_installations_project_id_device_id_key`. |
| `0002` | `nexora_payments`, `enforce_nexora_payment_immutability` | Composite uniques `uq_nexora_payments_project_method_trx` and `uq_nexora_payments_project_idempotency`; strictly excludes raw SMS columns (`body`, `sms_body`, `raw_body`, `otp`, `pin`, `auth_code`); `used` monotonic (`false -> true` only). |
| `0003` | Legacy column quarantine | Dynamic `REVOKE SELECT/INSERT/UPDATE` on legacy raw-body columns (`sms_body`, `raw_body`, `body`, `message`) on `merchant_payments` / `sms_payments`. |
| `0004` | Owner bootstrap & anti-orphan hardening | `create_nexora_project` + `can_select_bootstrapping_nexora_project` + `protect_last_nexora_project_owner` + `owner_user_id` & cross-project `project_id` immutability. |
| `0005` | One-time Reader Keys, deactivation & batch sync | Adds `active`, `deleted_at` to `nexora_projects`; creates `nexora_reader_keys` (`status IN ('UNUSED','USED','REVOKED')`, SHA-256 `key_hash`); `prevent_nexora_reader_key_reactivation` trigger; `consume_nexora_reader_key`; `deactivate_nexora_project`; `ingest_nexora_payments_batch`. |

- **Idempotency Verified:** Real PostgreSQL 19.0 (`PGlite`) executes migrations `0001` through `0005` cleanly in sequence AND re-executes all 5 idempotently without errors.
- **Pooler Compatibility (`Supavisor` Tx `6543` / Session `5432`):** Notice `consume_nexora_reader_key`, `deactivate_nexora_project`, and `ingest_nexora_payments_batch` run inside single stateless HTTP PostgREST RPC calls, avoiding session-level prepared statements or transaction-pooling pitfalls (`6543`) completely.

---

## 3. Separate `NexOra-Database-key-Gen` & Firebase RTDB Boundary

- `NexOra-Database-key-Gen` generates Reader Keys (`RK-*`); it must provision SHA-256 key hashes (`encode(digest(convert_to(upper(btrim(key)), 'UTF8'), 'sha256'), 'hex')`) into `public.nexora_reader_keys` with `status = 'UNUSED'` for live Supabase key consumption. No files in `NexOra-Database-key-Gen` were modified here.
- `firebase/database.rules.json` remains verified via emulator tests (`42` assertions), enforcing strict project-scoped auth (`$projectId`) and rejecting unauthenticated/raw-body writes, while lacking an atomic server-side Cloud Function to flip `active: true -> USED` (documented in `BACKEND-INTEGRATION-BLOCKERS.md`).
