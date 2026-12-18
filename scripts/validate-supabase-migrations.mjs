#!/usr/bin/env node
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

const migrationsDir = path.resolve(process.cwd(), 'supabase/migrations');
const m1 = fs.readFileSync(path.join(migrationsDir, '202611230001_nexora_projects_and_memberships.sql'), 'utf8');
const m2 = fs.readFileSync(path.join(migrationsDir, '202611230002_nexora_payments_project_scoped_rls.sql'), 'utf8');
const m3 = fs.readFileSync(path.join(migrationsDir, '202611230003_legacy_body_column_quarantine.sql'), 'utf8');
const m4 = fs.readFileSync(path.join(migrationsDir, '202611230004_nexora_owner_bootstrap_and_isolation_hardening.sql'), 'utf8');
const m5 = fs.readFileSync(path.join(migrationsDir, '202612170005_nexora_one_time_reader_keys_and_batch_sync.sql'), 'utf8');
const m6 = fs.readFileSync(path.join(migrationsDir, '202612180006_nexora_schema_init_identity_and_payment_fields.sql'), 'utf8');
const m7 = fs.readFileSync(path.join(migrationsDir, '202612180007_nexora_preflight_identity_and_deep_schema.sql'), 'utf8');

// 1. Static SQL schema & RLS invariant assertions across all 5 migrations
assert.ok(m1.includes('FORCE ROW LEVEL SECURITY'), 'Migration 0001 must enforce FORCE ROW LEVEL SECURITY');
assert.ok(m1.includes('REVOKE ALL ON public.nexora_projects FROM PUBLIC, anon'), 'Anon/public must be revoked on nexora_projects');
assert.ok(m1.includes('REVOKE ALL ON public.nexora_project_members FROM PUBLIC, anon'), 'Anon/public must be revoked on nexora_project_members');
assert.ok(m1.includes('REVOKE ALL ON public.nexora_reader_installations FROM PUBLIC, anon'), 'Anon/public must be revoked on nexora_reader_installations');
assert.ok(m1.includes('GRANT SELECT ON public.nexora_reader_installations TO authenticated;'), 'Authenticated users only get SELECT on nexora_reader_installations');
assert.ok(!/GRANT\s+(INSERT|UPDATE|DELETE)[^;]*\bnexora_reader_installations\b/i.test(m1), 'Clients must NEVER receive write grants on nexora_reader_installations');

assert.ok(m2.includes('CONSTRAINT uq_nexora_payments_project_method_trx UNIQUE (project_id, method, trx)'), 'Transactions must be unique per (project_id, method, trx)');
assert.ok(m2.includes('CONSTRAINT uq_nexora_payments_project_idempotency UNIQUE (project_id, idempotency_key)'), 'Idempotency must be project-scoped');
assert.ok(m2.includes('REVOKE ALL ON public.nexora_payments FROM PUBLIC, anon'), 'Anon/public must be revoked on nexora_payments');
for (const forbidden of ['sms_body', 'raw_body', 'otp', 'pin', 'auth_code']) {
  assert.ok(!new RegExp(`\\b${forbidden}\\b`, 'i').test(m2), `nexora_payments table must NEVER declare raw sensitive column '${forbidden}'`);
}

assert.ok(m3.includes('REVOKE SELECT (%I), INSERT (%I), UPDATE (%I)'), 'Legacy body quarantine must revoke SELECT/INSERT/UPDATE on raw body columns');

assert.ok(m4.includes('CREATE OR REPLACE FUNCTION public.create_nexora_project'), 'Migration 0004 must define create_nexora_project bootstrap RPC');
assert.ok(m4.includes('CREATE TRIGGER trg_nexora_projects_owner_member_after'), 'Migration 0004 must create AFTER INSERT owner membership trigger');
assert.ok(m4.includes('REVOKE ALL ON FUNCTION public.create_nexora_project(text, text) FROM PUBLIC, anon'), 'create_nexora_project must revoke PUBLIC & anon execute');
assert.ok(m4.includes('GRANT EXECUTE ON FUNCTION public.create_nexora_project(text, text) TO authenticated'), 'create_nexora_project must grant execute strictly to authenticated');
assert.ok(m4.includes('CREATE OR REPLACE FUNCTION public.can_select_bootstrapping_nexora_project'), 'Migration 0004 must support INSERT ... RETURNING * bootstrap without weakening RLS');
assert.ok(m4.includes('REVOKE ALL ON FUNCTION public.can_select_bootstrapping_nexora_project(uuid, uuid) FROM PUBLIC, anon'), 'Bootstrapping select helper must revoke PUBLIC & anon execute');
assert.ok(m4.includes('SET search_path = pg_catalog, public'), 'SECURITY DEFINER functions must lock search_path');
assert.ok(m4.includes('protect_last_nexora_project_owner'), 'Migration 0004 must prevent orphaning sole project owner');
assert.ok(m4.includes('Cross-project reassignment of payment records is prohibited'), 'Migration 0004 must preserve cross-project immutability');

assert.ok(m5.includes('CREATE TABLE IF NOT EXISTS public.nexora_reader_keys'), 'Migration 0005 must create nexora_reader_keys');
assert.ok(m5.includes('ALTER TABLE public.nexora_reader_keys FORCE ROW LEVEL SECURITY'), 'Migration 0005 must enforce FORCE ROW LEVEL SECURITY on nexora_reader_keys');
assert.ok(m5.includes('REVOKE ALL ON public.nexora_reader_keys FROM PUBLIC, anon'), 'Anon/public must be revoked on nexora_reader_keys');
assert.ok(m5.includes('prevent_nexora_reader_key_reactivation'), 'Migration 0005 must permanently block reverting USED/REVOKED keys to UNUSED');
assert.ok(m5.includes('CREATE OR REPLACE FUNCTION public.consume_nexora_reader_key'), 'Migration 0005 must define consume_nexora_reader_key RPC');
assert.ok(m5.includes('REVOKE ALL ON FUNCTION public.consume_nexora_reader_key(text, text, text) FROM PUBLIC, anon'), 'consume_nexora_reader_key must revoke PUBLIC & anon execute');
assert.ok(m5.includes('CREATE OR REPLACE FUNCTION public.deactivate_nexora_project'), 'Migration 0005 must define deactivate_nexora_project RPC');
assert.ok(m5.includes('REVOKE ALL ON FUNCTION public.deactivate_nexora_project(uuid) FROM PUBLIC, anon'), 'deactivate_nexora_project must revoke PUBLIC & anon execute');
assert.ok(m5.includes('CREATE OR REPLACE FUNCTION public.ingest_nexora_payments_batch'), 'Migration 0005 must define ingest_nexora_payments_batch RPC');
assert.ok(m5.includes('REVOKE ALL ON FUNCTION public.ingest_nexora_payments_batch(uuid, jsonb) FROM PUBLIC, anon'), 'ingest_nexora_payments_batch must revoke PUBLIC & anon execute');
assert.ok(m5.includes('Forbidden raw SMS or authentication field in sync batch'), 'ingest_nexora_payments_batch must reject raw SMS/OTP/PIN fields');
assert.ok(!/GRANT\s+(INSERT|UPDATE|DELETE)[^;]*\bnexora_reader_keys\b/i.test(m5), 'Clients must NEVER receive direct write grants on nexora_reader_keys');

assert.ok(m6.includes('CREATE TABLE IF NOT EXISTS public.nexora_schema_migrations'), 'Migration 0006 must create nexora_schema_migrations');
assert.ok(m6.includes('REVOKE ALL ON public.nexora_schema_migrations FROM PUBLIC, anon'), 'Anon/public must be revoked on nexora_schema_migrations');
assert.ok(m6.includes('CREATE OR REPLACE FUNCTION public.verify_nexora_project_identity'), 'Migration 0006 must define verify_nexora_project_identity');
assert.ok(m6.includes('CREATE OR REPLACE FUNCTION public.inspect_and_init_nexora_schema'), 'Migration 0006 must define inspect_and_init_nexora_schema');
assert.ok(m6.includes('CREATE OR REPLACE FUNCTION public.rename_nexora_project'), 'Migration 0006 must define rename_nexora_project');
assert.ok(m6.includes('CREATE OR REPLACE FUNCTION public.delete_nexora_payment_remote'), 'Migration 0006 must define delete_nexora_payment_remote');
assert.ok(m6.includes('CREATE OR REPLACE FUNCTION public.update_nexora_payment_metadata'), 'Migration 0006 must define update_nexora_payment_metadata');
assert.ok(m6.includes('REVOKE ALL ON FUNCTION public.verify_nexora_project_identity(uuid) FROM PUBLIC, anon'), 'verify_nexora_project_identity must revoke anon');
assert.ok(m6.includes('REVOKE ALL ON FUNCTION public.inspect_and_init_nexora_schema(uuid, text) FROM PUBLIC, anon'), 'inspect_and_init_nexora_schema must revoke anon');

assert.ok(m7.includes('CREATE OR REPLACE FUNCTION public.preflight_nexora_reader_key'), 'Migration 0007 must define preflight_nexora_reader_key');
assert.ok(m7.includes('REVOKE ALL ON FUNCTION public.preflight_nexora_reader_key(text, text, text) FROM PUBLIC, anon'), 'preflight_nexora_reader_key must revoke anon');
assert.ok(m7.includes('READER_NAME_NOT_CONFIGURED'), 'Migration 0007 must enforce reader_name presence before consumption');
assert.ok(m7.includes('PROJECT_NAME_MISMATCH'), 'Migration 0007 must enforce canonical project_name consistency');
assert.ok(m7.includes('REVOKE ALL ON FUNCTION public.consume_nexora_reader_key(text, text, text, text) FROM PUBLIC, anon'), '4-arg consume_nexora_reader_key must revoke anon');
assert.ok(m7.includes('invalid_column_types'), 'Migration 0007 must verify column data types');
assert.ok(m7.includes('initialized_items'), 'Migration 0007 must perform safe non-destructive schema auto-initialization');
assert.ok(m7.includes('missing_constraints'), 'Migration 0007 must verify critical table constraints');
assert.ok(m7.includes('missing_indexes'), 'Migration 0007 must verify critical table indexes');

// 2. Behavioral RLS & Owner Bootstrap simulation across all 14 Phase 6.5 scenarios
class SupabasePolicyHarness {
  constructor() {
    this.projects = new Map();
    this.members = new Map(); // `${projectId}:${uid}` -> { project_id, user_id, role }
    this.payments = new Map();
    this.seq = 0;
  }

  _requireAuth(session) {
    if (!session || !session.uid) throw new Error('42501: Authenticated session required');
    return session.uid;
  }

  _roleFor(projectId, uid) {
    if (!uid) return null;
    const row = this.members.get(`${projectId}:${uid}`);
    return row ? row.role : null;
  }

  createProject(session, { project_slug, display_name, owner_user_id }) {
    const uid = this._requireAuth(session);
    if (owner_user_id && owner_user_id !== uid) {
      throw new Error('42501: Caller cannot assign initial project ownership to another user');
    }
    const id = `proj-${++this.seq}`;
    const project = { id, project_slug, display_name, owner_user_id: uid };
    this.projects.set(id, project);
    // Atomic owner bootstrap trigger (AFTER INSERT)
    const memKey = `${id}:${uid}`;
    if (!this.members.has(memKey)) {
      this.members.set(memKey, { project_id: id, user_id: uid, role: 'owner' });
    }
    return project;
  }

  updateProjectOwner(session, projectId, nextOwnerUid) {
    const uid = this._requireAuth(session);
    if (this._roleFor(projectId, uid) !== 'owner') {
      throw new Error('42501: RLS violation - caller is not project owner');
    }
    const proj = this.projects.get(projectId);
    if (!proj) throw new Error('P0002: Not found');
    if (nextOwnerUid && nextOwnerUid !== proj.owner_user_id) {
      throw new Error('42501: Project owner_user_id is immutable and cannot be transferred via direct update');
    }
    return proj;
  }

  insertMembership(session, { project_id, user_id, role }) {
    const uid = this._requireAuth(session);
    if (this._roleFor(project_id, uid) !== 'owner') {
      throw new Error('42501: RLS violation - caller is not project owner');
    }
    if (!['owner', 'reader', 'viewer'].includes(role)) {
      throw new Error('23514: Invalid role');
    }
    const memKey = `${project_id}:${user_id}`;
    if (this.members.has(memKey)) throw new Error('23505: Duplicate membership');
    this.members.set(memKey, { project_id, user_id, role });
  }

  deleteMembership(session, { project_id, user_id }) {
    const uid = this._requireAuth(session);
    if (this._roleFor(project_id, uid) !== 'owner') {
      throw new Error('42501: RLS violation - caller is not project owner');
    }
    const memKey = `${project_id}:${user_id}`;
    const existing = this.members.get(memKey);
    if (!existing) return 0;
    if (existing.role === 'owner' && this.projects.has(project_id)) {
      const remainingOwners = [...this.members.values()].filter(
        (m) => m.project_id === project_id && m.role === 'owner' && m.user_id !== user_id,
      ).length;
      if (remainingOwners < 1) {
        throw new Error('42501: Cannot remove or demote the sole owner of an active project');
      }
    }
    this.members.delete(memKey);
    return 1;
  }

  insertPayment(session, payload) {
    const uid = this._requireAuth(session);
    if (!payload.project_id) throw new Error('42501: Payment records require non-null project_id');
    const role = this._roleFor(payload.project_id, uid);
    if (role !== 'owner' && role !== 'reader') {
      throw new Error('42501: Caller lacks write membership for target project');
    }
    for (const k of Object.keys(payload)) {
      if (['sms_body', 'raw_body', 'body', 'message', 'otp', 'pin', 'auth_code'].includes(k)) {
        throw new Error(`42703: Column '${k}' does not exist in nexora_payments`);
      }
    }
    for (const existing of this.payments.values()) {
      if (existing.project_id === payload.project_id && existing.method === payload.method && existing.trx === payload.trx) {
        throw new Error('23505: duplicate key value violates unique constraint uq_nexora_payments_project_method_trx');
      }
    }
    const row = {
      id: `pay-${++this.seq}`,
      ...payload,
      used: false,
      created_by: uid,
    };
    this.payments.set(row.id, row);
    return row;
  }

  selectPayments(session, projectId) {
    const uid = this._requireAuth(session);
    if (!this._roleFor(projectId, uid)) {
      return [];
    }
    return [...this.payments.values()].filter((p) => p.project_id === projectId);
  }

  updatePayment(session, id, patch) {
    const uid = this._requireAuth(session);
    const oldRow = this.payments.get(id);
    if (!oldRow) throw new Error('P0002: Not found');
    const role = this._roleFor(oldRow.project_id, uid);
    if (role !== 'owner' && role !== 'reader') {
      throw new Error('42501: Caller lacks write membership for target project');
    }
    if (patch.project_id && patch.project_id !== oldRow.project_id) {
      throw new Error('42501: Cross-project reassignment of payment records is prohibited');
    }
    for (const immutableField of ['trx', 'method', 'amount', 'received_at', 'integrity_seal', 'created_by']) {
      if (Object.prototype.hasOwnProperty.call(patch, immutableField) && patch[immutableField] !== oldRow[immutableField]) {
        throw new Error('42501: Immutable financial & integrity fields cannot be modified');
      }
    }
    if (oldRow.used === true && patch.used === false) {
      throw new Error('42501: Payment consumption state cannot revert from used=true to used=false');
    }
    const updated = { ...oldRow, ...patch };
    this.payments.set(id, updated);
    return updated;
  }

  deletePayment(session, id) {
    const uid = this._requireAuth(session);
    const oldRow = this.payments.get(id);
    if (!oldRow) return 0;
    if (this._roleFor(oldRow.project_id, uid) !== 'owner') {
      throw new Error('42501: Only project owner can delete payment rows');
    }
    this.payments.delete(id);
    return 1;
  }
}

const sim = new SupabasePolicyHarness();
const alice = { uid: 'uid-alice' };
const bob = { uid: 'uid-bob' };
const charlie = { uid: 'uid-charlie' };
const dana = { uid: 'uid-dana' };

// Test 1: Unauthenticated project creation blocked
assert.throws(() => sim.createProject(null, { project_slug: 'unauth', display_name: 'Bad' }), /Authenticated/);

// Test 2: Authenticated project creation automatically creates owner membership without circular RLS deadlock
const projA = sim.createProject(alice, { project_slug: 'alpha-shop', display_name: 'Alpha Shop' });
assert.equal(sim._roleFor(projA.id, alice.uid), 'owner', 'Owner membership must be bootstrapped atomically');

// Test 3: Caller cannot spoof initial owner_user_id to another user
assert.throws(
  () => sim.createProject(alice, { project_slug: 'spoof', display_name: 'Spoof', owner_user_id: bob.uid }),
  /another user/,
);

// Test 4: Unauthorized membership insertion by non-owner blocked
assert.throws(
  () => sim.insertMembership(bob, { project_id: projA.id, user_id: bob.uid, role: 'owner' }),
  /not project owner/,
);

// Test 5: Create second project for Bob; cross-project read returns 0 rows
const projB = sim.createProject(bob, { project_slug: 'beta-shop', display_name: 'Beta Shop' });
const payA = sim.insertPayment(alice, { project_id: projA.id, trx: 'TRX100', method: 'bkash', amount: 500, received_at: 1000, integrity_seal: 'seal-alpha-0001' });
assert.equal(sim.selectPayments(bob, projA.id).length, 0, 'Cross-project read must return empty set under RLS');

// Test 6: Cross-project write/update/delete denied
assert.throws(
  () => sim.insertPayment(bob, { project_id: projA.id, trx: 'TRX999', method: 'bkash', amount: 100, received_at: 1000 }),
  /write membership/,
);
assert.throws(
  () => sim.updatePayment(bob, payA.id, { used: true }),
  /write membership/,
);
assert.throws(
  () => sim.updatePayment(alice, payA.id, { project_id: projB.id }),
  /Cross-project reassignment/,
);
assert.throws(() => sim.deletePayment(bob, payA.id), /Only project owner/);

// Test 7: Duplicate transaction blocked within same project, allowed across distinct projects
assert.throws(
  () => sim.insertPayment(alice, { project_id: projA.id, trx: 'TRX100', method: 'bkash', amount: 500, received_at: 1001 }),
  /uq_nexora_payments_project_method_trx/,
);
const payB = sim.insertPayment(bob, { project_id: projB.id, trx: 'TRX100', method: 'bkash', amount: 500, received_at: 1001 });
assert.equal(payB.project_id, projB.id);

// Test 8: Missing project ownership denied
assert.throws(() => sim.insertPayment(alice, { project_id: null, trx: 'TRX200', method: 'nagad', amount: 250, received_at: 1002 }), /non-null project_id/);

// Test 9: Ambiguous/raw SMS body column payload rejected
for (const sensitiveCol of ['sms_body', 'raw_body', 'body', 'message', 'otp', 'pin', 'auth_code']) {
  assert.throws(
    () => sim.insertPayment(alice, { project_id: projA.id, trx: 'TRX300', method: 'bkash', amount: 100, received_at: 1003, [sensitiveCol]: 'secret' }),
    /does not exist/,
  );
}

// Test 10: Used monotonicity enforced
sim.updatePayment(alice, payA.id, { used: true, used_by: 'order-1' });
assert.throws(() => sim.updatePayment(alice, payA.id, { used: false }), /revert/);

// Test 11: Owner member invitation & viewer read-only isolation
sim.insertMembership(alice, { project_id: projA.id, user_id: charlie.uid, role: 'reader' });
sim.insertMembership(alice, { project_id: projA.id, user_id: dana.uid, role: 'viewer' });
const payA2 = sim.insertPayment(charlie, { project_id: projA.id, trx: 'TRX101', method: 'nagad', amount: 750, received_at: 1004, integrity_seal: 'seal-alpha-0002' });
assert.equal(sim.selectPayments(dana, projA.id).length, 2, 'Viewer member can read scoped project payments');
assert.throws(() => sim.insertPayment(dana, { project_id: projA.id, trx: 'TRX102', method: 'bkash', amount: 50, received_at: 1005 }), /write membership/);
assert.throws(() => sim.updatePayment(dana, payA2.id, { used: true }), /write membership/);
assert.throws(() => sim.deletePayment(charlie, payA2.id), /Only project owner/);

// Test 12: Member revocation removes read & write capability immediately
assert.equal(sim.deleteMembership(alice, { project_id: projA.id, user_id: charlie.uid }), 1);
assert.equal(sim.selectPayments(charlie, projA.id).length, 0, 'Revoked member must lose project read access');
assert.throws(() => sim.insertPayment(charlie, { project_id: projA.id, trx: 'TRX103', method: 'bkash', amount: 90, received_at: 1006 }), /write membership/);

// Test 13: Sole owner anti-orphan guard & immutable owner_user_id
assert.throws(() => sim.deleteMembership(alice, { project_id: projA.id, user_id: alice.uid }), /sole owner/);
assert.throws(() => sim.updateProjectOwner(alice, projA.id, bob.uid), /immutable/);

// Test 14: Financial & integrity fields remain immutable on UPDATE
assert.throws(() => sim.updatePayment(alice, payA2.id, { amount: 9999 }), /Immutable financial/);
assert.throws(() => sim.updatePayment(alice, payA2.id, { integrity_seal: 'forged-seal-0001' }), /Immutable financial/);

console.log('ALL SUPABASE MIGRATION INVARIANTS & 14 POLICY TESTS PASSED (STATIC/SIMULATED)');
