# PHASE-2-SQL-SECURITY-AUDIT.md

তারিখ: 2026-12-19

## 1. Scope

1. Reference Key-Gen repository `_update_key_row()` and every caller (read-only).
2. Android/Supabase SQL surface: all seven migrations, Reader Key RPCs, and PGlite boundary tests added in Phase 2.

## 2. `_update_key_row()` — reference repository (read-only)

Definition: `/tmp/nexora-key-gen/backend/services/universal_service.py:2713`
```python
def _update_key_row(self, key_id, *, ..., sql: str, params: Sequence[Any], ...):
    ...
    cursor.execute(
        f"UPDATE reader_keys SET {sql} WHERE id = %s",
        tuple(params) + (key_id,),
    )
```
The SET clause is a raw SQL string parameter passed by the caller; values are bound parameters. The helper does **not** validate or allowlist the identifiers in `sql`.

Callers (only two, verified by recursive grep `_update_key_row`):
1. `activate_key` (`universal_service.py:2762`), call at `:2788`:
   - `sql="status = %s, activated_at = now(), deactivated_at = NULL"`, `params=(target_status,)` — fixed literal fragment, parameterized value.
2. `update_key` (`universal_service.py:3076`), call at `:3169`:
   - Input keys allowlisted by `allowed = {"permissions","scopes","tags","notes","metadata","max_usage","expiration_preset","expires_at","label"}` (`:3087-3097`); each maps to a hardcoded `updates["<column>"]` key.
   - `assignments` built from `updates.items()` columns (developer-controlled literal column names) and `params` list; values are bound via `%s` / `%s::text[]` / `%s::jsonb`.
   - No HTTP body or user-controlled string is interpolated into the SQL text.

Other `reader_keys` write paths checked: `deactivate_key` (`:2801`, literal SQL), `revoke_key` (`:2886`), `regenerate_key` (`:2968`), `revoke_device` (`:3236`, literal SQL), `generate_keys` (`:2338`), project deletion cleanup, and `project_service.py` key updates — all use static SQL strings with `%s` parameters.

### Boundary conclusion

- **Exploitable SQL injection through current callers: none found.** Values are parameterized; identifiers are fixed literals.
- **Defense-in-depth gap (open upstream):** `_update_key_row` accepts arbitrary SQL text. A future unsafe caller could inject identifiers/DDL. Phase 2 requires enforcement at the function boundary (e.g., replace `sql` with allowlisted column→value mapping and reject anything else).
- **Cannot be fixed in this task:** the reference repository is read-only by explicit rule (`DO NOT MODIFY, COMMIT, PUSH, OR CREATE FILES IN THE REFERENCE REPOSITORY`). No file was created or changed there. This remains an upstream owner action.

## 3. Repository-local SQL boundary (Supabase migrations)

### Static audit

- `EXECUTE`/dynamic SQL in migrations: only `supabase/migrations/202612180006_nexora_schema_init_identity_and_payment_fields.sql` uses `EXECUTE format('ALTER TABLE public.nexora_payments DROP CONSTRAINT IF EXISTS %I;', v_conname)` inside a DO block whose `v_conname` comes from `pg_constraint` catalog for the fixed table `nexora_payments` and fixed constraint pattern. `%I` safely quotes the identifier; no user input involved.
- All RPC parameters are bound via PL/pgSQL parameters in static SQL statements (`UPDATE ... WHERE k.key_hash = v_key_hash`, etc.).
- All SECURITY DEFINER functions pin `SET search_path = pg_catalog, public`; base helpers from 0001 are redefined in 0004 with the same pinned path.
- RPC execute grants: `REVOKE ALL ... FROM PUBLIC, anon; GRANT EXECUTE ... TO authenticated` (verified by PGlite catalog queries).
- Project deletion does not drop keys; `prevent_nexora_reader_key_reactivation` trigger blocks tampering with consumed key columns.

### New regression tests (PGlite / real PostgreSQL 19.0)

Added to `scripts/test-supabase-pglite.mjs` (section 26, before the final console line):

| Unsafe input | Assertion |
|---|---|
| `preflight_nexora_reader_key("RK-INJ'; DROP TABLE public.nexora_reader_keys; --", ...)` | Treated as plain hashed lookup → `ok:false`, `READER_KEY_NOT_FOUND`; table intact |
| `consume_nexora_reader_key` with SQLi-like key + malicious device_id + malicious project_name | Rejected with `READER_KEY_NOT_FOUND` (`P0002`); no dynamic execution |
| Valid key + project name `"PG Delta'; DELETE FROM public.nexora_payments; --"` in preflight and consume | `PROJECT_NAME_MISMATCH`; key stays `UNUSED`; existing payment row preserved |
| Read-only preflight with device_id `"dev'; DROP TABLE public.nexora_reader_keys; --"` and normalized valid name `"  pg   DELTA  "` | Preflight succeeds, key remains `UNUSED` |
| Oversized key (65 chars) | Raises `22023 INVALID_READER_KEY_FORMAT` |
| Empty device_id | Raises `22023 INVALID_DEVICE_ID` |
| All-NULL consume arguments | Raises `22023 INVALID_READER_KEY_FORMAT` |
| Post-payload catalog check | `nexora_reader_keys` and `nexora_payments` exist; `DELTA_INIT_TRX1` row still present |

Execution result: `node scripts/test-supabase-pglite.mjs` → **EXIT:0**, output:
`ALL REAL POSTGRESQL MIGRATION, RLS, ONE-TIME-KEY, PREFLIGHT, AUTO-INIT, BATCH-SYNC, IMMUTABILITY, QUARANTINE, SQL-INJECTION-BOUNDARY & OWNER-BOOTSTRAP ASSERTIONS PASSED`

## 4. Concurrency & atomicity verification

- One-time consumption: conditional `UPDATE ... WHERE k.status = 'UNUSED' ... AND can_write_nexora_project(...)` returns at most one row; PGlite suite exercises duplicate/replay/recovery paths; Phase24/Phase28 Android tests cover concurrent activation (one success, one `KEY_ALREADY_USED`) and lost-response recovery with nonce proof.
- Cross-project: consume checks membership (`can_write_nexora_project`) and project active/not deleted; non-member preflight returns generic `PERMISSION_DENIED` without leaking `project_name`/`reader_name` (PGlite assertion 25b).
- Transaction atomicity: key row update + installation upsert + audit in the same function call/transaction; recovery only for same auth user + device + nonce hash.

## 5. Remaining risk

| Risk | Severity | Location | Owner |
|---|---|---|---|
| `_update_key_row` accepts raw SQL SET fragment | Medium (defense-in-depth; no current unsafe caller) | `universal_service.py:2713` | Upstream Key-Gen |
| In-memory PGlite vs hosted Supabase extensions/permissions | Low | scripts/tests | Owner live verification |
