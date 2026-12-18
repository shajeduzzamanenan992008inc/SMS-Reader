# Project & Reader Identity Verification Report — Phase 2.7

**Relevant Classes:** `Project.java`, `Projects.java`, `BackendAuthorization.java`, `Sync.java`, `DashboardDialogs.java`, `IdentityMigrationTest.java`

---

## 1. Canonical Identity Fields Preserved End-to-End

Every `Project` persists non-secret identity metadata in `SharedPreferences` (`projects_meta_v2`) and sensitive credentials/tokens strictly in Android Keystore-backed AES-256-GCM encrypted `project_creds.enc`:

- **`backendProjectId`** (`project_id`): Immutable server project UUID/ID (`^[A-Za-z0-9_-]{3,64}$`).
- **`canonicalProjectName`** (`project_name`): Exact server-returned project name checked against user-entered project name during activation (`PROJECT_NAME_MISMATCH` aborts before consumption).
- **`readerId`** (`reader_id`), **`readerName`** (`reader_name`, nullable — never fabricated if omitted by Key-Gen backend), **`readerKeyId`** (`reader_key_id`), **`keyTypeId`** (`key_type`), **`keyTypeName`** (`key_type_name`), **`keyPermissions`** (`permissions`), **`keyExpiresAt`** (`expires_at`), **`installationId`** (`installation_id`).
- **`schemaVersion`** & **`schemaCheckStatus`** (`VERIFIED` / `MISMATCH` / `FAILED`) + `lastValidatedAt`.

---

## 2. Fail-Closed Identity & Inspection Verification

- **`DashboardDialogs.formatCanonicalIdentityBody()`:** Displays canonical `project_id`, `project_name`, `reader_id`, `reader_name` (or explicit `reader_name_gap` notice when omitted by Key-Gen), `reader_key_id`, `key_type` / `key_type_name`, `installation_id`, `permissions`, `expires_at`, and schema status.
- **UI Action:** Exposes `Validate Schema` (for Supabase-backed projects) or `Verify Reader Status` (`GET /api/v1/reader/status` for Key-Gen platform projects).
- **Tamper & Mismatch Detection:** `Sync.verifySchemaAndIdentityNow()`, `Sync.verifyPlatformStatusNow()`, and `Sync.syncAuthorizedProject()` compare returned `project_id` against `p.backendProjectId`; any mismatch sets `IDENTITY_MISMATCH`, halts uploads, and triggers fail-closed lockout.
- **Verified By:** `IdentityMigrationTest` (`6/6` passed), `Phase25GapClosureTest` (`4/4` passed), and `Phase27UniversalReaderKeyTest` (`7/7` passed).
