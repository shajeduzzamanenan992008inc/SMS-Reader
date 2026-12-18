# Supabase Pooler Integration Architecture

**Design Constraint Preserved:** `app/src/main/res/layout/dialog_project.xml` keeps **strictly 3 input controls** (`etPName`, `etPUrl`, `etPKey`) with zero provider-selection screens or spinners. Format detection is automatic inside `SupabasePoolerConfig.parse(...)`.

---

## 1. Supported Connection String Formats

| Format | Detection Rule (`SupabasePoolerConfig.java`) | Resolved Topology Type | Derived HTTPS REST / RPC Base |
|---|---|---|---|
| **Supabase Transaction Pooler** | `postgres[ql]://` host ends with `.pooler.supabase.com` AND (`port == 6543` OR `pgbouncer=true`) | `SUPABASE_TRANSACTION_POOLER` | `https://<project_ref>.supabase.co` |
| **Supabase Session Pooler** | `postgres[ql]://` host ends with `.pooler.supabase.com` AND `port == 5432` (without `pgbouncer=true`) | `SUPABASE_SESSION_POOLER` | `https://<project_ref>.supabase.co` |
| **Supabase Direct Postgres** | `postgres[ql]://` host `db.<ref>.supabase.co` | `SUPABASE_DIRECT_POSTGRES` | `https://<project_ref>.supabase.co` |
| **Supabase HTTPS REST** | `https://<ref>.supabase.co` | `SUPABASE_REST` | `https://<ref>.supabase.co` |
| **Firebase RTDB** | `https://*.firebaseio.com` or `*.firebasedatabase.app` | `FIREBASE_RTDB` | Normalized HTTPS URL |
| **Custom HTTPS Gateway** | Any other `https://` endpoint (or loopback `http://127.0.0.1` / `localhost` strictly in test mode) | `HTTPS_GATEWAY` | Normalized HTTPS URL |

---

## 2. Project Ref Extraction & Pooler Safety Rules

1. **Pooler Username Format**: Extracts `<project_ref>` cleanly from pooler usernames (`postgres.<ref>`, e.g., `postgres.abcdefghijklmnop`), and falls back to `db.<ref>.supabase.co` hostname parsing for direct URLs, validating against `^[a-z0-9]{10,40}$`.
2. **Pooler Transaction Semantics**:
   - Port `6543` (`Supavisor` transaction mode) forbids multi-statement client session state and prepared statements across transactions.
   - Because direct raw JDBC/PostgreSQL sockets from mobile devices require shipping privileged DB credentials and bypass RLS, `NexOra-SMS-Reader` **never** opens raw TCP Postgres sockets or stores Postgres passwords. Instead:
     - `SupabasePoolerConfig` extracts safe topology metadata (`SUPABASE_TRANSACTION_POOLER`, `SUPABASE_SESSION_POOLER`), scrubs passwords immediately from `canonicalInput` (`postgresql://user@host:port/db`), records a one-way `credentialDigest`, and routes authenticated traffic to Supabase PostgREST HTTPS RPCs:
       - `POST /rest/v1/rpc/consume_nexora_reader_key`
       - `POST /rest/v1/rpc/ingest_nexora_payments_batch`
       - `POST /rest/v1/rpc/deactivate_nexora_project`
3. **UI Display & Error Scrubbing**:
   - `Project.maskedEndpoint(ctx)` calls `SupabasePoolerConfig.maskedLabel()` (e.g., `Supabase Pooler (Tx:6543) • aw***.pooler.supabase.com` wrapped in Bidi LTR isolation for RTL locales).
   - `SupabasePoolerConfig.scrubSecrets(...)` redacts any embedded `user:secret@` or `password=`/`token=`/`apikey=` query parameters before any error reaches `Project.lastError`, `Projects`, `Api` exceptions, or UI dialogs.
4. **TLS Enforcement**: Non-loopback PostgreSQL URIs with `sslmode=disable` and non-HTTPS remote URLs are rejected deterministically with `IllegalArgumentException` / `INVALID_ENDPOINT`.

---

## 3. UI Dialog Validation & User Auth Boundary

- `MainActivity.showProjectDialog` uses `SupabasePoolerConfig.parse(rawUrl, false)` for all 3-field entries.
- If a Postgres URI points to a generic non-Supabase host without a resolvable `<ref>.supabase.co` HTTPS gateway (`cfg.requiresHttpsGateway == true`), activation fails closed cleanly (`ACTIVATION_CONTRACT_BLOCKED`).
- For live Supabase Cloud calls from a mobile client where no Google/Supabase login screen exists yet, `authToken` is empty, so `BackendAuthorization.canConsumeSupabaseReaderKey(authToken)` fails closed cleanly without falling back to `anon` or embedding `service_role` secrets (`BACKEND-INTEGRATION-BLOCKERS.md`).
