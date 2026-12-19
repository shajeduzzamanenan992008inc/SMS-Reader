# PHASE-2-SCHEMA-COMPATIBILITY.md

তারিখ: 2026-12-19

## 1. Schema version & capability matrix (Supabase migrations)

| Deployment | Capability | Expected RPC shape | Android behavior |
|---|---|---|---|
| Fresh install 0001→0007 | preflight + inspect/init + 4-arg consume exist; `nexora_projects.schema_version >= 7` | `preflight_nexora_reader_key(text,text,text)` returns JSON `ok:true` with `project_id`, `project_name`, `reader_name`, `reader_key_id`, `activation_status`, `key_status`, `database_provider`, `schema_version` | Requires all canonical fields (`reader_name` non-empty, `schema_version >= 7`) **before** consume. Then calls `inspect_and_init_nexora_schema` requiring `ok:true`, `schema_version >= 7`, identity with matching `project_id`/`project_name`. Then calls 4-arg consume with `p_expected_project_name`. Requires returned `reader_name` non-empty + `schema_version >= 7` + matching `project_name`. |
| Upgrade 0001→0006 (existing data) | preflight RPC does not exist; 3-arg consume returns canonical identity + `schema_version` (`supabase/migrations/202612180006...sql:171-315`); nullable `reader_name` possible | Preflight → PostgREST HTTP 404 | Treated as legacy capability **only** on HTTP 404. Skips pre-inspect; calls 3-arg consume without `p_expected_project_name`; requires non-empty `project_id`, `project_name`, `activation_status`, `key_status`, explicit `schema_version >= 6`; allows empty `reader_name` (kept `""`, never fabricated); validates returned `project_name` against entered name. |
| Any deployment with missing/corrupt capability | e.g. preflight returns HTTP 200 `{}` / HTML / JSON parse error; inspect returns 404 on a 0007 server; consume omits `schema_version` or `activation_status`/`key_status` | Malformed | **Fails closed**: `INVALID_PREFLIGHT_RESPONSE` / `SCHEMA_VALIDATION_FAILED` (`SCHEMA_INVALID`). Never assumes version 0 or 6 is valid; never falls through to consume after malformed preflight. |
| Post-consume sync verification | `inspect_and_init_nexora_schema` response | `ok:true`, explicit `schema_version >= 6`, `identity` object | `Sync.verifySchemaAndIdentityNow()` fails closed with `SCHEMA_VALIDATION_FAILED` if `schema_version` missing or `< 6`, or identity object missing, or `project_id`/`project_name` missing/mismatched. On `schema_version >= 7`, identity `reader_name` must be non-empty; 0006 null allowed and kept empty. No silent `VERIFIED` fallback when identity is absent. |

## 2. Migration 007 compatibility analysis

- `DROP FUNCTION IF EXISTS public.consume_nexora_reader_key(text, text, text);` and `(text, text, text, text)` at `202612180007...sql:172-173`, then `CREATE FUNCTION ... (text, text, text DEFAULT NULL, text DEFAULT NULL)` at `:175-179`.
- No views, triggers, or other functions depend on `consume_nexora_reader_key` (searched all migrations; PGlite applies all migrations with no dependency error).
- Default 4th argument preserves PostgreSQL positional 3-arg call resolution for legacy clients while PostgREST RPC name resolution serves the single deployed signature.
- New Android sends 4 args only when preflight succeeded (0007); on 404 legacy path sends 3 args.
- `preflight_nexora_reader_key` is read-only (no INSERT/UPDATE/DELETE) and checks membership, active/non-deleted project, key status, `reader_name`, normalized project-name match before consumption (`:38-158`).
- `inspect_and_init_nexora_schema` (`:350-663`) is non-destructive: creates missing tables/columns/constraints/indexes only when absent; does not alter incompatible column types; returns `ok:false` with diagnostic arrays if anything is wrong. PGlite verifies incompatible `amount` type fails closed and auto-repair preserves rows.

## 3. Missing optional columns & old data preservation

- Migration 0006 adds columns via `ADD COLUMN IF NOT EXISTS` with safe defaults (`schema_version integer NOT NULL DEFAULT 6`, `database_provider`, `reader_id uuid NOT NULL DEFAULT gen_random_uuid()`, nullable `reader_name`) at `202612180006...sql:43-56`.
- Direction constraint rebuild (`:68-85`) accepts only `CREDIT`/`DEBIT`; 0002 originally defined direction values used by the project (PGlite applies 0002 data then 0006 constraint rebuild without error in existing assertions).
- 0007 raises existing `schema_version` to at least 7 (`:16-22`), non-destructive.
- PGlite suite applies 0001→0005, re-runs 0001→0005 (idempotency), applies 0006, 0007, and re-runs 0007 (idempotency) — all pass.
- PGlite verifies existing payment rows survive auto-init (`DELTA_INIT_TRX1` preserved with amount 999), missing index is recreated, and incompatible column types are not silently altered (`invalid_column_types` reports `nexora_payments.amount:integer!=numeric` and `ok:false`).

## 4. RLS compatibility

- RLS + `FORCE ROW LEVEL SECURITY` enabled on all 6 `nexora_*` tables; `anon` has zero table privileges (PGlite catalog assertions).
- All RPCs `SECURITY DEFINER` with `SET search_path = pg_catalog, public`; `anon` has no EXECUTE; `authenticated` has EXECUTE on the current function signatures (0007 drops and recreates with grants at `:165-167` preflight, `:345-347` consume, `:660-662` inspect).
- Membership helpers from 0001 are redefined in 0004 with pinned search_path (`202612180004...sql:8-66`).
- Existing policies reference membership/write functions unchanged by 0007 signature changes; PGlite re-tests cross-project deny, owner bootstrap, immutability, and batch sync after 0007.

## 5. Schema version handling changes (Phase 2)

- `ReaderActivation`:
  - Preflight `ok:true` must include `schema_version >= 7` (else `SCHEMA_VALIDATION_FAILED`).
  - Pre-consume inspect must include `schema_version >= 7` and identity with matching project_id/project_name.
  - Consume response must include explicit `schema_version` (`>=6` legacy, `>=7` when preflight exists); missing → fail closed; local consumed marker recorded, recovery nonce retained for idempotent recovery.
- `Sync.verifySchemaAndIdentityNow()`:
  - Missing `schema_version` / `<6` / missing `identity` / missing `project_id` or `project_name` / `schema_version >=7` with empty `reader_name` → `SecurityException(SCHEMA_VALIDATION_FAILED)`, project `schemaCheckStatus="FAILED"`, `lastError=SCHEMA_VALIDATION_FAILED`.
  - Previously `res.optInt("schema_version", p.schemaVersion)` and the no-identity branch could mark a project `VERIFIED` with version 0 — removed.

## 6. Regression tests

- `FinalRegressionTest`:
  - `supabaseConsumeWithoutSchemaVersionFailsClosed`
  - `preflightMissingSchemaVersionFailsClosedBeforeConsume`
  - `legacyPre0007DeploymentUsesThreeArgConsumeWithoutAssumingSchemaZero`
  - `legacyConsumeWithoutSchemaVersionFailsClosed`
  - `schemaVerificationFailsClosedOnMissingVersionOrIdentity`
- Existing suites updated only at mock-fixture level to mirror real 0006/0007 payloads: `Phase24LifecycleAndSyncTest`, `ProductionUpgradeVerificationTest` (preflight 404), `Phase28ProductionCertificationTest`.

## 7. Open items

- Live Supabase project migration application and PostgREST schema-cache reload (`NOTIFY pgrst, 'reload schema';` if applied manually) are owner actions.
- Staged 0006-with-production-data → 0007 upgrade was not executed against a copy of production; PGlite covers sequential application, 0007 re-run, auto-init, and row preservation.
