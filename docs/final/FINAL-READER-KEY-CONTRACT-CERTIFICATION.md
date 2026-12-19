# FINAL-READER-KEY-CONTRACT-CERTIFICATION.md

তারিখ: 2026-12-19

## 1. Authoritative source (read-only inspected)

- Repo: `https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen.git`
- Inspected HEAD: `6d0592eaccd08d38e348d4cdaec1260b5ea14e35` (`Add files via upload`, 2026-12-18)
- Previous audit HEAD `0be7e77...`-এর সাথে পার্থক্য শুধু `CODE_OF_CONDUCT.md`; source/database অপরিবর্তিত।
- Reference repo-তে কোনো modification/commit/push করা হয়নি।

## 2. Endpoints traced

| Endpoint / path | Evidence | Contract |
|---|---|---|
| `POST /api/v1/reader/activate` | `backend/api/v1/reader.py`, `backend/services/project_service.py:2138` | Key+device_id দিয়ে activate; response: `status, project_id, project_name, installation_id, device_credential, activated_at` |
| `POST /api/v1/reader/heartbeat` | `backend/api/v1/reader.py` | device_credential যাচাই, project/revocation state |
| `GET /api/v1/reader/status` | একই | installation/rotation/revocation status |
| Key generation/update/activation/revocation | `universal_service.py:2713 _update_key_row`, `:3076 update_key`, `:2788 activate_key` | `reader_keys` table; SQL fragment hardcoded literal + parameterized values |
| Project deletion cleanup | `project_service.py` / `universal_service.py` | project-scoped key rows cleanup |
| Supabase path | `supabase/migrations/0005-0007` | `nexora_reader_keys`, RPC preflight/consume/inspect/init + batch sync |

## 3. Canonical identity reconciliation

প্রয়োজনীয় পরিচয়: `project_name + reader_key + reader_name`।

| Field | Key-Gen activation response | Supabase preflight/consume | Android handle |
|---|---|---|---|
| `project_name` | ✅ | ✅ (`p_expected_project_name` in 007) | project name verify; mismatch → `ACTIVATION_PROJECT_MISMATCH` |
| `reader_key` | ✅ (input) | ✅ | `ReaderActivation.normalizeKey` |
| `reader_name` | ❌ absent | nullable column; absent → `READER_NAME_NOT_CONFIGURED` | fabrication নেই; fail-closed |
| `reader_id` | ❌ absent | ✅ `reader_id` | optional metadata |
| `key_type` / `key_type_id` / `key_type_name` | ❌ absent | ✅ `key_type` / `key_type_name` | এখন fabrication বাদ; না থাকলে ফাঁকা |
| `permissions` | ❌ absent | ✅ `permissions` | non-empty হলেই যাচাই |
| `expires_at` | ❌ absent | ✅ | না থাকলে মেয়াদ অনুমান নেই |
| `schema_version` | N/A | 007-এ `p_schema_min_version`; consume RPC `schema_version` | না থাকলে **0**; inspect/init সফল না হওয়া পর্যন্ত UNVERIFIED |

## 4. এই ফেজে করা Contract fixes

1. **No fabricated metadata** — `ReaderActivation.activateViaNexoraPlatform`: সার্ভার `key_type_id/key_type_name/key_permissions` না দিলে ফাঁকা থাকে; permission check শুধু সার্ভার-প্রদত্ত non-empty তালিকায়। ফাংশনাল রিগ্রেশনে পূর্বের আচরণ অপরিবর্তিত (admin/standard key server-provided)।
2. **Schema version** — Supabase consume response-এ `schema_version` অনুপস্থিত হলে 6 ধরা বন্ধ; 0। `inspect_and_init_nexora_schema` / `mark_verified_after_init` আগের মতোই।
3. **Pre-0007 backward compatibility** — `consume_nexora_reader_key` 4-arg সংস্করণ 007-এ; পুরোনো (006) deployment-এ 3-arg RPC। Android এখন `preflight` RPC সফল হলেই `p_expected_project_name` পাঠায়; 404 হলে 3-arg আকারে consume করে। ফলে migration 007 প্রয়োগের আগে/পরে দুই অবস্থাতেই activation কাজ করে।

## 5. Reader Key lifecycle (verified by existing + new tests)

- Preflight: key exists, status, expiry, device binding, project match, schema version (`Phase24`, `Phase25`, `Phase27` suites)।
- Consume: atomic one-time consumption, replay reject, wrong-device reject, cross-project reject (`Phase27`, PGlite concurrency/race assertion)।
- Recovery: verified recovery proof ছাড়া re-activation নয়।
- Revocation/delete: tombstone + `status` deny; revoked installation sync deny (`RevocationAndTombstoneTest`, PGlite)।
- Expiry: `REAUTH_REQUIRED`/expired credentials sync block।
- Supabase 401: `Projects.requireSupabaseReauth` → `REAUTH_REQUIRED`, পরবর্তী flush শূন্য network call (`FinalRegressionTest`)।

## 6. `_update_key_row` SQL audit

- `backend/services/universal_service.py:2713`: builds `f"UPDATE reader_keys SET {sql} WHERE id = %s"`; `sql` আসে caller-এর fragment list থেকে।
- Callers inspected:
  - `activate_key`: fixed literal fragments (`status = %s`, `activated_at = %s`, ...) + bindings।
  - `update_key`: allowlisted Python dict → fixed column → placeholder binding; identifier কখনো user input থেকে আসে না।
- বাহ্যিক (HTTP request) থেকে column name inject করার পথ পাওয়া যায়নি; তবে helper নিজে hardened নয়। Upstream-এ `dict[str, Any]` column-map + whitelist করা বাঞ্ছনীয়। Read-only নীতি অনুযায়ী reference repo-তে পরিবর্তন করা হয়নি।

## 7. বাকি gap (upstream/owner)

| Gap | প্রভাব | প্রয়োজনীয় সমাধান |
|---|---|---|
| Key-Gen activation response-এ identity metadata নেই | Key-Gen activation পথে `reader_name/key_type/permissions/expires_at` Android-এ ফাঁকা থাকে; UI/key capability ограниণ | Upstream response-এ canonical fields যোগ করা (backward-compatible additive) |
| `reader_name` provisioning flow | Supabase preflight-এ `reader_name` না থাকলে activation fail-closed (`READER_NAME_NOT_CONFIGURED`) | Admin/Bootstrap provisioning-এ `nexora_reader_keys.reader_name` সেট করা |
| `reader_keys` vs `nexora_reader_keys` | দুই আলাদা schema; একই key দুই DB-তে নাও থাকতে পারে | Owner architecture সিদ্ধান্ত/সিঙ্ক প্ল্যান |
| `_update_key_row` helper | ভবিষ্যতের unsafe caller-এ SQL identifier injection ঝুঁকি | Upstream column allowlist (dict→column) |

## 8. Verdict

Android-এর দিক থেকে reader-key contract এখন backward-compatible, fabrication-free ও fail-closed। Canonical identity-র `reader_name` এবং activation metadata upstream/owner provisioning ছাড়া সম্পূর্ণ নয়; তাই "contract 100% reconciled" বলা হচ্ছে না।

## Phase 2 update (2026-12-19)

- Phase 2 tightened the contract further: only HTTP 404 for preflight enables the legacy 3-argument consume path; malformed preflight/inspect responses fail closed; `schema_version` and canonical project identity are mandatory; 0007 consume requires non-empty `reader_name`; entered project name must match the server project name (normalized).
- Key-Gen `/reader/activate` still omits `reader_name`, `key_type`, `permissions`, `expires_at`; Android keeps these empty and never fabricates them. Reusable keys still get metadata from `/access/authenticate` after the supported `KEY_INVALID_STATE` fallback.
- Full trace and upstream gaps: `PHASE-2-CONTRACT-AUDIT.md`.
