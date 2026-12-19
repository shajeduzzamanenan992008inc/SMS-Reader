# PHASE-2-CONTRACT-AUDIT.md

তারিখ: 2026-12-19  
Scope: Phase 2 Reader Key authoritative contract reconciliation (Android repo `D:\FTP\SMS-Reader` + read-only reference repo `NexOra-Database-key-Gen`).

## 1. Phase 1 baseline verification

| যাচাই | ফলাফল | প্রমাণ |
|---|---|---|
| Git diff | `.git` নেই → `git status` ব্যর্থ; mtime-ভিত্তিক পরিবর্তিত ফাইল শনাক্ত | `Projects.java`, `Sync.java`, `ReaderActivation.java`, `scripts/test-verify-release-signing.mjs`, `FinalRegressionTest.java` |
| 12টি Phase 1 doc | সব موجود | `docs/final/` 12 ফাইল |
| Phase 1 regression tests | ৩টি test বাস্তব defect যাচাই করে (fabrication, schema_version, 401 reauth) | `FinalRegressionTest.java` |
| Phase 1 test baseline | 19 suites, 101 tests pass (Phase 1 রিপোর্ট) | পুনঃrun Phase 2-এ (নিচের regression report) |

Phase 1-এর তিনটি regression test-এর মধ্যে `schema_version` test-এর প্রত্যাশা Phase 2-এ কঠোর করা হয়েছে: missing `schema_version` আর "activated + version 0" নয়, বরং fail-closed `SCHEMA_VALIDATION_FAILED` (দেখুন §4)।

## 2. Reference repository (read-only)

- URL: `https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen.git`
- Inspected HEAD: `6d0592eaccd08d38e348d4cdaec1260b5ea14e35` (`Add files via upload`)
- `SMS-Reader` remote HEAD (`git ls-remote`): `7e8ce903196a9d78eb5a004bbffa672789c827386761f6844a655c276b02bdc3` — এটি 64-hex (SHA-256 দৈর্ঘ্য); প্রকৃত Git SHA নয়, তাই baseline যাচাই সীমিত।
- Reference repo-তে কোনো modification/commit/push করা হয়নি।

## 3. Complete lifecycle trace (with file:line)

| Lifecycle step | Authoritative implementation |
|---|---|
| Key generation (project) | `backend/services/project_service.py:438 generate_project_key`, `:596 generate_key_for_project` |
| Key generation (universal) | `backend/services/universal_service.py:2338 generate_keys` |
| Project association | `db/migrations/005_nexora_projects.sql:61-88` `reader_keys.project_id FK`; `009_universal_key_platform.sql:205-260` extends `reader_keys` with `key_type_id`, `permissions`, `max_usage`, status check |
| Reader identity / name | `db/migrations/004_sms_reader_keys.sql:40` `sms_reader_keys.reader_name` (different table); `reader_keys` table has NO `reader_name` column (`grep reader_name db/migrations` finds only `004` on `sms_reader_keys`) |
| One-time reader key activation | `backend/api/v1/reader.py:40` → `project_service.py:1850 activate_reader`; row lock `FOR UPDATE`, status `used` at `:2062-2069`; response `:2137-2145` |
| Reusable/universal key authentication | `backend/api/v1/universal.py:1270` → `universal_service.py:3325 authenticate_key`; returns `key.type`, `type_name`, `permissions`, `expires_at` (`:3503-3515`) |
| Heartbeat | `backend/api/v1/reader.py:84` → `project_service.py:2182 record_heartbeat` |
| Status | `backend/api/v1/reader.py:92` → `project_service.py:2147 verify_reader_credential`; response only `status/project_id/project_name/installation_id` (`reader.py:95-103`) |
| Revocation (key) | `backend/api/v1/projects.py:298`; `universal_service.py:2886 revoke_key`; reader key check `project_service.py:2014-2021` (status revoked → 410 `KEY_REVOKED`) |
| Revocation (installation/device) | `backend/api/v1/installations.py:44`; `universal_service.py:3236 revoke_device`; `verify_reader_credential` checks `installation_status`/`device_tokens.is_active` (`project_service.py:2165-2180`) |
| Expiration | `universal_service.py:406 _resolve_expiration`; `authenticate_key` expiry check at `:3379-3384`; `activate_reader` expiry handling `project_service.py:2024-2033`; `purge_expired_keys` `project_service.py:1358`, `_expire_overdue_reader_keys` `:1415` |
| Project deletion cleanup | `project_service.py` / `universal_service.py` project deletion routines; reader keys are FK-bound to projects (`reader_keys.project_id REFERENCES nexora_projects(id)`) |
| Reusable device keys | `reader_keys.status IN ('generated','active',...)` (`009:226-229`); `/reader/activate` accepts only `generated` reader keys (`project_service.py:2011-2037`); reusable active keys get 400 `KEY_INVALID_STATE`, which Android handles by falling through to `/api/v1/access/authenticate` |

## 4. Contract discrepancies and resolution

| Discrepancy | Upstream reality | Android handling (Phase 2) | Status |
|---|---|---|---|
| `reader_name` missing from activation response | `/reader/activate` response `project_service.py:2137-2145` has only `status, project_id, project_name, installation_id, device_credential, activated_at`; `reader_keys` has no `reader_name` column; `/reader/status` omits it | Supabase 0007 path: preflight/consume require non-empty `reader_name` and fail closed. Key-Gen `/reader/activate` path: `readerName` stays `""` (never fabricated). No upstream API can supply it for one-time reader keys. | **Upstream gap (open)** |
| `key_type` metadata missing | `/reader/activate` omits it; `/access/authenticate` returns `key.type`/`type_name` only for active/generated keys (`universal_service.py:3385-3388`); post-activation one-time key is `used` → not authenticatable | Key-Gen activate: fields stay empty, permission check only on returned non-empty list; reusable key path (`KEY_INVALID_STATE` 400 fallback) uses `/access/authenticate` and gets authoritative metadata | **Upstream gap for one-time keys; reusable path supported** |
| `permissions` missing | same as above | `keyPermissions=""`; no prefix inference; platform sync checks permission only when present (`Project.hasKeyPermission`) | **Upstream gap** |
| `expires_at` missing | same as above | `keyExpiresAt=""`; no fabricated expiry. Supabase path gets `schema_version`/identity but consume response has no `expires_at`; expiry enforced server-side (`KEY_EXPIRED`) | **Upstream gap (client-advisory field only)** |
| `reader_keys` vs `nexora_reader_keys` | Key-Gen `db/migrations/005_nexora_projects.sql:61` table `reader_keys` in its own metadata DB; Supabase migrations `.../0005-0007` create `nexora_reader_keys` in the reader project DB | Both paths audited separately; Android supports both (`/api/v1/reader/activate` and Supabase RPC) with no cross-assumption; no sync between tables | **Architecture blocker (owner/upstream decision)** |

### Backward-compatible adapter where supported by real upstream behavior

1. **Reusable keys**: `/reader/activate` returns `400 KEY_INVALID_STATE` for an `active` key → Android calls `POST /api/v1/access/authenticate` and consumes authoritative `key.type/type_name/permissions/expires_at` (already implemented, `ReaderActivation.activateViaNexoraPlatform` + `authenticateUniversalKeyForProjectActivation`).
2. **Legacy Supabase 0006**: 007's `preflight_nexora_reader_key` exists only after migration 0007. A real 0006 PostgREST returns **404** for that RPC. Android treats only HTTP 404 as "preflight capability absent" and uses the 3-argument `consume_nexora_reader_key` (006 signature `supabase/migrations/202612180006...sql:171`). The consume response still contains canonical `project_id/project_name/reader_id/reader_name/reader_key_id/activation_status/key_status/schema_version` (006 lines 176-190). Android validates all of them client-side and requires `schema_version >= 6`.
3. **0007 deployments**: preflight ok response must contain explicit boolean `ok: true`, `project_id`, `project_name`, non-empty `reader_name`, and `schema_version >= 7`. Then `inspect_and_init_nexora_schema` must return `ok: true`, `schema_version >= 7`, and identity with matching `project_id`/`project_name` before the 4-arg consume is called. After consume, `reader_name` must be non-empty and the returned `project_name` must match the entered project name (normalized lower + collapsed whitespace, matching SQL `normalize_nexora_identity_text`).

## 5. New Phase 2 contract fixes (files changed)

- `app/src/main/java/com/omega/nexora/ReaderActivation.java`
  - Added `normalizeProjectName` (line 49) and `projectNamesMatch` (line 54).
  - `preflightSupabaseKey` (line 1046): malformed responses/JSON errors now fail closed with `INVALID_PREFLIGHT_RESPONSE` (`invalidPreflight`, line 1165) instead of being treated as legacy; only HTTP 404 maps to legacy 3-arg capability; `ok` must be an explicit boolean; `ok:true` requires project identity + `reader_name` + `schema_version >= 7`; project-name mismatch blocks before consume.
  - `inspectAndInitSchemaBeforeConsume` (line 1176): requires explicit `ok:true`, `schema_version >= 7`, identity object with matching `project_id`/`project_name`; non-JSON/404 on a 0007 deployment fails closed (`schemaContractFailure`, line 1236).
  - `activateViaSupabaseRpc` (line 1242): requires `project_id`, `project_name`, `activation_status`, `key_status`; validates returned `project_name` against entered name; requires explicit `schema_version >= 6` (or `>= 7` on 0007 path); 0007 path rejects empty `reader_name`; records local consumed marker but keeps recovery nonce until validation succeeds.
  - `activateViaNexoraPlatform`: requires non-empty `project_name` and validates it against the entered project name; metadata remains non-fabricated.
  - `authenticateUniversalKeyForProjectActivation`: requires non-empty server `project.name` and normalized match.
- `app/src/test/java/com/omega/nexora/FinalRegressionTest.java`: added contract regression tests (malformed preflight, project mismatch, missing reader_name, missing schema_version preflight/consume/legacy, 3-arg legacy compatibility, consume mismatch).
- Existing test mock fixtures updated to real 0006/0007 response shapes (not assertions weakened): `Phase24LifecycleAndSyncTest.java`, `ProductionUpgradeVerificationTest.java` (explicit preflight 404 for legacy 0006 simulation), `Phase28ProductionCertificationTest.java`.

## 6. Remaining upstream contract gaps

1. Key-Gen `/reader/activate` response lacks `reader_id`, `reader_name`, `key_type`, `permissions`, `expires_at` (`project_service.py:2137-2145`); `reader_keys` has no `reader_name` column.
2. `_update_key_row` lacks an internal allowlist (see `PHASE-2-SQL-SECURITY-AUDIT.md`).
3. `reader_keys` (Key-Gen DB) and `nexora_reader_keys` (Supabase DB) are distinct with no synchronization contract.
4. Key-Gen `/reader/status` and `/reader/heartbeat` responses also omit reader/key metadata (`reader.py:95-103`, `project_service.py:2182+`).

এই gaps মেরামত করতে read-only reference repo পরিবর্তন করা প্রয়োজন; এই অ্যাপ repository-তে সেগুলো পরিবর্তন করা হয়নি।
