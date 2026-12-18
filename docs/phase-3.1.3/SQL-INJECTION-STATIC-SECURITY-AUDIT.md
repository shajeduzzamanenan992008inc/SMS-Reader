# Phase 3.1.3 — SQL Injection Static Security Audit

## Purpose

Inspect every dynamic SQL statement touching `reader_keys` or related Reader Key
tables and classify each as safe, conditionally safe, or uncontrolled.

## Evidence sources

- `backend/db.py`
- `backend/services/project_service.py`
- `backend/services/universal_service.py`

## Static findings

### Parameterized query surface

- `backend/db.py:L8-L9` states that all SQL executed by the application is
  parameterized
- `backend/db.py:L220-L237` shows `execute(sql, params)` binding behavior
- `backend/db.py:L231-L232` shows `fetch_one` using tuple parameters

This establishes the expected safe execution path.

### Writer inspection result

- No `f\"...reader_keys\"` or `f'...reader_keys'` SQL template was found in
  `backend/services/project_service.py`
- No `f\"...reader_keys\"` or `f'...reader_keys'` SQL template was found in
  `backend/db.py`
- One dynamic SQL template was found in `backend/services/universal_service.py`

### Conditional dynamic SQL

- `backend/services/universal_service.py:L2713-L2732`

  ```python
  cursor.execute(
      f"UPDATE reader_keys SET {sql} WHERE id = %s",
      tuple(params) + (key_id,),
  )
  ```

  This statement is parameterized on the primary key and uses a dynamic
  `sql` fragment supplied by the caller.
  This is a controlled helper, but the safety of the overall statement depends
  on the callers of `_update_key_row`.

## Classification

- `project_service.activate_reader` SQL is parameterized.
- `universal_service.authenticate_key` SQL is parameterized.
- `universal_service._update_key_row` is parameterized for the key ID, but the
  `sql` fragment is dynamic.

## What this audit does not prove

- It does not prove that every caller of `_update_key_row` builds safe `sql`
  fragments.
- It does not prove runtime protection against future callers.
- It does not cover missing Supabase migrations.

## Known unresolved questions

- Which exact code paths call `_update_key_row` with a dynamic `sql` argument?
- Are there identifier-injection risks in any other dynamic SQL unrelated to
  `reader_keys`?
