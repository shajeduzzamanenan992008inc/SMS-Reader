# Phase 3.1.3 — Repository Baseline and Migration Inventory

## Purpose

Establish the exact, read-only repository state of the NexOra Key Gen reference
repository before any SMS-Reader client contract or test changes are proposed.

## Evidence sources

- Local read-only clone: `/tmp/nexora-key-gen`
- Audit timestamp: `2026-12-18T16:58:10Z`
- Git inspection method: `git rev-parse`, `git status`, `git remote`

## Verified baseline

- Remote URL: `https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen.git`
- Branch: `main`
- HEAD SHA: `0be7e77ef28f0c5e230f370d5cd5456a98963e85`
- Working tree: clean
- HEAD matches reported value: yes

## Migration inventory

### Present in this clone

- `db/migrations/005_nexora_projects.sql`
- `db/migrations/007_project_key_management.sql`
- `db/migrations/009_universal_key_platform.sql`

These files establish the `reader_keys` table and its later extensions.

### Missing in this clone

- `supabase/migrations/202612170005_nexora_one_time_reader_keys_and_batch_sync.sql`
- `supabase/migrations/202612180006_nexora_schema_init_identity_and_payment_fields.sql`
- `supabase/migrations/202612180007_nexora_preflight_identity_and_deep_schema.sql`

Their contents are referenced in `scripts/validate-supabase-migrations.mjs` and in
earlier documentation, but they are not present in this local clone.

### Key schema distinction

- `reader_keys` is defined and extended by the `db/migrations/*.sql` files above.
- `nexora_reader_keys` is not defined by any SQL file in this clone. It appears
  only in reference documentation and test scripts.

This clone therefore cannot prove that `reader_keys` and `nexora_reader_keys` are
the same table.

## Known unresolved questions

- Does `nexora_reader_keys` exist as a separate Supabase schema path?
- Does `consume_nexora_reader_key` define the activation contract for the Reader
  App, or is the Android-facing activation path implemented only through
  `ProjectService.activate_reader()`?
- Are `reader_id` and `reader_name` generated or populated by the Key Gen admin
  service, or are they expected to come from an external key provisioning flow?
