# Provider Integration Certification — NexOra-SMS-Reader

---

## 1. Verified Backend & Database Connection Modes

| Provider Mode (`SupabasePoolerConfig.ConnectionType`) | URL Parsing & Endpoint Normalization | Upload & Ingestion Path | Credential Protection |
|---|---|---|---|
| **NexOra Key-Gen Platform** (`NEXORA_KEYGEN_API`) | Parses `/api/v1` base URL and optional `?supabase_url=` query target (including URL-encoded Pooler URIs) | Auth/heartbeat via Key-Gen `/api/v1/*`; when no Supabase target URL is attached, fail-closed `SYNC_AUTHORIZATION_BLOCKED` prevents payment leakage | `deviceCredential` or standalone non-reader Universal Key encrypted in `project_creds.enc`; `keyPlatformUrl` never leaked in `projects_meta_v2` |
| **Hybrid Key-Gen + Supabase** (`NEXORA_KEYGEN_API` + `targetSupabaseUrl`) | Extracts `effectiveHttpsBase` for Key-Gen + resolved `https://<ref>.supabase.co` target | Verifies live platform heartbeat/universal auth FIRST, then validates `schema_version >= 6` (`verifySchemaAndIdentityNow`) & batches via `/rest/v1/rpc/ingest_nexora_payments_batch` | Two independent encrypted credentials (`deviceCredential`/`key` + Supabase user JWT `authToken`) |
| **Supabase Direct HTTPS / Pooler (`6543` / `5432`)** (`SUPABASE_REST`, `SUPABASE_TRANSACTION_POOLER`, `SUPABASE_SESSION_POOLER`, `SUPABASE_DIRECT_POSTGRES`) | Scrubs embedded Postgres passwords/API keys immediately via `scrubSecrets()`, derives REST endpoint or enforces `requiresHttpsGateway` fail-closed on non-Supabase raw DB URIs | Authenticated Supabase Auth session (`SupabaseAuthManager` w/ token auto-refresh) + `preflight_nexora_reader_key` + `inspect_and_init_nexora_schema` + `consume_nexora_reader_key` + `ingest_nexora_payments_batch` | Direct raw Postgres passwords NEVER stored or transmitted; `service_role` prohibited |
| **Firebase Realtime Database** (`FIREBASE_RTDB`) | Validates HTTPS `.firebaseio.com` / `.firebasedatabase.app` | Project-scoped `projects/{backendProjectId}/payments/{trx}` with `If-Match: null_etag` (`putIfAbsent`) and sanitized payload | Strictly gated on `BackendAuthorization.canUploadSms()` (`authToken` + `backendProjectId` mandatory) |
| **HTTPS Gateway** (`HTTPS_GATEWAY`) | Enforces HTTPS outside explicit unit-test loopback flag (`setAllowLoopbackForTesting(false)` in prod) | Project-scoped REST gateway contract | Requires scoped `backendProjectId` + `authToken` |

---

## 2. Database Schema & Migration Certification (`PostgreSQL 19.0 / PGlite 0.6.0`)
- Executed `node scripts/validate-firebase-rules.mjs` (`18+` checks PASS).
- Executed `node scripts/validate-supabase-migrations.mjs` (`14` policy checks PASS).
- Executed `node scripts/test-supabase-pglite.mjs` against ephemeral PostgreSQL `19.0` (`PGlite 0.6.0`): Migrations `0001`–`0007`, RLS tenant isolation, atomic one-time key consumption, preflight checks, idempotent recovery, schema auto-init (`schema_version = 7`), batch sync dedupe, immutable payment facts, and deleted-project quarantine all passed cleanly.
- **Note**: Live cloud Supabase/Firebase credentials are absent in this container; remote production deployment must run Migrations `0001`–`0007` and Firebase rules deployment prior to live onboarding.
