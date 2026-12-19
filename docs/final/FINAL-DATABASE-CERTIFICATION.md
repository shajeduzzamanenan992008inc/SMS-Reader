# FINAL-DATABASE-CERTIFICATION.md

তারিখ: 2026-12-19  
Scope: ৭টি Supabase migration, RLS, RPC, provider detection, PGlite যাচাই।

## 1. Migration তালিকা ও ক্রম

1. `202611230001_nexora_projects_and_memberships.sql` — projects, project_members, payments base ও helper RLS functions।
2. `202611230002_nexora_payments_project_scoped_rls.sql` — payments RLS проект-scoped।
3. `202611230003_legacy_body_column_quarantine.sql` — পুরোনো `body` column quarantine।
4. `202611230004_nexora_owner_bootstrap_and_isolation_hardening.sql` — helper functions (`pg_catalog, public` search_path), owner bootstrap, immutability triggers, last-owner protection।
5. `202612170005_nexora_one_time_reader_keys_and_batch_sync.sql` — `nexora_reader_keys`, atomic consume, sync batches, idempotency।
6. `202612180006_nexora_schema_init_identity_and_payment_fields.sql` — schema init/identity/payment fields।
7. `202612180007_nexora_preflight_identity_and_deep_schema.sql` — preflight identity (`reader_name`, key metadata), deep schema, 4-arg consume with `p_expected_project_name`।

ক্রম timestamp-অনুযায়ী সঠিক; validator `node scripts/validate-supabase-migrations.mjs` → **PASS** (14 policy tests সহ)।

## 2. Migration 007-এর DROP/CREATE বিশ্লেষণ

- 007 শুধু নিজের function signature পরিবর্তনের জন্য:
  - `DROP FUNCTION IF EXISTS public.consume_nexora_reader_key(text, text, text);`
  - সুরক্ষামূলকভাবে 4-arg পুরোনো signature থাকলে সেটিও drop।
  - নতুন 4-arg `consume_nexora_reader_key(text, text, text, text)` তৈরি (শেষ arg `DEFAULT NULL`)।
- অন্য কোনো table/view/trigger/function এই function-এর উপর নির্ভর করে না (migration 전체 grep ও PGlite application সফল প্রমাণ)।
- 3-arg signature drop-এর পর পুরোনো Android ক্লায়েন্ট 3-arg RPC call করলে PostgREST signature match করে `DEFAULT NULL` থাকায় 3 positional arg দিয়েও কাজ করে (PostgreSQL function resolution positional-default match)।
- Android নতুন ক্লায়েন্ট pre-0007 deployment-এ 4th arg পাঠায় না (preflight 404 গার্ড); 007-এর পরে পাঠায়।
- ফলাফল: destructive নয়; fresh ইনস্টল ও 0001→0007 sequential upgrade উভয়ই PGlite-তে সফল।

## 3. PGlite/PostgreSQL যাচাই

```
ALL REAL POSTGRESQL ... ASSERTIONS PASSED
```

`node scripts/test-supabase-pglite.mjs` (PGlite 0.6.0, PostgreSQL 19.0):
- fresh DB-তে সব migration apply;
- RLS policy behavior, cross-project deny;
- one-time key consume ও race/concurrency;
- revoked/expired/wrong-device/wrong-project;
- preflight identity ও schema version;
- batch sync idempotency।
বিস্তারিত assertion names script ও test log-এ আছে। **actual Supabase host-এ চালানো হয়নি** (credential নেই)।

## 4. Security properties verified statically ও runtime (PGlite)

- SECURITY DEFINER functions: `SET search_path = pg_catalog, public`; public execute revoke, authenticated-only grants।
- RLS enabled on all `nexora_*` tables; policies project_members/owner ভিত্তিক; service_role শুধু server-পাশে (Android-এ কখনো নয়)।
- Key consume `FOR UPDATE` + consumed_at/installation binding; replay denied।
- Unique constraints (batch idempotency key, payment identity) ও FK (project membership cascade)।
- Payment immutability trigger; last-owner protection।
- `reader_name` nullable; missing হলে RPC error `READER_NAME_NOT_CONFIGURED` (fail-closed)।

## 5. Provider detection ও URLrules

- `SupabasePoolerConfig` + `Store`/`Api`: Supabase Pooler ও HTTPS REST gateway; direct/session/transaction gateway-তে HTTPS থাকলে সমর্থিত; bare `postgres://`/`postgresql://` Android-এ সরাসরি connection নয় — HTTPS gateway mapping/diagnostics।
- Firebase RTDB REST (`firebase/database.rules.json`), custom HTTPS gateway, অন্যান্য provider-এর জন্য Android app appropriate gateway/config ব্যবহার করে; PostgreSQL credentials Android-এ সংরক্ষিত/প্রকাশিত হয় না।
- Provider detection/URL validation tests (`SupabasePoolerConfigTest`, provider/rejection tests in `Phase2x` suites)।

## 6. Deployment gap ও সুপারিশ

- Migration 007-এর পর Supabase PostgREST schema cache reload দরকার হতে পারে (Supabase hosted-এ মাইগ্রেশন চালালে সাধারণত event trigger auto-reload; যদি ম্যানুয়ালি চালানো হয় তবে `NOTIFY pgrst, 'reload schema';` চালাতে হবে)।
- Own production Supabase project-এ migration apply ও admin/owner flow-এ `reader_name` provisioning চালানো owner duty।
- Key-Gen reference repo-র `reader_keys` schema এই migrations-এর `nexora_reader_keys` থেকে আলাদা; একত্রীকরণের সিদ্ধান্ত owner/upstream-নির্ভর।

## 7. Verdict

Database layer repository-local ও PGlite-proven; production Supabase live migration/RLS verification owner action সাপেক্ষে বাকি।

## Phase 2 update (2026-12-19)

- Schema 0 is no longer assumed valid. `schema_version` is required explicitly (>=6 legacy 0006 path, >=7 when preflight exists); missing/malformed schema or identity fails closed.
- PGlite suite now also tests SQL injection and malformed inputs at the Reader Key RPC boundary (exit 0).
- Live Supabase apply + PostgREST schema-cache reload remains an owner action.
- Details: `PHASE-2-SQL-SECURITY-AUDIT.md`, `PHASE-2-SCHEMA-COMPATIBILITY.md`.
