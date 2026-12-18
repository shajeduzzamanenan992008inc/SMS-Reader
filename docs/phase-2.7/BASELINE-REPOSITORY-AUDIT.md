# Phase 2.7 Baseline Repository Audit — NexOra-SMS-Reader

**Primary Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader.git` (`main`, baseline commit `07ff1639c0cb145c811571e4495259ae4f93f456d8bbad25096053f1a29866c1`)  
**Reference Repository (Read-Only):** `https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen.git` (`main`, commit `0be7e77ef28f0c5e230f370d5cd5456a98963e85`)  
**Package / App:** `com.omega.nexora` (`NexOra-SMS-Reader`, `versionCode = 2`, `versionName = "1.1"`)  
**Founder & Builder:** Shajeduzzaman Enan

---

## 1. Repository Architecture Inventory

- **Android Source Files:** `51` production Java classes under `app/src/main/java/com/omega/nexora/` (Java 17, AndroidX + Material Components, Room `2.7.0` with `NexoraDatabase` v3, WorkManager `2.10.0` `SyncWorker`, `minSdk 24` / `compileSdk 36` / `targetSdk 36`).
- **Unit & Robolectric Test Files:** `17` JUnit 4 + Robolectric (`sdk = 36`) test classes (`92` unit/Robolectric tests).
- **Localization:** `30` language resource directories (`values-bn`, `values-en`, `values-hi`, `values-ar`, `values-ur`, `values-es`, `values-fr`, `values-de`, `values-pt`, `values-ru`, `values-zh-rCN`, `values-zh-rTW`, `values-ja`, `values-ko`, `values-tr`, `values-in`, `values-ms`, `values-th`, `values-vi`, `values-it`, `values-nl`, `values-pl`, `values-fa`, `values-ps`, `values-ne`, `values-si`, `values-gu`, `values-mr`, `values-ta`, `values-sw`), RTL enabled (`ar`, `ur`, `fa`, `ps`), `350` canonical translatable `<string>` keys, `4` `<plurals>` blocks.
- **Database Schema & Rules:** Supabase SQL migrations `0001`–`0007` (`supabase/migrations/`) and Firebase RTDB rules (`firebase/database.rules.json` + `firebase/bootstrap-owner-project.mjs`).

---

## 2. Baseline Defects Discovered & Fixed in Phase 2.7

Prior to Phase 2.7 remediation, baseline compilation at remote HEAD `07ff1639` failed with **28 javac errors** (blocking CI Run `50318389816`):

| Defect ID | File(s) | Baseline Symptom | Phase 2.7 Fix |
|---|---|---|---|
| **BL-01** | `ReaderActivation.java` | Unresolved `CODE_SCHEMA_INVALID`, out-of-scope `nonce`/`devId` declared after `if (cfg.isNexoraPlatform())` block | Added `CODE_SCHEMA_INVALID = BackendAuthorization.CODE_SCHEMA_INVALID` and moved `nonce` / `devId` initialization before platform branch |
| **BL-02** | `HttpError.java`, `ReaderActivation.java` | `HttpError` only parsed flat `{"error":"CODE"}`; live `NexOra-Database-key-Gen` `backend/errors.py` emits nested `{"error":{"code":"...","message":"...","details":{"retry_after_seconds":N,"fields":{...}}}}`. Missing mappings for `PROJECT_NAME_MISMATCH`, `READER_NAME_NOT_CONFIGURED`, `READER_KEY_ALREADY_USED`, and 422 `validation_error` fields | Updated `HttpError.extractErrorCode()` & `extractRetryAfterSeconds()` to support both nested `errors.py` envelopes and flat fallback; updated `ReaderActivation.mapPlatformHttpError()` with field-aware 422 routing |
| **BL-03** | `MainActivity.java`, `DashboardDialogs.java`, `Sync.java`, `values/strings.xml`, 30 locale packs | `20` referenced `R.string.*` keys (`err_key_expired`, `inspect_key_type_line_fmt`, `btn_verify_reader_status`, `err_rate_limited_retry_fmt`, etc.) missing from resources (causing 23 javac errors) | Added all `20` keys to `values/strings.xml` and genuinely translated equivalents across all `30` locale `strings.xml` packs (`0` validator errors) |
| **BL-04** | `Projects.java` | `bindCredentials()` unconditionally overwrote `p.lastError` with `REAUTH_REQUIRED` on cold reload after `revokePlatformSession()`, erasing `INSTALLATION_REVOKED` | Preserved non-empty revocation/expiry `p.lastError` in `Projects.bindCredentials()` |
| **BL-05** | `DashboardDialogs.java` | `formatCanonicalIdentityBody` was `private`, preventing direct unit assertion of inspected identity fields | Made `formatCanonicalIdentityBody` package-private and expanded `Phase27UniversalReaderKeyTest` to `7` tests |

---

## 3. Reference Backend Discovery (`NexOra-Database-key-Gen`, Read-Only)

Inspected without modifying any file:
- `backend/errors.py` — Unified JSON error envelope `{"error":{"code":..., "message":..., "request_id":..., "details":...}}`.
- `backend/security/keys.py` — Key prefix registry (`KEY_PREFIXES`) and SHA-256 hashing (`hash_key`), plus multi-type verification without client-side type hardcoding.
- `backend/api/v1/reader.py` & `backend/services/project_service.py` — `POST /api/v1/reader/activate`, `POST /api/v1/reader/heartbeat`, `GET /api/v1/reader/status`.
- `backend/api/v1/universal.py` & `backend/services/universal_service.py` — `POST /api/v1/access/authenticate` supporting all `20` built-in key types + custom key types defined in `nexora_key_types`.
- `db/migrations/009_universal_key_platform.sql` — Authoritative Postgres schema for `nexora_key_types`, `nexora_keys`, `nexora_devices`, and audit logs.
