# Phase 3.1.3 — Reader Key SQL Write Inventory

## Purpose

List every executable SQL write path that touches `reader_keys` in the Key Gen
reference repository, with exact file/line evidence.

## Evidence sources

- `backend/services/project_service.py`
- `backend/services/universal_service.py`
- `backend/db.py`
- `db/migrations/005_nexora_projects.sql`
- `db/migrations/009_universal_key_platform.sql`

## Canonical write inventory

### Reader Key generation

- `backend/services/project_service.py:L246-L260` — `INSERT INTO reader_keys`
- This path writes a new key row during project key generation.

### Reader Key activation and consumption

- `backend/services/project_service.py:L1958-L2126` — atomic activation block
- `backend/services/project_service.py:L1987-L1995` — `SELECT ... FROM reader_keys WHERE key_hash = %s FOR UPDATE`
- `backend/services/project_service.py:L2035-L2045` — `UPDATE reader_keys SET status = 'expired' WHERE id = %s`
- `backend/services/project_service.py:L2068-L2073` — `UPDATE reader_keys SET status = 'used', used_at = %s WHERE id = %s`

### Reader Key expiration sweep

- `backend/services/project_service.py:L1425-L1433` — lazy expiry sweep
- `backend/services/project_service.py:L2035-L2045` — activation-time expiry transition

### Universal Key generation

- `backend/services/universal_service.py:L2466-L2500` — `INSERT INTO reader_keys ... ON CONFLICT (key_hash) DO NOTHING RETURNING id`

### Universal Key activation

- `backend/services/universal_service.py:L2713-L2764` — `_update_key_row(...)` used by `activate_key`
- `backend/services/universal_service.py:L2730-L2732` — `f"UPDATE reader_keys SET {sql} WHERE id = %s"`

### Universal Key deactivation

- `backend/services/universal_service.py:L2817-L2820` — `UPDATE reader_keys SET status = 'deactivated', deactivated_at = now()`

### Universal Key revocation

- `backend/services/universal_service.py:L2950-L2952` — `DELETE FROM reader_keys WHERE id = %s`

### Universal Key regeneration

- `backend/services/universal_service.py:L3936-L3950` — duplicate hash guard
- `backend/services/universal_service.py:L4025-L4032` — `UPDATE reader_keys ...`

### Project deletion cleanup

- `backend/services/project_service.py:L1107-L1108` — `DELETE FROM reader_keys WHERE project_id = %s`
- `backend/services/project_service.py:L1187` — `DELETE FROM reader_keys`

## Constraints involved in writes

- `reader_keys.key_hash` has a unique index in
  `db/migrations/005_nexora_projects.sql:L97-L98`
- `reader_keys.project_id` has a single-key-per-project unique index in
  `db/migrations/007_project_key_management.sql:L77-L79`
- `reader_keys` status/state/usage checks are defined in
  `db/migrations/009_universal_key_platform.sql:L237-L265`

## Note on `nexora_reader_keys`

This clone does not contain any SQL file that creates or writes to
`nexora_reader_keys`. That table name appears only in documentation and migration
reference scripts.

## Known unresolved questions

- Are all `reader_keys` writes covered by project-level locking in every code path?
- Does the `universal_service._update_key_row` dynamic `sql` argument provide a
  safe update surface in practice?
- Are there additional write paths in the missing Supabase migrations?
