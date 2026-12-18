# Phase 3.1.3 — Activation Response Contract Gaps

## Purpose

Compare the stored database fields for a Reader Key activation with the fields
returned by `POST /api/v1/reader/activate` and `POST /api/v1/access/authenticate`.

## Evidence sources

- `backend/api/v1/reader.py`
- `backend/services/project_service.py`
- `backend/services/universal_service.py`
- `backend/security/keys.py`
- `db/migrations/005_nexora_projects.sql`
- `db/migrations/009_universal_key_platform.sql`

## Response contract matrix

| Field | Stored in DB | Written by activation | Read by activation | Returned by activation | Returned by universal auth |
|---|---|---|---|---|---|
| project_id | YES | YES | YES | YES | YES |
| project_name | YES | YES | YES | YES | YES |
| reader_id | UNVERIFIED | NO | NO | NO | NO |
| reader_name | UNVERIFIED | NO | NO | NO | NO |
| reader_key_id | YES | YES | YES | NO | NO |
| key_type_id | YES | YES | NO | NO | NO |
| key_type_name | YES | NO | NO | NO | YES |
| installation_id | YES | YES | YES | YES | NO |
| activation_id | NO | NO | NO | NO | NO |
| device_credential | NO | YES | YES | YES | NO |
| permissions | YES | NO | NO | NO | YES |
| expires_at | YES | NO | NO | NO | YES |

## Field notes

### `reader_id`

- This clone's `reader_keys` table does not define `reader_id`.
- The missing Supabase migrations reference a `reader_id` column, but those files
  are not present locally.
- Conclusion: source of truth for `reader_id` is not established in this clone.

### `reader_name`

- This clone's `reader_keys` table does not define `reader_name`.
- The missing Supabase migrations reference a nullable `reader_name` column.
- The activation response does not return it.
- Conclusion: `reader_name` source and contract are not proven here.

### `reader_key_id`

- `reader_keys.id` exists and is written during activation.
- It is not returned by `activate_reader`.
- It is used internally to link `reader_installations.reader_key_id`.

### `key_type_id`

- `reader_keys.key_type_id` exists after
  `db/migrations/009_universal_key_platform.sql:L234-L237`
- `activate_reader` does not read or return it.
- `authenticate_key` reads it and returns `key.type`, `key.type_name`.

### `key_type_name`

- `nexora_key_types.name` exists.
- `authenticate_key` returns it.
- `activate_reader` does not return it.

### `activation_id`

- No `activation_id` column exists in this clone's Reader Key schema.
- The closest persisted identity is `reader_installations.id`, returned as
  `installation_id`.
- Conclusion: `activation_id` is not an established canonical field here.

## Gap classification

### Existing authoritative fields

- `project_id`
- `project_name`
- `installation_id`
- `device_credential`
- `activated_at`

### Stored but not returned by activation

- `reader_keys.id`
- `reader_keys.key_type_id`
- `reader_keys.permissions` (after migration 009)
- `reader_keys.expires_at`
- `nexora_key_types.name`

### Missing or unproven fields in this clone

- `reader_id`
- `reader_name`
- `activation_id`

## Likely remediation categories

- Some gaps require response-contract changes in `activate_reader`.
- Some gaps require backend schema changes if canonical identity fields are
  desired.
- Some gaps require owner decision on whether identity fields should come from the
  Key Gen admin service rather than from this activation path.
- Some gaps require migration reconciliation if the Supabase schema differs from
  this clone.

## Known unresolved questions

- Should `reader_id` and `reader_name` be generated at activation time or only
  supplied by the key provisioning service?
- Should `POST /api/v1/access/authenticate` ever be treated as a replacement for
  `POST /api/v1/reader/activate`?
- Which gap list is authoritative: this clone or the missing Supabase migrations?
