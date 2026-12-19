#!/usr/bin/env node
/**
 * NexOra — Real PostgreSQL Migration, RLS & Owner-Bootstrap Integration Suite (Phase 6.7.5)
 *
 * Executes actual compiled PostgreSQL (`postgres.c` / PL/pgSQL / RLS planner via `@electric-sql/pglite`
 * disposable database) against `supabase/migrations/202611230001` through `202611230004`.
 *
 * Strictly zero production connection strings, zero mock SQL simulators, and zero repository node_modules pollution.
 */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const REPO_ROOT = process.cwd();
const MIGRATIONS = [
  'supabase/migrations/202611230001_nexora_projects_and_memberships.sql',
  'supabase/migrations/202611230002_nexora_payments_project_scoped_rls.sql',
  'supabase/migrations/202611230003_legacy_body_column_quarantine.sql',
  'supabase/migrations/202611230004_nexora_owner_bootstrap_and_isolation_hardening.sql',
  'supabase/migrations/202612170005_nexora_one_time_reader_keys_and_batch_sync.sql',
  'supabase/migrations/202612180006_nexora_schema_init_identity_and_payment_fields.sql',
  'supabase/migrations/202612180007_nexora_preflight_identity_and_deep_schema.sql',
];

async function loadPGlite() {
  const explicitDir = process.env.PGLITE_MODULE_DIR;
  let baseDir = explicitDir;
  let createdTemp = false;

  if (!baseDir) {
    baseDir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-pg-engine-'));
    createdTemp = true;
    const npmInstallArgs = ['install', '--prefix', baseDir, '--no-save', '--silent', '@electric-sql/pglite@0.6.0'];
    const npmCliJs = path.join(path.dirname(process.execPath), 'node_modules', 'npm', 'bin', 'npm-cli.js');
    if (process.platform === 'win32' && fs.existsSync(npmCliJs)) {
      execFileSync(process.execPath, [npmCliJs, ...npmInstallArgs], { stdio: ['ignore', 'ignore', 'pipe'] });
    } else {
      execFileSync('npm', npmInstallArgs, { stdio: ['ignore', 'ignore', 'pipe'], shell: process.platform === 'win32' });
    }
  }

  const modRoot = path.join(baseDir, 'node_modules', '@electric-sql', 'pglite', 'dist');
  const { PGlite } = await import(pathToFileURL(path.join(modRoot, 'index.js')).href);
  const { pgcrypto } = await import(pathToFileURL(path.join(modRoot, 'contrib', 'pgcrypto.js')).href);
  return {
    PGlite,
    pgcrypto,
    cleanupTemp() {
      if (createdTemp) {
        fs.rmSync(baseDir, { recursive: true, force: true });
      }
    },
  };
}

const { PGlite, pgcrypto, cleanupTemp } = await loadPGlite();
const dataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'nexora-pg-disposable-db-'));
let db;

try {
  // Fresh disposable local filesystem-backed PostgreSQL database (isolated in /tmp)
  db = await PGlite.create(dataDir, { extensions: { pgcrypto } });

  const verRes = await db.query('SELECT version() AS version;');
  console.log(`POSTGRES_ENGINE: ${verRes.rows[0].version}`);
  console.log(`DISPOSABLE_DB_TARGET: ${dataDir} (isolated local ephemeral instance)`);

  // Minimal Supabase auth.users / auth.uid() / roles bootstrap (no secrets)
  await db.exec(`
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
  `);

  // 1 & 2. Fresh database initialization & sequential migration execution (0001 -> 0005)
  for (const relPath of MIGRATIONS.slice(0, -2)) {
    await db.exec(fs.readFileSync(path.join(REPO_ROOT, relPath), 'utf8'));
  }

  // 3a. Re-execution idempotency across 0001 -> 0005 before 0006 widens RPC return signature
  for (const relPath of MIGRATIONS.slice(0, -2)) {
    await db.exec(fs.readFileSync(path.join(REPO_ROOT, relPath), 'utf8'));
  }

  // 3b. Apply migration 0006 and migration 0007, verifying 0007 re-execution idempotency
  const m6Path = MIGRATIONS[MIGRATIONS.length - 2];
  const m7Path = MIGRATIONS[MIGRATIONS.length - 1];
  await db.exec(fs.readFileSync(path.join(REPO_ROOT, m6Path), 'utf8'));
  await db.exec(fs.readFileSync(path.join(REPO_ROOT, m7Path), 'utf8'));
  await db.exec(fs.readFileSync(path.join(REPO_ROOT, m7Path), 'utf8'));

  // Verify FORCE ROW LEVEL SECURITY, zero anon grants, and SECURITY DEFINER search_path lock
  const rlsRows = (
    await db.query(`
      SELECT relname, relrowsecurity, relforcerowsecurity
      FROM pg_class
      WHERE relnamespace = 'public'::regnamespace
        AND relkind = 'r'
        AND relname LIKE 'nexora_%'
      ORDER BY relname;
    `)
  ).rows;
  assert.equal(rlsRows.length, 6, 'Expected 6 nexora_* tables');
  for (const r of rlsRows) {
    assert.equal(r.relrowsecurity, true, `${r.relname} must enable RLS`);
    assert.equal(r.relforcerowsecurity, true, `${r.relname} must enforce FORCE ROW LEVEL SECURITY`);
  }

  const anonGrants = (
    await db.query(`
      SELECT table_name, privilege_type
      FROM information_schema.role_table_grants
      WHERE grantee = 'anon' AND table_schema = 'public' AND table_name LIKE 'nexora_%';
    `)
  ).rows;
  assert.equal(anonGrants.length, 0, 'anon role must hold zero table privileges on nexora_*');

  const expectedFunctions = [
    'is_nexora_project_member',
    'can_write_nexora_project',
    'is_nexora_project_owner',
    'can_select_bootstrapping_nexora_project',
    'enforce_nexora_project_owner_bootstrap',
    'auto_bootstrap_nexora_project_owner_member',
    'create_nexora_project',
    'protect_last_nexora_project_owner',
    'enforce_nexora_payment_immutability',
    'prevent_nexora_reader_key_reactivation',
    'consume_nexora_reader_key',
    'deactivate_nexora_project',
    'ingest_nexora_payments_batch',
    'verify_nexora_project_identity',
    'inspect_and_init_nexora_schema',
    'rename_nexora_project',
    'update_nexora_payment_metadata',
    'delete_nexora_payment_remote',
    'normalize_nexora_identity_text',
    'preflight_nexora_reader_key',
  ];
  const pgFuncs = (
    await db.query(
      `
      SELECT
        p.proname,
        p.prosecdef,
        p.proconfig,
        has_function_privilege('anon', p.oid, 'EXECUTE') AS anon_can_exec
      FROM pg_proc p
      JOIN pg_namespace n ON n.oid = p.pronamespace
      WHERE n.nspname = 'public'
        AND p.proname = ANY($1::text[]);
    `,
      [expectedFunctions],
    )
  ).rows;
  assert.equal(pgFuncs.length, expectedFunctions.length);
  for (const fn of pgFuncs) {
    assert.equal(fn.anon_can_exec, false, `anon role must NOT hold EXECUTE privilege on ${fn.proname}`);
    assert.ok(
      Array.isArray(fn.proconfig) && fn.proconfig.includes('search_path=pg_catalog, public'),
      `${fn.proname} must lock search_path=pg_catalog, public`,
    );
    if (fn.proname !== 'enforce_nexora_payment_immutability' && fn.proname !== 'prevent_nexora_reader_key_reactivation') {
      assert.equal(fn.prosecdef, true, `${fn.proname} must be SECURITY DEFINER`);
    }
  }

  // Seed test auth.users (RFC 2606 .invalid domains)
  const ALICE = '11111111-1111-1111-1111-111111111111';
  const BOB = '22222222-2222-2222-2222-222222222222';
  const CHARLIE = '33333333-3333-3333-3333-333333333333';
  const DANA = '44444444-4444-4444-4444-444444444444';
  const EVE = '55555555-5555-5555-5555-555555555555';

  await db.exec(`
    INSERT INTO auth.users (id, email) VALUES
      ('${ALICE}', 'alice@example.invalid'),
      ('${BOB}', 'bob@example.invalid'),
      ('${CHARLIE}', 'charlie@example.invalid'),
      ('${DANA}', 'dana@example.invalid'),
      ('${EVE}', 'eve@example.invalid');
  `);

  async function asRole(role, sub, fn) {
    return db.transaction(async (tx) => {
      await tx.exec(`SET LOCAL ROLE ${role};`);
      await tx.query("SELECT set_config('request.jwt.claim.sub', $1, true)", [sub || '']);
      return await fn(tx);
    });
  }

  // 4, 5, 6. RPC-based first project-owner creation + atomic owner membership bootstrap
  const alphaRpc = await asRole('authenticated', ALICE, async (tx) =>
    (await tx.query("SELECT * FROM public.create_nexora_project('pg-alpha', 'PG Alpha')")).rows[0],
  );
  assert.equal(alphaRpc.owner_user_id, ALICE);
  const alphaMembers = await asRole('authenticated', ALICE, async (tx) =>
    (await tx.query('SELECT role FROM public.nexora_project_members WHERE project_id = $1 AND user_id = $2', [alphaRpc.id, ALICE])).rows,
  );
  assert.equal(alphaMembers.length, 1);
  assert.equal(alphaMembers[0].role, 'owner');

  // 7. Direct INSERT ... RETURNING * owner bootstrap (PostgREST pattern) without circular RLS failure
  const alphaDirect = await asRole('authenticated', ALICE, async (tx) => {
    const inserted = (
      await tx.query(
        "INSERT INTO public.nexora_projects (project_slug, display_name, owner_user_id) VALUES ('pg-alpha-direct', 'PG Alpha Direct', $1) RETURNING *",
        [ALICE],
      )
    ).rows[0];
    const mem = (
      await tx.query('SELECT role FROM public.nexora_project_members WHERE project_id = $1 AND user_id = $2', [inserted.id, ALICE])
    ).rows;
    return { inserted, mem };
  });
  assert.equal(alphaDirect.inserted.owner_user_id, ALICE);
  assert.equal(alphaDirect.mem.length, 1);
  assert.equal(alphaDirect.mem[0].role, 'owner');

  // Spoofed initial owner_user_id rejected (42501)
  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query("INSERT INTO public.nexora_projects (project_slug, display_name, owner_user_id) VALUES ('spoof', 'Spoof', $1)", [BOB]),
      ),
    (e) => e.code === '42501',
  );

  // 8. Project membership creation (Charlie=reader, Dana=viewer)
  await asRole('authenticated', ALICE, (tx) =>
    tx.query('INSERT INTO public.nexora_project_members (project_id, user_id, role) VALUES ($1, $2, $3), ($1, $4, $5)', [
      alphaRpc.id,
      CHARLIE,
      'reader',
      DANA,
      'viewer',
    ]),
  );

  const betaProj = await asRole('authenticated', BOB, async (tx) =>
    (await tx.query("SELECT * FROM public.create_nexora_project('pg-beta', 'PG Beta')")).rows[0],
  );

  // 10, 11, 12. Project-scoped SELECT / INSERT / UPDATE + immutability + monotonicity
  const pay1 = await asRole('authenticated', CHARLIE, async (tx) =>
    (
      await tx.query(
        "INSERT INTO public.nexora_payments (project_id, trx, method, amount, received_at, idempotency_key, integrity_seal) VALUES ($1, 'PGTRX1', 'bkash', 1500.00, 1794531600000, 'idemp-pg-1', 'abcdef0123456789abcdef0123456789') RETURNING *",
        [alphaRpc.id],
      )
    ).rows[0],
  );
  assert.equal(pay1.used, false);
  assert.equal(pay1.created_by, CHARLIE);

  // Same Trx allowed across distinct project Beta
  const payBeta = await asRole('authenticated', BOB, async (tx) =>
    (
      await tx.query(
        "INSERT INTO public.nexora_payments (project_id, trx, method, amount, received_at, idempotency_key, integrity_seal) VALUES ($1, 'PGTRX1', 'bkash', 1500.00, 1794531600000, 'idemp-pg-1', 'abcdef0123456789abcdef0123456789') RETURNING *",
        [betaProj.id],
      )
    ).rows[0],
  );
  assert.equal(payBeta.project_id, betaProj.id);

  // Duplicate Trx within same project fails with 23505
  await assert.rejects(
    () =>
      asRole('authenticated', CHARLIE, (tx) =>
        tx.query(
          "INSERT INTO public.nexora_payments (project_id, trx, method, amount, received_at, idempotency_key, integrity_seal) VALUES ($1, 'PGTRX1', 'bkash', 1500.00, 1794531600001, 'idemp-pg-dup', 'abcdef0123456789abcdef0123456789')",
          [alphaRpc.id],
        ),
      ),
    (e) => e.code === '23505',
  );

  // Viewer SELECT allowed, INSERT and UPDATE denied
  const danaSelect = await asRole('authenticated', DANA, async (tx) =>
    (await tx.query('SELECT id, trx FROM public.nexora_payments WHERE project_id = $1', [alphaRpc.id])).rows,
  );
  assert.equal(danaSelect.length, 1);
  await assert.rejects(
    () =>
      asRole('authenticated', DANA, (tx) =>
        tx.query(
          "INSERT INTO public.nexora_payments (project_id, trx, method, amount, received_at, idempotency_key, integrity_seal) VALUES ($1, 'PGTRX2', 'nagad', 200.00, 1794531600002, 'idemp-pg-2', 'abcdef0123456789abcdef0123456789')",
          [alphaRpc.id],
        ),
      ),
    (e) => e.code === '42501',
  );
  const danaUpdate = await asRole('authenticated', DANA, (tx) =>
    tx.query("UPDATE public.nexora_payments SET used = true, used_by = 'viewer-hijack' WHERE id = $1 RETURNING id", [pay1.id]),
  );
  assert.equal(danaUpdate.rows.length, 0, 'Viewer must update 0 rows under RLS');

  // Valid used=false -> used=true UPDATE; revert, used_by re-bind, all immutable financial/integrity fields & project_id reassignment fail with 42501
  await asRole('authenticated', CHARLIE, (tx) =>
    tx.query('UPDATE public.nexora_payments SET used = true, used_by = $1 WHERE id = $2', ['order-pg-1', pay1.id]),
  );
  await assert.rejects(
    () => asRole('authenticated', CHARLIE, (tx) => tx.query('UPDATE public.nexora_payments SET used = false WHERE id = $1', [pay1.id])),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => asRole('authenticated', CHARLIE, (tx) => tx.query("UPDATE public.nexora_payments SET used_by = 'order-hijack' WHERE id = $1", [pay1.id])),
    (e) => e.code === '42501',
  );
  for (const [col, val] of [
    ['trx', "'FORGEDTRX'"],
    ['method', "'nagad'"],
    ['currency', "'USD'"],
    ['sender', "'spoof-sender'"],
    ['amount', '9999'],
    ['received_at', '1794531699999'],
    ['idempotency_key', "'idemp-forged'"],
    ['integrity_seal', "'ffffffffffffffffffffffffffffffff'"],
    ['created_by', `'${ALICE}'::uuid`],
  ]) {
    await assert.rejects(
      () => asRole('authenticated', ALICE, (tx) => tx.query(`UPDATE public.nexora_payments SET ${col} = ${val} WHERE id = $1`, [pay1.id])),
      (e) => e.code === '42501',
      `Immutable column ${col} mutation must fail with 42501`,
    );
  }
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query('UPDATE public.nexora_payments SET project_id = $1 WHERE id = $2', [betaProj.id, pay1.id])),
    (e) => e.code === '42501',
  );

  // 13 & 14. Cross-project SELECT/INSERT/UPDATE/DELETE denial & owner-only DELETE
  assert.equal(
    (await asRole('authenticated', BOB, (tx) => tx.query('SELECT id FROM public.nexora_payments WHERE project_id = $1', [alphaRpc.id]))).rows.length,
    0,
  );
  assert.equal(
    (await asRole('authenticated', BOB, (tx) => tx.query('SELECT id FROM public.nexora_projects WHERE id = $1', [alphaRpc.id]))).rows.length,
    0,
  );
  await assert.rejects(
    () =>
      asRole('authenticated', BOB, (tx) =>
        tx.query(
          "INSERT INTO public.nexora_payments (project_id, trx, method, amount, received_at, idempotency_key, integrity_seal) VALUES ($1, 'PGTRX-CROSS', 'bkash', 100.00, 1794531600099, 'idemp-cross', 'abcdef0123456789abcdef0123456789')",
          [alphaRpc.id],
        ),
      ),
    (e) => e.code === '42501',
  );
  assert.equal(
    (await asRole('authenticated', BOB, (tx) => tx.query("UPDATE public.nexora_payments SET used_by = 'cross-proj' WHERE id = $1 RETURNING id", [pay1.id]))).rows.length,
    0,
  );
  assert.equal(
    (await asRole('authenticated', BOB, (tx) => tx.query('DELETE FROM public.nexora_payments WHERE id = $1 RETURNING id', [pay1.id]))).rows.length,
    0,
  );
  // Reader cannot delete payment (RLS USING filters to 0 rows)
  assert.equal(
    (await asRole('authenticated', CHARLIE, (tx) => tx.query('DELETE FROM public.nexora_payments WHERE id = $1 RETURNING id', [pay1.id]))).rows.length,
    0,
  );
  // Owner can delete payment
  assert.equal(
    (await asRole('authenticated', ALICE, (tx) => tx.query('DELETE FROM public.nexora_payments WHERE id = $1 RETURNING id', [pay1.id]))).rows.length,
    1,
  );

  // 15. Anonymous access denial across tables and RPC
  await assert.rejects(
    () => asRole('anon', null, (tx) => tx.query('SELECT * FROM public.nexora_projects')),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => asRole('anon', null, (tx) => tx.query("SELECT * FROM public.create_nexora_project('anon-slug', 'Anon')")),
    (e) => e.code === '42501',
  );

  // 16 & 17. Owner + created_at immutability & sole-owner anti-orphan guard
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query('UPDATE public.nexora_projects SET owner_user_id = $1 WHERE id = $2', [BOB, alphaRpc.id])),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("UPDATE public.nexora_projects SET created_at = now() - interval '1 day' WHERE id = $1", [alphaRpc.id])),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query('DELETE FROM public.nexora_project_members WHERE project_id = $1 AND user_id = $2', [alphaRpc.id, ALICE])),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("UPDATE public.nexora_project_members SET role = 'viewer' WHERE project_id = $1 AND user_id = $2", [alphaRpc.id, ALICE])),
    (e) => e.code === '42501',
  );

  // Verify revoked original creator loses SELECT even on nexora_projects once co-owner Eve removes Alice
  await asRole('authenticated', ALICE, (tx) =>
    tx.query('INSERT INTO public.nexora_project_members (project_id, user_id, role) VALUES ($1, $2, $3)', [alphaDirect.inserted.id, EVE, 'owner']),
  );
  await asRole('authenticated', EVE, (tx) =>
    tx.query('DELETE FROM public.nexora_project_members WHERE project_id = $1 AND user_id = $2', [alphaDirect.inserted.id, ALICE]),
  );
  assert.equal(
    (await asRole('authenticated', ALICE, (tx) => tx.query('SELECT id FROM public.nexora_projects WHERE id = $1', [alphaDirect.inserted.id]))).rows.length,
    0,
    'Revoked original creator must no longer see project once removed by co-owner',
  );

  // 18 & 9. Unauthorized role escalation denial & membership revocation
  const charlieEsc = await asRole('authenticated', CHARLIE, (tx) =>
    tx.query("UPDATE public.nexora_project_members SET role = 'owner' WHERE project_id = $1 AND user_id = $2 RETURNING *", [alphaRpc.id, CHARLIE]),
  );
  assert.equal(charlieEsc.rows.length, 0, 'Reader must update 0 rows when trying to self-promote');
  await assert.rejects(
    () => asRole('authenticated', CHARLIE, (tx) => tx.query("INSERT INTO public.nexora_project_members (project_id, user_id, role) VALUES ($1, $2, 'owner')", [alphaRpc.id, BOB])),
    (e) => e.code === '42501',
  );
  await asRole('authenticated', ALICE, (tx) =>
    tx.query('DELETE FROM public.nexora_project_members WHERE project_id = $1 AND user_id = $2', [alphaRpc.id, CHARLIE]),
  );
  assert.equal(
    (await asRole('authenticated', CHARLIE, (tx) => tx.query('SELECT id FROM public.nexora_payments WHERE project_id = $1', [alphaRpc.id]))).rows.length,
    0,
  );

  // 19. Reader installation ownership & zero client write privilege
  await db.query(
    "INSERT INTO public.nexora_reader_installations (project_id, device_id, key_fingerprint) VALUES ($1, 'dev-alpha-1', 'fp-alpha-1')",
    [alphaRpc.id],
  );
  assert.equal(
    (await asRole('authenticated', ALICE, (tx) => tx.query('SELECT device_id FROM public.nexora_reader_installations WHERE project_id = $1', [alphaRpc.id]))).rows.length,
    1,
  );
  assert.equal(
    (await asRole('authenticated', BOB, (tx) => tx.query('SELECT device_id FROM public.nexora_reader_installations WHERE project_id = $1', [alphaRpc.id]))).rows.length,
    0,
  );
  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query("INSERT INTO public.nexora_reader_installations (project_id, device_id, key_fingerprint) VALUES ($1, 'dev-2', 'fp-2')", [alphaRpc.id]),
      ),
    (e) => e.code === '42501',
  );

  // 20. Raw SMS columns absent from nexora_payments + legacy 0003 quarantine active
  const payCols = (
    await db.query("SELECT column_name FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'nexora_payments'")
  ).rows.map((r) => r.column_name);
  for (const forbidden of ['sms_body', 'raw_body', 'body', 'message', 'otp', 'pin', 'auth_code']) {
    assert.ok(!payCols.includes(forbidden), `Forbidden sensitive column found: ${forbidden}`);
  }
  await db.exec(`
    CREATE TABLE public.merchant_payments (id int PRIMARY KEY, trx text, sms_body text);
    CREATE TABLE public.sms_payments (id int PRIMARY KEY, trx text, raw_body text, body text, message text);
    GRANT SELECT, INSERT, UPDATE ON public.merchant_payments TO authenticated;
    GRANT SELECT, INSERT, UPDATE ON public.sms_payments TO authenticated;
  `);
  await db.exec(fs.readFileSync(path.join(REPO_ROOT, 'supabase/migrations/202611230003_legacy_body_column_quarantine.sql'), 'utf8'));
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query('SELECT sms_body FROM public.merchant_payments')),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query('SELECT raw_body, body, message FROM public.sms_payments')),
    (e) => e.code === '42501',
  );

  // 21. Migration 0005: One-Time Atomic Reader Key Consumption, Lost-Response Recovery, Trigger Immutability
  const ONE_TIME_KEY = 'RK-ONCE-9001';
  const REVOKED_KEY = 'RK-RVK-9002';
  const RECOVERY_PROOF = 'nonce-recovery-11112222';
  const wrongUserProof = 'nonce-wrong-33334444';

  await db.query(
    `INSERT INTO public.nexora_reader_keys (project_id, key_hash, key_prefix, reader_name, status)
     VALUES
       ($1, encode(digest(convert_to($2, 'UTF8'), 'sha256'), 'hex'), 'RK-ONCE', 'Primary Android Reader', 'UNUSED'),
       ($1, encode(digest(convert_to($3, 'UTF8'), 'sha256'), 'hex'), 'RK-RVK', 'Revoked Reader', 'REVOKED')`,
    [alphaRpc.id, ONE_TIME_KEY, REVOKED_KEY],
  );

  // Anon & non-member blocked on nexora_reader_keys and consume_nexora_reader_key
  await assert.rejects(
    () => asRole('anon', null, (tx) => tx.query('SELECT * FROM public.nexora_reader_keys')),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => asRole('anon', null, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-anon', $2)", [ONE_TIME_KEY, RECOVERY_PROOF])),
    (e) => e.code === '42501',
  );
  assert.equal(
    (await asRole('authenticated', BOB, (tx) => tx.query('SELECT id FROM public.nexora_reader_keys WHERE project_id = $1', [alphaRpc.id]))).rows.length,
    0,
  );
  await assert.rejects(
    () => asRole('authenticated', BOB, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-bob', $2)", [ONE_TIME_KEY, RECOVERY_PROOF])),
    (e) => e.code === '42501',
  );

  // Owner cannot directly update nexora_reader_keys status (no INSERT/UPDATE grants)
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("UPDATE public.nexora_reader_keys SET status = 'UNUSED' WHERE project_id = $1", [alphaRpc.id])),
    (e) => e.code === '42501',
  );

  // Revoked key fails permanently with 42501
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-alice-1', $2)", [REVOKED_KEY, RECOVERY_PROOF])),
    (e) => e.code === '42501' && /READER_KEY_REVOKED/.test(e.message),
  );

  // Missing key fails with P0002 (does not affect existing keys)
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key('RK-MISSING-0', 'dev-alice-1', $1)", [RECOVERY_PROOF])),
    (e) => e.code === 'P0002',
  );

  // First atomic consumption succeeds (activated=true, recovered=false, status='USED')
  const consumed = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-alice-1', $2)", [ONE_TIME_KEY, RECOVERY_PROOF]),
    )
  ).rows[0];
  assert.equal(consumed.activated, true);
  assert.equal(consumed.recovered, false);
  assert.equal(consumed.project_id, alphaRpc.id);
  assert.equal(consumed.status, 'USED');
  assert.ok(consumed.consumed_at);

  // Verify installation registered via ON CONFLICT upsert target
  const inst = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT device_id, revoked FROM public.nexora_reader_installations WHERE project_id = $1 AND device_id = 'dev-alice-1'", [alphaRpc.id]),
    )
  ).rows;
  assert.equal(inst.length, 1);
  assert.equal(inst[0].revoked, false);

  // Second attempt with DIFFERENT proof or different device or empty proof MUST fail with 23505 (READER_KEY_ALREADY_USED)
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-alice-1', $2)", [ONE_TIME_KEY, wrongUserProof])),
    (e) => e.code === '23505' && /READER_KEY_ALREADY_USED/.test(e.message),
  );
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-alice-2', $2)", [ONE_TIME_KEY, RECOVERY_PROOF])),
    (e) => e.code === '23505' && /READER_KEY_ALREADY_USED/.test(e.message),
  );
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-alice-1', NULL)", [ONE_TIME_KEY])),
    (e) => e.code === '23505' && /READER_KEY_ALREADY_USED/.test(e.message),
  );

  // Idempotent lost-response recovery for SAME user + SAME device + SAME proof succeeds (recovered=true)
  const recovered = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-alice-1', $2)", [ONE_TIME_KEY, RECOVERY_PROOF]),
    )
  ).rows[0];
  assert.equal(recovered.activated, true);
  assert.equal(recovered.recovered, true);
  assert.equal(recovered.status, 'USED');

  // Immutability trigger blocks reverting USED -> UNUSED even with superuser/definer privilege
  await assert.rejects(
    () => db.query("UPDATE public.nexora_reader_keys SET status = 'UNUSED' WHERE project_id = $1", [alphaRpc.id]),
    (e) => e.code === '42501',
  );
  await assert.rejects(
    () => db.query("UPDATE public.nexora_reader_keys SET consumed_device_id = 'tampered' WHERE project_id = $1 AND status = 'USED'", [alphaRpc.id]),
    (e) => e.code === '42501',
  );

  // 22. Migration 0005: ingest_nexora_payments_batch (partial acks, duplicate reporting, raw field blocking)
  const batchInput = [
    {
      trx: 'BATCHTRX01',
      method: 'bkash',
      amount: 320.5,
      receivedAt: 1794532000000,
      idempotencyKey: 'idemp-batch-01',
      integritySeal: '0123456789abcdef0123456789abcdef',
      sender: '01700000011',
      category: 'MONEY_RECEIVED',
      sourceDeviceId: 'dev-alice-1',
    },
    {
      trx: 'BATCHTRX01',
      method: 'bkash',
      amount: 320.5,
      receivedAt: 1794532000000,
      idempotencyKey: 'idemp-batch-01',
      integritySeal: '0123456789abcdef0123456789abcdef',
      sender: '01700000011',
    },
    {
      trx: '',
      method: 'bkash',
      amount: -10,
      receivedAt: 1794532000001,
      idempotencyKey: 'idemp-batch-bad',
      integritySeal: 'short',
    },
  ];

  const batchRes = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query('SELECT public.ingest_nexora_payments_batch($1, $2::jsonb) AS results', [alphaRpc.id, JSON.stringify(batchInput)]),
    )
  ).rows[0].results;
  assert.equal(batchRes.length, 3);
  assert.equal(batchRes[0].status, 'SYNCED');
  assert.equal(batchRes[0].used, false);
  assert.ok(batchRes[0].serverId);
  assert.equal(batchRes[1].status, 'DUPLICATE_SYNCED');
  assert.equal(batchRes[1].serverId, batchRes[0].serverId);
  assert.equal(batchRes[2].status, 'REJECTED');
  assert.equal(batchRes[2].error, 'INVALID_RECORD');

  // Re-send after server marks row used=true -> DUPLICATE_SYNCED reflects used=true
  await asRole('authenticated', ALICE, (tx) =>
    tx.query("UPDATE public.nexora_payments SET used = true, used_by = 'order-b1' WHERE id = $1::uuid", [batchRes[0].serverId]),
  );
  const dupUsedRes = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query('SELECT public.ingest_nexora_payments_batch($1, $2::jsonb) AS results', [alphaRpc.id, JSON.stringify([batchInput[0]])]),
    )
  ).rows[0].results;
  assert.equal(dupUsedRes[0].status, 'DUPLICATE_SYNCED');
  assert.equal(dupUsedRes[0].used, true);

  // Forbidden raw SMS fields inside batch RPC rejected with 42501
  for (const forbiddenKey of ['body', 'sms_body', 'raw_body', 'message', 'otp', 'pin', 'auth_code']) {
    const poisoned = [{ ...batchInput[0], idempotencyKey: 'idemp-poison', trx: 'POISON1', [forbiddenKey]: 'secret' }];
    await assert.rejects(
      () => asRole('authenticated', ALICE, (tx) => tx.query('SELECT public.ingest_nexora_payments_batch($1, $2::jsonb)', [alphaRpc.id, JSON.stringify(poisoned)])),
      (e) => e.code === '42501',
    );
  }

  // Non-member blocked from calling ingest_nexora_payments_batch on Alpha
  await assert.rejects(
    () => asRole('authenticated', BOB, (tx) => tx.query('SELECT public.ingest_nexora_payments_batch($1, $2::jsonb)', [alphaRpc.id, JSON.stringify([batchInput[0]])])),
    (e) => e.code === '42501',
  );

  // 23. Migration 0005: deactivate_nexora_project blocks further key consumption & payment ingest, preserves USED state permanently
  const deactivated = (
    await asRole('authenticated', ALICE, (tx) => tx.query('SELECT public.deactivate_nexora_project($1) AS ok', [alphaRpc.id]))
  ).rows[0].ok;
  assert.equal(deactivated, true);

  const projAfterDeact = (
    await asRole('authenticated', ALICE, (tx) => tx.query('SELECT active, deleted_at FROM public.nexora_projects WHERE id = $1', [alphaRpc.id]))
  ).rows[0];
  assert.equal(projAfterDeact.active, false);
  assert.ok(projAfterDeact.deleted_at);

  const keyRowAfterDeact = (
    await asRole('authenticated', ALICE, (tx) => tx.query('SELECT status FROM public.nexora_reader_keys WHERE key_prefix = $1', ['RK-ONCE']))
  ).rows[0];
  assert.equal(keyRowAfterDeact.status, 'USED', 'Deactivating project must NEVER restore USED key to UNUSED');

  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query('SELECT public.ingest_nexora_payments_batch($1, $2::jsonb)', [alphaRpc.id, JSON.stringify([batchInput[0]])])),
    (e) => e.code === '42501' && /PROJECT_INACTIVE_OR_DELETED/.test(e.message),
  );
  await assert.rejects(
    () => asRole('authenticated', ALICE, (tx) => tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-alice-1', $2)", [ONE_TIME_KEY, RECOVERY_PROOF])),
    (e) => e.code === '42501' && /PROJECT_INACTIVE_OR_DELETED/.test(e.message),
  );

  // 24. Migration 0006: schema inspection, canonical identity (NULL reader_name preservation), rename, DEBIT/MANUAL batch & remote edit/delete
  const gammaProj = await asRole('authenticated', ALICE, async (tx) =>
    (await tx.query("SELECT * FROM public.create_nexora_project('pg-gamma', 'PG Gamma')")).rows[0],
  );
  const GAMMA_KEY = 'RK-GAMMA-0006';
  await db.query(
    `INSERT INTO public.nexora_reader_keys (project_id, key_hash, key_prefix, reader_name, status)
     VALUES ($1, encode(digest(convert_to($2, 'UTF8'), 'sha256'), 'hex'), 'RK-GAMM', 'Gamma Android Reader', 'UNUSED')`,
    [gammaProj.id, GAMMA_KEY],
  );
  const gammaConsumed = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-gamma-1', 'proof-gamma-1111')", [GAMMA_KEY]),
    )
  ).rows[0];
  assert.equal(gammaConsumed.project_id, gammaProj.id);
  assert.equal(gammaConsumed.project_name, 'PG Gamma');
  assert.ok(gammaConsumed.reader_id);
  assert.equal(gammaConsumed.reader_name, 'Gamma Android Reader');
  assert.equal(gammaConsumed.activation_status, 'ACTIVE');
  assert.equal(gammaConsumed.key_status, 'USED');
  assert.equal(gammaConsumed.schema_version, 7);

  const schemaCheck = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.inspect_and_init_nexora_schema($1, 'SUPABASE_POOLER_TX') AS res", [gammaProj.id]),
    )
  ).rows[0].res;
  assert.equal(schemaCheck.ok, true);
  assert.equal(schemaCheck.schema_version, 7);
  assert.equal(schemaCheck.identity.database_provider, 'SUPABASE_POOLER_TX');
  assert.equal(schemaCheck.identity.reader_name, 'Gamma Android Reader');
  assert.deepEqual(schemaCheck.missing_tables, []);
  assert.deepEqual(schemaCheck.missing_columns, []);
  assert.deepEqual(schemaCheck.invalid_column_types, []);
  assert.deepEqual(schemaCheck.nullable_violations, []);
  assert.deepEqual(schemaCheck.missing_constraints, []);
  assert.deepEqual(schemaCheck.missing_indexes, []);

  const renamedId = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.rename_nexora_project($1, 'PG Gamma Renamed') AS id", [gammaProj.id]),
    )
  ).rows[0].id;
  assert.equal(renamedId.project_name, 'PG Gamma Renamed');

  const debitManualBatch = [
    {
      trx: 'GAMMA_DEBIT_1',
      method: 'bkash',
      direction: 'DEBIT',
      transactionType: 'SEND_MONEY',
      amount: 450.0,
      balance: 1200.5,
      currency: 'BDT',
      sender: '01711112222',
      receiverNumber: '01822223333',
      simSlot: 1,
      sourceType: 'MANUAL',
      receivedAt: 1794533000000,
      transactionAt: 1794532995000,
      originalTimezone: 'Asia/Dhaka',
      idempotencyKey: 'idemp-gamma-1',
      integritySeal: 'abcdef0123456789abcdef0123456789',
    },
  ];
  const debitRes = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query('SELECT public.ingest_nexora_payments_batch($1, $2::jsonb) AS results', [gammaProj.id, JSON.stringify(debitManualBatch)]),
    )
  ).rows[0].results;
  assert.equal(debitRes[0].status, 'SYNCED');
  assert.equal(debitRes[0].sourceType, 'MANUAL');

  const edited = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query(
        'SELECT public.update_nexora_payment_metadata($1, $2, $3::jsonb) AS res',
        [gammaProj.id, 'GAMMA_DEBIT_1', JSON.stringify({ receiverNumber: '01933334444', amount: 475.0 })],
      ),
    )
  ).rows[0].res;
  assert.equal(edited.updated, true);

  // Reader (non-owner) cannot remote delete; Owner can remote delete
  await asRole('authenticated', ALICE, (tx) =>
    tx.query("INSERT INTO public.nexora_project_members (project_id, user_id, role) VALUES ($1, $2, 'reader')", [gammaProj.id, CHARLIE]),
  );
  await assert.rejects(
    () => asRole('authenticated', CHARLIE, (tx) => tx.query("SELECT public.delete_nexora_payment_remote($1, 'GAMMA_DEBIT_1')", [gammaProj.id])),
    (e) => e.code === '42501',
  );
  const remoteDeleted = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.delete_nexora_payment_remote($1, 'GAMMA_DEBIT_1') AS res", [gammaProj.id]),
    )
  ).rows[0].res;
  assert.equal(remoteDeleted.deleted, true);

  // 25. Migration 0007: Read-only preflight RPC, reader_name requirement, project_name mismatch guard before consumption, and deep schema diagnostics
  const deltaProj = await asRole('authenticated', ALICE, async (tx) =>
    (await tx.query("SELECT * FROM public.create_nexora_project('pg-delta', 'PG Delta')")).rows[0],
  );
  const DELTA_UNNAMED_KEY = 'RK-DELTA-NONAME';
  const DELTA_NAMED_KEY = 'RK-DELTA-NAMED';
  await db.query(
    `INSERT INTO public.nexora_reader_keys (project_id, key_hash, key_prefix, reader_name, status)
     VALUES
       ($1, encode(digest(convert_to($2, 'UTF8'), 'sha256'), 'hex'), 'RK-DLTN', NULL, 'UNUSED'),
       ($1, encode(digest(convert_to($3, 'UTF8'), 'sha256'), 'hex'), 'RK-DLTY', 'Delta Store Reader', 'UNUSED')`,
    [deltaProj.id, DELTA_UNNAMED_KEY, DELTA_NAMED_KEY],
  );

  // 25a. Preflight & consumption fail safely when reader_name is NULL without consuming key
  const preflightUnnamed = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.preflight_nexora_reader_key($1, 'dev-delta-1', 'PG Delta') AS res", [DELTA_UNNAMED_KEY]),
    )
  ).rows[0].res;
  assert.equal(preflightUnnamed.ok, false);
  assert.equal(preflightUnnamed.error_code, 'READER_NAME_NOT_CONFIGURED');

  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-delta-1', 'proof-delta-1', 'PG Delta')", [DELTA_UNNAMED_KEY]),
      ),
    (e) => e.code === '22023' && /READER_NAME_NOT_CONFIGURED/.test(e.message),
  );
  const unnamedStillUnused = (
    await db.query("SELECT status FROM public.nexora_reader_keys WHERE key_prefix = 'RK-DLTN'")
  ).rows[0];
  assert.equal(unnamedStillUnused.status, 'UNUSED', 'Key missing reader_name must remain UNUSED after rejection');

  // 25b. Non-member preflight denies access without leaking project_name or reader_name
  const nonMemberPreflight = (
    await asRole('authenticated', BOB, (tx) =>
      tx.query("SELECT public.preflight_nexora_reader_key($1, 'dev-bob-1', 'PG Delta') AS res", [DELTA_NAMED_KEY]),
    )
  ).rows[0].res;
  assert.equal(nonMemberPreflight.ok, false);
  assert.equal(nonMemberPreflight.error_code, 'PERMISSION_DENIED');
  assert.equal(nonMemberPreflight.project_name, undefined);
  assert.equal(nonMemberPreflight.reader_name, undefined);

  // 25c. Mismatched project name blocks preflight AND consumption while keeping key UNUSED
  const mismatchPreflight = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.preflight_nexora_reader_key($1, 'dev-delta-1', 'Wrong Project Name') AS res", [DELTA_NAMED_KEY]),
    )
  ).rows[0].res;
  assert.equal(mismatchPreflight.ok, false);
  assert.equal(mismatchPreflight.error_code, 'PROJECT_NAME_MISMATCH');
  assert.equal(mismatchPreflight.project_name, 'PG Delta');

  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-delta-1', 'proof-delta-2', 'Wrong Project Name')", [DELTA_NAMED_KEY]),
      ),
    (e) => e.code === '22023' && /PROJECT_NAME_MISMATCH/.test(e.message),
  );
  const namedStillUnusedAfterMismatch = (
    await db.query("SELECT status FROM public.nexora_reader_keys WHERE key_prefix = 'RK-DLTY'")
  ).rows[0];
  assert.equal(namedStillUnusedAfterMismatch.status, 'UNUSED', 'Project name mismatch must NEVER consume one-time key');

  // 25d. Read-only preflight passes on normalized match ('  pg   delta  ') and still leaves key UNUSED
  const validPreflight = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.preflight_nexora_reader_key($1, 'dev-delta-1', '  pg   delta  ') AS res", [DELTA_NAMED_KEY]),
    )
  ).rows[0].res;
  assert.equal(validPreflight.ok, true);
  assert.equal(validPreflight.project_name, 'PG Delta');
  assert.equal(validPreflight.reader_name, 'Delta Store Reader');
  assert.equal(validPreflight.key_status, 'UNUSED');
  assert.equal(
    (await db.query("SELECT status FROM public.nexora_reader_keys WHERE key_prefix = 'RK-DLTY'")).rows[0].status,
    'UNUSED',
    'Read-only preflight must NOT consume key',
  );

  // 25e. Actual consumption succeeds with matching normalized name
  const deltaConsumed = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT * FROM public.consume_nexora_reader_key($1, 'dev-delta-1', 'proof-delta-2', '  PG   DELTA  ')", [DELTA_NAMED_KEY]),
    )
  ).rows[0];
  assert.equal(deltaConsumed.activated, true);
  assert.equal(deltaConsumed.status, 'USED');
  assert.equal(deltaConsumed.project_name, 'PG Delta');
  assert.equal(deltaConsumed.reader_name, 'Delta Store Reader');

  // 25f. Safe non-destructive schema auto-initialization preserves rows & fixes missing index;
  //      incompatible column types are never altered silently and fail closed (ok=false)
  const deltaBatchRes = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query(
        'SELECT public.ingest_nexora_payments_batch($1, $2::jsonb) AS results',
        [
          deltaProj.id,
          JSON.stringify([
            {
              trx: 'DELTA_INIT_TRX1',
              method: 'bkash',
              amount: 999.0,
              receivedAt: 1794534000000,
              idempotencyKey: 'idemp-delta-init-1',
              integritySeal: 'abcdef0123456789abcdef0123456789',
            },
          ]),
        ],
      ),
    )
  ).rows[0].results;
  assert.equal(deltaBatchRes[0].status, 'SYNCED');

  await db.exec('DROP INDEX public.idx_nexora_payments_project_tx_type;');
  const repairedSchema = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.inspect_and_init_nexora_schema($1, 'SUPABASE_REST') AS res", [deltaProj.id]),
    )
  ).rows[0].res;
  assert.equal(repairedSchema.ok, true);
  assert.ok(repairedSchema.initialized_items.includes('index:idx_nexora_payments_project_tx_type'));
  assert.deepEqual(repairedSchema.missing_indexes, []);

  // Verify existing data row was preserved untouched during auto-initialization
  const preservedRows = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT trx, amount::numeric::float8 AS amt FROM public.nexora_payments WHERE project_id = $1 AND trx = 'DELTA_INIT_TRX1'", [deltaProj.id]),
    )
  ).rows;
  assert.equal(preservedRows.length, 1);
  assert.equal(preservedRows[0].amt, 999);

  // Verify incompatible column type fails closed without silent alteration (tested inside rolled-back tx)
  await db.exec('BEGIN; ALTER TABLE public.nexora_payments ALTER COLUMN amount TYPE integer USING amount::integer;');
  const incompatibleTypeSchema = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.inspect_and_init_nexora_schema($1, 'SUPABASE_REST') AS res", [deltaProj.id]),
    )
  ).rows[0].res;
  await db.exec('ROLLBACK;');
  assert.equal(incompatibleTypeSchema.ok, false);
  assert.ok(incompatibleTypeSchema.invalid_column_types.includes('nexora_payments.amount:integer!=numeric'));

  // 26. SQL injection / malformed input boundary tests against Reader Key RPCs
  const SQLI_KEY = 'RK-SQLI-BOUNDARY-0001';
  await db.query(
    `INSERT INTO public.nexora_reader_keys (project_id, key_hash, key_prefix, reader_name, status)
     VALUES ($1, encode(digest(convert_to($2, 'UTF8'), 'sha256'), 'hex'), 'RK-SQLI', 'SQLi Reader', 'UNUSED')`,
    [deltaProj.id, SQLI_KEY],
  );
  const sqlPayloadKey = "RK-INJ'; DROP TABLE public.nexora_reader_keys; --";
  const payloadProjectName = "PG Delta'; DELETE FROM public.nexora_payments; --";
  const payloadDeviceId = "dev'; DROP TABLE public.nexora_payments; --";

  const injKeyPreflight = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query("SELECT public.preflight_nexora_reader_key($1, 'dev-sqli-1', 'PG Delta') AS res", [sqlPayloadKey]),
    )
  ).rows[0].res;
  assert.equal(injKeyPreflight.ok, false, 'SQLi-like key must be treated as a plain key hash lookup');
  assert.equal(injKeyPreflight.error_code, 'READER_KEY_NOT_FOUND');

  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query('SELECT * FROM public.consume_nexora_reader_key($1, $2, $3, $4)', [
          sqlPayloadKey,
          payloadDeviceId,
          'proof-sqli-1111',
          payloadProjectName,
        ]),
      ),
    (e) => e.code === 'P0002' && /READER_KEY_NOT_FOUND/.test(e.message),
  );

  const injProjectNamePreflight = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query('SELECT public.preflight_nexora_reader_key($1, $2, $3) AS res', [
        SQLI_KEY,
        payloadDeviceId,
        payloadProjectName,
      ]),
    )
  ).rows[0].res;
  assert.equal(injProjectNamePreflight.ok, false);
  assert.equal(injProjectNamePreflight.error_code, 'PROJECT_NAME_MISMATCH');

  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query('SELECT * FROM public.consume_nexora_reader_key($1, $2, $3, $4)', [
          SQLI_KEY,
          payloadDeviceId,
          'proof-sqli-2222',
          payloadProjectName,
        ]),
      ),
    (e) => e.code === '22023' && /PROJECT_NAME_MISMATCH/.test(e.message),
  );
  const sqliKeyRow = (
    await db.query("SELECT status FROM public.nexora_reader_keys WHERE key_prefix = 'RK-SQLI'")
  ).rows[0];
  assert.equal(sqliKeyRow.status, 'UNUSED', 'SQLi project name must never consume the key');

  // Read-only preflight with SQL metacharacters in device_id + matching name must succeed without consuming
  const metaPreflight = (
    await asRole('authenticated', ALICE, (tx) =>
      tx.query('SELECT public.preflight_nexora_reader_key($1, $2, $3) AS res', [
        SQLI_KEY,
        "dev'; DROP TABLE public.nexora_reader_keys; --",
        '  pg   DELTA  ',
      ]),
    )
  ).rows[0].res;
  assert.equal(metaPreflight.ok, true);
  assert.equal(
    (await db.query("SELECT status FROM public.nexora_reader_keys WHERE key_prefix = 'RK-SQLI'")).rows[0].status,
    'UNUSED',
  );

  // Malformed inputs: oversized key, empty device_id, null arguments are rejected safely
  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query("SELECT public.preflight_nexora_reader_key($1, 'dev-ok', 'PG Delta') AS res", ['X'.repeat(65)]),
      ),
    (e) => e.code === '22023' && /INVALID_READER_KEY_FORMAT/.test(e.message),
  );
  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query("SELECT public.preflight_nexora_reader_key($1, '', 'PG Delta') AS res", [SQLI_KEY]),
      ),
    (e) => e.code === '22023' && /INVALID_DEVICE_ID/.test(e.message),
  );
  await assert.rejects(
    () =>
      asRole('authenticated', ALICE, (tx) =>
        tx.query('SELECT * FROM public.consume_nexora_reader_key(NULL, NULL, NULL, NULL)'),
      ),
    (e) => e.code === '22023' && /INVALID_READER_KEY_FORMAT/.test(e.message),
  );

  // Catalog integrity after all injection payloads: tables and payment rows still exist
  const intact = (
    await db.query(`
      SELECT to_regclass('public.nexora_reader_keys') IS NOT NULL AS keys_ok,
             to_regclass('public.nexora_payments') IS NOT NULL AS pay_ok,
             (SELECT COUNT(*)::int FROM public.nexora_payments WHERE trx = 'DELTA_INIT_TRX1') AS pay_row
    `)
  ).rows[0];
  assert.equal(intact.keys_ok, true);
  assert.equal(intact.pay_ok, true);
  assert.equal(intact.pay_row, 1);

  console.log('ALL REAL POSTGRESQL MIGRATION, RLS, ONE-TIME-KEY, PREFLIGHT, AUTO-INIT, BATCH-SYNC, IMMUTABILITY, QUARANTINE, SQL-INJECTION-BOUNDARY & OWNER-BOOTSTRAP ASSERTIONS PASSED');
} finally {
  if (db) {
    await db.close().catch(() => {});
  }
  fs.rmSync(dataDir, { recursive: true, force: true });
  cleanupTemp();
}
