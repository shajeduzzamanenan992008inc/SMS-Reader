# Database Integration Report (Supabase Pooler & Firebase RTDB)

**Relevant Classes & Scripts:** `SupabasePoolerConfig.java`, `SupabaseAuthManager.java`, `Api.java`, `supabase/migrations/0001`–`0007`, `firebase/database.rules.json`, `scripts/test-supabase-pglite.mjs`, `scripts/validate-supabase-migrations.mjs`, `scripts/validate-firebase-rules.mjs`

---

## 1. Supabase Integration Architecture

- **Pooler URI Handling (`SupabasePoolerConfig.java`):** Accepts direct HTTPS URLs (`https://<ref>.supabase.co`), Transaction/Session Pooler `postgres://` / `postgresql://` URIs (`aws-0-<region>.pooler.supabase.com:6543` / `5432`), and hybrid Key-Gen URLs (`https://keygen.example/api/v1?supabase_url=...`). Always derives `https://<ref>.supabase.co` PostgREST endpoint while stripping/scrubbing raw DB passwords in memory and logs.
- **Encrypted Supabase Account Session (`SupabaseAuthManager.java`):** Authenticates email/password against `/auth/v1/token` and stores access/refresh tokens exclusively encrypted with AES-256-GCM inside Keystore-backed storage.
- **Migrations `0001`–`0007` (Verified on Real PostgreSQL `19.0` via PGlite `0.6.0`):**
  - Enforces strict Row-Level Security (`owner_uid = auth.uid()`), immutable financial facts (`trx_id`, `amount`, `provider` cannot be mutated post-ingest), atomic one-time `consume_nexora_reader_key` with recovery nonce idempotency, preflight project/reader-name checks, deep `inspect_and_init_nexora_schema` (`schema_version = 7`), and idempotent `ingest_nexora_payments_batch`.

---

## 2. Firebase RTDB Integration

- `firebase/database.rules.json` locks `/projects/{projectId}/payments` to project-scoped authenticated sessions and denies unauthenticated root `/readers` access (eliminating legacy root `/readers/{key}` exposure).
- `scripts/validate-firebase-rules.mjs` passed all `18+` rule and owner-bootstrap policy assertions.

---

## 3. External Live Verification Boundary

Live cloud Supabase/Firebase round-trips require owner deployment of `supabase/migrations/0001`–`0007`, live Supabase project credentials, and Firebase project configuration; therefore live cloud E2E execution is documented as `BLOCKED / NOT EXECUTED` in `LIVE-BACKEND-ACCEPTANCE.md`.
