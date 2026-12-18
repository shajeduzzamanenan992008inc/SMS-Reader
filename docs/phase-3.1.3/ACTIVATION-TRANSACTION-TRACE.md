# Phase 3.1.3 — Activation Transaction Trace

## Purpose

Trace the exact executable path from `POST /api/v1/reader/activate` to the final
database writes in the Key Gen reference repository.

## Evidence sources

- `backend/api/v1/reader.py`
- `backend/services/project_service.py`
- `backend/security/keys.py`
- `backend/db.py`

## Endpoint entry

- `backend/api/v1/reader.py:L40-L72` — `POST /api/v1/reader/activate`
- The handler validates payload and calls `project_service().activate_reader(...)`

## Activation service span

- `backend/services/project_service.py:L1850-L2147` — `activate_reader(...)`
- Transaction boundary:
  `backend/services/project_service.py:L1958-L2126`

## Step-by-step path

### 1. Supabase URL validation

- `backend/services/project_service.py:L1870-L1905`
- The server rejects direct PostgreSQL URLs and mismatched project URLs.

### 2. Project lookup

- `backend/services/project_service.py:L1918-L1933`
- Project is looked up by normalized name before the write transaction.

### 3. Key normalization and hash computation

- `backend/services/project_service.py:L1944-L1949`
- `backend/security/keys.py:L112-L130`
- `backend/security/keys.py:L221-L233`
- The plaintext key is normalized, then hashed with HMAC-SHA256.

### 4. Credential generation

- `backend/services/project_service.py:L1951-L1954`
- `backend/security/keys.py:L236-L244`
- A high-entropy device credential is generated; only its HMAC is stored.

### 5. Transaction start and project row lock

- `backend/services/project_service.py:L1958-L1975`
- Row lock on `nexora_projects` with `FOR UPDATE`.

### 6. Key row lock

- `backend/services/project_service.py:L1987-L1995`
- Row lock on `reader_keys` with `FOR UPDATE` using `key_hash`.

### 7. Key state validation

- `backend/services/project_service.py:L2002-L2045`
- The service rejects used, revoked, expired, wrong-project, and non-generated
  keys.

### 8. Existing active installation check

- `backend/services/project_service.py:L2050-L2063`
- An active installation on the same project blocks activation.

### 9. Key consumption

- `backend/services/project_service.py:L2068-L2073`
- `UPDATE reader_keys SET status = 'used', used_at = %s WHERE id = %s`

### 10. Installation creation

- `backend/services/project_service.py:L2076-L2087`
- `INSERT INTO reader_installations (...)`

### 11. Device token creation

- `backend/services/project_service.py:L2090-L2095`
- `INSERT INTO device_tokens (...)`

### 12. Audit record

- `backend/services/project_service.py:L2098-L2113`
- `_write_audit(...)` writes an admin audit entry inside the same cursor.

### 13. Final response

- `backend/services/project_service.py:L2140-L2147`
- Returns `status`, `project_id`, `project_name`, `installation_id`,
  `device_credential`, `activated_at`.

## Atomicity observations

- Key consumption, installation creation, and device token creation occur inside
  one `with self.db.cursor() as cursor:` block.
- A unique-violation on active installation yields a 409 response.
- Other exceptions propagate and the cursor/transaction context handles rollback
  behavior.

## Locking observations

- Project row is locked first.
- Key row is locked second by `key_hash`.
- Duplicate activation is also constrained by database unique index
  `reader_installations.project_id` in
  `db/migrations/005_nexora_projects.sql:L147-L152`.

## Canonical activation response gaps

- The activation response does not include `reader_id`
- The activation response does not include `reader_name`
- The activation response does not include `key_type_id`
- The activation response does not include `key_type_name`
- The activation response does not include `permissions`
- The activation response does not include `expires_at`
- The activation response does not include `activation_id`

## Known unresolved questions

- Does the Key Gen service ever generate `reader_id` or `reader_name`?
- If so, at what point in this transaction would those values be populated?
- Is `activation_id` meant to be a separate identity field outside
  `installation_id`?
