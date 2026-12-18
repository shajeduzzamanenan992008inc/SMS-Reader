# Live Backend Acceptance Report — Status: BLOCKED / NOT EXECUTED

**Status:** `BLOCKED / NOT EXECUTED`  
**Scope:** End-to-end live network tests against deployed `NexOra-Database-key-Gen`, live Supabase Cloud (`supabase.co` + Pooler), and live Firebase Cloud RTDB instances.

---

## 1. Blockers Preventing Live Execution in Container

1. **No Live Production Credentials:** The build sandbox does not contain live `NexOra-Database-key-Gen` base URL / admin tokens, live Supabase project URL/anon keys/user credentials, or live Firebase project credentials (`google-services.json` is intentionally absent from the repository).
2. **External Reference Repository Immutable:** Per Phase 2.7 mandate, `NexOra-Database-key-Gen` cannot be modified or deployed from this workspace.

---

## 2. Offline Stand-Ins Executed (Not Substitutes for Live Cloud QA)

- **Key-Gen API & Universal Key Contracts:** Verified offline via embedded HTTP `ServerSocket` mocks in `Phase27UniversalReaderKeyTest` (`7/7` passed) faithfully modeling `backend/errors.py`, `backend/api/v1/reader.py`, and `backend/api/v1/universal.py`.
- **PostgreSQL & RLS Behavior:** Verified locally on real PostgreSQL `19.0` (`PGlite 0.6.0`) via `scripts/test-supabase-pglite.mjs`.

---

## 3. Owner Pre-Flight Checklist for Live Acceptance

1. Deploy `supabase/migrations/0001` through `0007` to the target Supabase Cloud project.
2. Provision a test user in Supabase Auth (or deploy updated `NexOra-Database-key-Gen` endpoints with owner-approved contract additions).
3. Activate a test project in `NexOra-SMS-Reader` on an Android device, verify live `/api/v1/reader/activate`, `/api/v1/reader/heartbeat`, `/api/v1/reader/status`, and `ingest_nexora_payments_batch`, and inspect resulting rows in Supabase Table Editor.
