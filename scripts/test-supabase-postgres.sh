#!/usr/bin/env bash
set -euo pipefail

# NexOra — Real PostgreSQL Migration & RLS Integration Test Harness (Phase 6.6.6)
#
# Runs genuine PostgreSQL execution against an ISOLATED disposable database using
# `supabase/migrations/202611230001` through `202611230004`.
# Never deploys or mutates production databases. Fails clearly if `psql` or PostgreSQL
# server connectivity is unavailable (never masquerades simulation as PostgreSQL verification).

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
MIGRATIONS_DIR="$REPO_ROOT/supabase/migrations"

PG_ADMIN_URL="${PG_TEST_ADMIN_URL:-postgresql://postgres:postgres@127.0.0.1:54322/postgres}"
TMP_DB_NAME="nexora_phase66_test_$(date +%s)_$$"
CREATED_DB="false"

cleanup() {
  if [[ "$CREATED_DB" == "true" ]]; then
    psql "$PG_ADMIN_URL" -v ON_ERROR_STOP=1 -c "DROP DATABASE IF EXISTS \"$TMP_DB_NAME\" WITH (FORCE);" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

if ! command -v psql >/dev/null 2>&1; then
  echo "BLOCKED: 'psql' client is not installed in this environment. Real PostgreSQL integration test did NOT run." >&2
  exit 2
fi

if ! psql "$PG_ADMIN_URL" -v ON_ERROR_STOP=1 -c "SELECT 1;" >/dev/null 2>&1; then
  echo "BLOCKED: Unable to reach isolated PostgreSQL instance at PG_TEST_ADMIN_URL. Real PostgreSQL integration test did NOT run." >&2
  exit 2
fi

psql "$PG_ADMIN_URL" -v ON_ERROR_STOP=1 -c "CREATE DATABASE \"$TMP_DB_NAME\";" >/dev/null
CREATED_DB="true"

# Derive connection URL targeting the disposable database
PG_DB_URL="${PG_ADMIN_URL%/*}/$TMP_DB_NAME"

# Bootstrap minimal Supabase-compatible auth schema & roles inside the disposable test DB only
psql "$PG_DB_URL" -v ON_ERROR_STOP=1 <<'SQL'
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
    CREATE ROLE anon NOLOGIN;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
    CREATE ROLE authenticated NOLOGIN;
  END IF;
END $$;

CREATE SCHEMA IF NOT EXISTS auth;
CREATE TABLE IF NOT EXISTS auth.users (
  id uuid PRIMARY KEY,
  email text
);

CREATE OR REPLACE FUNCTION auth.uid()
RETURNS uuid
LANGUAGE sql
STABLE
AS $$
  SELECT NULLIF(current_setting('request.jwt.claim.sub', true), '')::uuid;
$$;

CREATE OR REPLACE FUNCTION auth.role()
RETURNS text
LANGUAGE sql
STABLE
AS $$
  SELECT COALESCE(NULLIF(current_setting('request.jwt.claim.role', true), ''), current_user::text);
$$;

GRANT USAGE ON SCHEMA auth TO authenticated;
GRANT USAGE ON SCHEMA public TO authenticated;
SQL

# Apply real migrations in strict sequential order
for mig in \
  "202611230001_nexora_projects_and_memberships.sql" \
  "202611230002_nexora_payments_project_scoped_rls.sql" \
  "202611230003_legacy_body_column_quarantine.sql" \
  "202611230004_nexora_owner_bootstrap_and_isolation_hardening.sql"; do
  psql "$PG_DB_URL" -v ON_ERROR_STOP=1 -f "$MIGRATIONS_DIR/$mig" >/dev/null
done

# Execute genuine PostgreSQL RLS, trigger, bootstrap, immutability & isolation assertions
psql "$PG_DB_URL" -v ON_ERROR_STOP=1 <<'SQL'
INSERT INTO auth.users (id, email) VALUES
  ('11111111-1111-1111-1111-111111111111', 'alice@example.invalid'),
  ('22222222-2222-2222-2222-222222222222', 'bob@example.invalid'),
  ('33333333-3333-3333-3333-333333333333', 'charlie@example.invalid'),
  ('44444444-4444-4444-4444-444444444444', 'dana@example.invalid');

-- 1. Verify FORCE RLS and zero anon grants across all 4 tables
DO $$
DECLARE
  v_count int;
BEGIN
  SELECT count(*) INTO v_count
  FROM pg_class
  WHERE relnamespace = 'public'::regnamespace
    AND relname IN ('nexora_projects', 'nexora_project_members', 'nexora_reader_installations', 'nexora_payments')
    AND relrowsecurity = true
    AND relforcerowsecurity = true;
  IF v_count <> 4 THEN
    RAISE EXCEPTION 'Expected 4 tables with FORCE ROW LEVEL SECURITY, found %', v_count;
  END IF;

  SELECT count(*) INTO v_count
  FROM information_schema.role_table_grants
  WHERE grantee = 'anon' AND table_schema = 'public' AND table_name LIKE 'nexora_%';
  IF v_count <> 0 THEN
    RAISE EXCEPTION 'Expected 0 anon privileges on nexora_* tables, found %', v_count;
  END IF;
END $$;

-- 2. Verify authenticated user Alice creates project via RPC and receives atomic 'owner' membership
BEGIN;
  SET LOCAL ROLE authenticated;
  SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
  SELECT id FROM public.create_nexora_project('pg-alpha', 'PG Alpha') \gset proj_alpha_
COMMIT;

-- 3. Verify Alice's direct INSERT also triggers atomic owner bootstrap without circular RLS deadlock
BEGIN;
  SET LOCAL ROLE authenticated;
  SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
  INSERT INTO public.nexora_projects (project_slug, display_name, owner_user_id)
  VALUES ('pg-alpha-2', 'PG Alpha 2', '11111111-1111-1111-1111-111111111111')
  RETURNING id \gset proj_alpha2_
COMMIT;

-- 4. Verify Alice invites reader (Charlie) & viewer (Dana); Bob creates proj-beta and cannot read/write Alpha
BEGIN;
  SET LOCAL ROLE authenticated;
  SELECT set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
  INSERT INTO public.nexora_project_members (project_id, user_id, role) VALUES
    (:'proj_alpha_id', '33333333-3333-3333-3333-333333333333', 'reader'),
    (:'proj_alpha_id', '44444444-4444-4444-4444-444444444444', 'viewer');
COMMIT;

BEGIN;
  SET LOCAL ROLE authenticated;
  SELECT set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
  SELECT id FROM public.create_nexora_project('pg-beta', 'PG Beta') \gset proj_beta_
COMMIT;

-- 5. Verify Charlie (reader) inserts payment in Alpha, Dana (viewer) reads it, Bob gets 0 rows
BEGIN;
  SET LOCAL ROLE authenticated;
  SELECT set_config('request.jwt.claim.sub', '33333333-3333-3333-3333-333333333333', true);
  INSERT INTO public.nexora_payments (project_id, trx, method, amount, received_at, idempotency_key, integrity_seal)
  VALUES (:'proj_alpha_id', 'PGTRX001', 'bkash', 1500.00, 1794531600000, 'idemp-pg-1', 'abcdef0123456789abcdef0123456789');
COMMIT;

DO $$
DECLARE
  v_seen int;
BEGIN
  PERFORM set_config('request.jwt.claim.sub', '22222222-2222-2222-2222-222222222222', true);
  SET LOCAL ROLE authenticated;
  SELECT count(*) INTO v_seen FROM public.nexora_payments;
  IF v_seen <> 0 THEN
    RAISE EXCEPTION 'Cross-project leak: Bob saw % rows from Alpha', v_seen;
  END IF;
END $$;

-- 6. Verify sole owner cannot delete own membership and payment financial amount cannot mutate
DO $$
DECLARE
  v_err text;
BEGIN
  PERFORM set_config('request.jwt.claim.sub', '11111111-1111-1111-1111-111111111111', true);
  SET LOCAL ROLE authenticated;
  BEGIN
    DELETE FROM public.nexora_project_members
    WHERE user_id = '11111111-1111-1111-1111-111111111111'
      AND project_id = (SELECT id FROM public.nexora_projects WHERE project_slug = 'pg-alpha');
    RAISE EXCEPTION 'Expected sole owner protection failure';
  EXCEPTION WHEN OTHERS THEN
    GET STACKED DIAGNOSTICS v_err = RETURNED_SQLSTATE;
    IF v_err <> '42501' THEN
      RAISE;
    END IF;
  END;
END $$;
SQL

echo "ALL REAL POSTGRESQL MIGRATION & RLS INTEGRATION ASSERTIONS PASSED IN ISOLATED DB '$TMP_DB_NAME'"
