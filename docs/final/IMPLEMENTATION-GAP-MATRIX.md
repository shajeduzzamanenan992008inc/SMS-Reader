# IMPLEMENTATION-GAP-MATRIX.md

তারিখ: 2026-12-19  
Status legend: **FIXED** = এই ফেজে কোড/টেস্ট পরিবর্তন ও যাচাই; **VERIFIED** = আগে থেকেই ঠিক, এখন প্রমাণসহ যাচাই; **OWNER** = শুধু repo owner/বাহ্যিক ব্যবস্থার মাধ্যমে সমাধানযোগ্য; **UPSTREAM** = read-only reference repo-তে পরিবর্তন প্রয়োজন (এই repo-তে করা যাবে না)।

| # | ক্ষেত্র | আবিষ্কৃত gap / ঝুঁকি | অবস্থা | প্রমাণ / ব্যবস্থা |
|---:|---|---|---|---|
| 1 | Windows signing verifier test | Node 26 Windows-এ `.bat` সরাসরি `spawnSync` করলে `EINVAL`; 17টি signing test চলে না | **FIXED** | `scripts/test-verify-release-signing.mjs`-এ batch tool `cmd.exe /d /s /c` দিয়ে চালানো; এখন `17/17 pass` |
| 2 | Reader activation metadata | `/api/v1/reader/activate` মেটাডেটা না দিলে কোড `keyTypeId="reader"`, `keyTypeName="Reader Key"`, `keyPermissions="read,device_access"` বানিয়ে নিত | **FIXED** | `ReaderActivation.java` থেকে fabrication বাদ; সার্ভার না দিলে ফাঁকা থাকে। `FinalRegressionTest.readerActivateWithoutServerMetadataDoesNotFabricateCapabilities` |
| 3 | Supabase schema version | Consume RPC-তে `schema_version` না থাকলে কোড 6 ধরে নিত ও project `VERIFIED` হয়ে যেত | **FIXED** | ডিফল্ট `0`; পরবর্তী `inspect_and_init_nexora_schema` যাচাই পর্যন্ত UNVERIFIED। `FinalRegressionTest.supabaseConsumeWithoutSchemaVersionDoesNotAssumeVersion6` |
| 4 | Migration 007 backward compatibility | Pre-0007 Supabase-এ 3-arg `consume_nexora_reader_key` থাকে; Android সবসময় 4th argument পাঠালে 006 deployment-এ activation ভাঙত | **FIXED** | `preflight.supported` সফল হলেই `p_expected_project_name` পাঠানো হয়। `ReaderActivation.java` |
| 5 | Supabase 401 handling | Refresh-এর পরও 401 এলে project `RETRY_REQUIRED`-এ থেকে যেত, `REAUTH_REQUIRED` হতো না | **FIXED** | `Projects.requireSupabaseReauth()` + `Sync`-এ `HttpError 401` হ্যান্ডলার; `FinalRegressionTest.supabaseAuthoritative401MarksReauthAndBlocksFurtherSync` |
| 6 | Room schema version documentation | কিছু আগের ডক ও Phase 2.8 রিপোর্টে "Room v3" লেখা; প্রকৃত কোড/স্কিমা v2 | **FIXED (doc)** | `NexoraDatabase.java:18 version = 2`, schema JSON 1 ও 2 বিদ্যমান। এই রিপোর্টে সংশোধিত |
| 7 | Payment-only SMS | bKash/Nagad/Rocket ছাড়া অন্যদের SMS reject; OTP/PIN/auth/promo/failed reject | **VERIFIED** | `SmsParser`, `SmsRedactor`, `SmsScopePolicy`; `SmsParserAndPayloadTest`, `SmsParserLocalizationTest` |
| 8 | Project isolation & ownership | এক project-ই owner; ambiguous/unassigned upload নয়; cross-project mutation exception | **VERIFIED** | `ProjectRouter`, `Store.updateForOwner`, `PaymentPayload`; `OwnershipAndIsolationTest`, `Phase24` |
| 9 | Keystore AES-256-GCM | Credentials ও SMS vault এবং Room row encryption | **VERIFIED** | `AndroidKeyStoreCipher`, `Projects`, `Store`; `EncryptedStorageAndCredentialsRobolectricTest` |
| 10 | Release certificate pin | `Brand.CERT` ফাঁকা; signed release build-এ sync/UI `RELEASE_CERTIFICATE_NOT_CONFIGURED` দিয়ে fail-closed করবে | **OWNER** | `Brand.java: CERT = ""`; owner-এর upload certificate SHA-256 প্রয়োজন |
| 11 | Release signing secrets | `ANDROID_UPLOAD_KEYSTORE_BASE64`, `ANDROID_UPLOAD_STORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS`, `ANDROID_UPLOAD_KEY_PASSWORD` অনুপস্থিত | **OWNER** | `.github/workflows/android-release.yml` প্রথম ধাপে fail হয় |
| 12 | Reference repo dynamic SQL | `universal_service.py:2730`-এ `f"UPDATE reader_keys SET {sql} WHERE id = %s"` | **UPSTREAM** | inspect করা দুই caller (`:2788 activate_key`, `:3169 update_key`) hardcoded literal fragment দেয়; user-controlled identifier নেই। তবু helper-এর ভেতরে allowlist থাকা উচিত—read-only repo-তে পরিবর্তন করা হয়নি |
| 13 | Reference activation response | `POST /api/v1/reader/activate` শুধু `status, project_id, project_name, installation_id, device_credential, activated_at` দেয়; `reader_id`, `reader_name`, `key_type`, `permissions`, `expires_at` দেয় না | **UPSTREAM** | `backend/services/project_service.py:2140-2147`; Android backward-compatible (reader_name fabrication করে না) |
| 14 | Canonical `reader_name` provisioning | Supabase `nexora_reader_keys.reader_name` nullable; reference Key-Gen `reader_keys`-এ এই কলাম নেই; admin provisioning flow-এ reader_name লেখা যায় না | **UPSTREAM + OWNER** | migration 007 `READER_NAME_NOT_CONFIGURED` দিয়ে fail-closed করে; owner/admin key provisioning-এ `reader_name` সেট করা বাধ্যতামূলক |
| 15 | Table naming divergence | Key-Gen-এর `reader_keys` ও Supabase-এর `nexora_reader_keys` আলাদা; Key-Gen repo-তে `nexora_reader_keys` migration নেই | **UPSTREAM** | `docs/phase-3.1.3/REPOSITORY-AND-MIGRATION-BASELINE.md`; এই repo-র migration শুধু Supabase path-এর জন্য |
| 16 | Live backend acceptance | আসল Supabase/Key-Gen/Firebase credential দিয়ে E2E চালানো হয়নি | **OWNER** | `FINAL-OWNER-ACTION-CHECKLIST.md` |
| 17 | Physical device QA | Dual SIM, SIM switch, unknown SIM, reboot, Doze, network loss পুনরুদ্ধার আসল ফোনে যাচাই হয়নি | **OWNER** | একই checklist |
| 18 | Remote CI/git baseline | workspace-এ `.git` নেই; HEAD/branch/remote যাচাই অসম্ভব; GitHub Actions-এর বর্তমান ফলাফল স্থানীয়ভাবে নিশ্চিত করা যায় না | **OWNER** | `BASELINE-VERIFICATION.md` |
| 19 | Firebase emulator local run | `firebase-tools` ও লাইভ emulator এই মেশিনে চালানো হয়নি | **OWNER / CI** | static `validate-firebase-rules.mjs` পাস; `run-firebase-emulator-ci.sh` CI-তে চলে |
| 20 | Supabase migration local run | ৭টি migration আসল PostgreSQL (PGlite 19.0)-এ প্রয়োগ, RLS/key/preflight/batch assertion পাস | **VERIFIED** | `node scripts/test-supabase-pglite.mjs` → `ALL REAL POSTGRESQL ... ASSERTIONS PASSED` |

## সারসংক্ষেপ

- Repository-local ও এই মেশিনে যাচাইযোগ্য কোড ত্রুটি: **6টি** (FIXED) + বাকি দাবিগুলো VERIFIED।
- বাকি blockers সব **OWNER** বা **UPSTREAM**; এগুলো মিথ্যা ১০০% দাবি না করে আলাদা করা হয়েছে।

## Phase 2 update (2026-12-19)

| Item | Phase 1 | Phase 2 |
|---|---|---|
| Supabase 401 stop + reauth resume | 401 stop yes; resume broken | Fixed; tested |
| 403 not auth expiry / no retry loop | Missing | Fixed; tested |
| 429 Retry-After | Displayed only | Deadline enforced; tested |
| 5xx controlled backoff | Existing retry | Verified; tested |
| Missing `schema_version` fail closed | Failed open (assumed 0/6) | Fixed; tested both 0006 and 0007 paths |
| Missing identity on schema verify | Failed open | Fixed; tested |
| Malformed preflight/inspect | Could degrade to legacy | Fixed fail-closed; tested |
| Project-name mismatch on activation | Not consistently enforced | Fixed; tested (unit + PGlite) |
| Metadata fabrication | Fixed in Phase 1 | Kept strict; no new fabrication |
| SQL injection boundary tests | None | Added; pass |
| Key-Gen `_update_key_row` allowlist | Open | Open (upstream, read-only) |
| Live backend / signing / device QA | Open | Open (owner) |
