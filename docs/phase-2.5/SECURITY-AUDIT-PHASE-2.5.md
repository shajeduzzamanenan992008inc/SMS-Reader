# Phase 2.5 Security Audit — NexOra-SMS-Reader

**Audit Baseline:** Zero-trust authentication, AES-256-GCM encryption at rest, strict `PAYMENT_ONLY` redaction/exclusion, fail-closed RPC & RLS boundaries, and static security-gate enforcement (`scripts/security-gate.sh`).

---

## 1. Phase 2.5 Security Controls & Verification Matrix

| Security Domain | Mechanism & Code / SQL Location | Verification Evidence | Status |
|---|---|---|---|
| **Encrypted Cloud Auth Session Vault** | `SupabaseAuthManager.java` persists Supabase Auth URL, publishable `apikey`, `access_token`, `refresh_token`, `userId`, and `email` in Android Keystore AES-256-GCM (`nexora_auth_session.enc`, AAD `nexora:auth_session:v1`). `clearSession()` / `signOut()` wipes memory cache and deletes vault files. | Verified on disk in `Phase25GapClosureTest.supabaseAuthEncryptedSessionSignInRefreshRetryAndSignOut`: `nexora_auth_session.enc` contains zero plaintext email, JWT, refresh token, password, or publishable key. | **PASS** |
| **No Hardcoded `service_role`, JWTs, or DB Passwords** | Publishable `apikey` and user credentials are entered dynamically at runtime by the user inside `DashboardDialogs.showSupabaseAuthDialog`. Zero embedded JWTs (`eyJ...`), zero `service_role`, and zero DB URIs exist in `app/src/main/java/`. | Verified by `scripts/security-gate.sh` and `scripts/test-security-gate.mjs` (`19/19`). | **PASS** |
| **Single `401` Refresh-Token Retry Without Loops** | `Api.postSupabaseRpcInternal` intercepts `HTTP 401` at most once (`allowRefreshRetry = true -> false`), executes `SupabaseAuthManager.refreshSession(ctx)`, rotates persisted project bearer tokens via `Projects.refreshSupabaseBearerToken`, and throws sanitized `HttpError` if retry fails. | Verified in `Phase25GapClosureTest` (exactly `2` RPC attempts upon initial `401` followed by `Bearer access-jwt-2`). | **PASS** |
| **Fail-Closed Preflight & Non-Disclosure** | `preflight_nexora_reader_key` in Migration `0007` (`SECURITY DEFINER`, `SET search_path = pg_catalog, public`, `REVOKE ALL ... FROM PUBLIC, anon`, `GRANT EXECUTE ... TO authenticated`) verifies `auth.uid()` membership before inspecting project/key state and enforces normalized `project_name` match and non-empty `reader_name` before returning `ok = true`. | Verified in `test-supabase-pglite.mjs` (non-members blocked, mismatched name returns `PROJECT_NAME_MISMATCH` without consuming key, missing `reader_name` returns `READER_NAME_NOT_CONFIGURED`) & `Phase25GapClosureTest`. | **PASS** |
| **Deep Schema & Canonical Identity Gating** | `inspect_and_init_nexora_schema` (`schema_version = 7`) checks tables, columns, column types, `NOT NULL` constraints, named constraints, and named indexes. `Sync.verifySchemaAndIdentityNow` rejects schema errors (`SCHEMA_VALIDATION_FAILED`) and `project_id`/`project_name`/`reader_id`/`reader_name` drift (`IDENTITY_MISMATCH`). `BackendAuthorization.canUploadSms` strictly blocks sync whenever `hasCanonicalIdentityMismatch()` is true, while `canVerifyOrManageSupabaseProject` permits read-only re-inspection & rename recovery. | Verified in `Phase25GapClosureTest.deepSchemaDiagnosticsAndIdentityMismatchBlockSync` and `test-supabase-pglite.mjs`. | **PASS** |
| **No Raw SMS Body / OTP / PIN Egress or Logging** | `SmsRedactor.isSensitiveOtpOrAuth`, `PaymentPayload.assertNoForbiddenKeys`, SQL `ingest_nexora_payments_batch`, and `scripts/lib/check-executable-sms-refs.mjs` prevent raw SMS bodies, OTPs, PINs, or `Log.*`/`System.out`/`printStackTrace` calls from appearing in source or payloads. | Verified by `scripts/security-gate.sh`, `Phase24LifecycleAndSyncTest`, and `SyncAuthorizationAndHttpSentinelTest`. | **PASS** |
| **AndroidManifest Permissions & Cleartext Policy** | `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`; only justified permissions in allowlist (`INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_SMS`, `READ_SMS`, `READ_PHONE_STATE`, `POST_NOTIFICATIONS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`, `BROADCAST_SMS`). | Verified by `scripts/security-gate.sh`. | **PASS** |

---

## 2. Residual External Security Dependencies (Outside Container Scope)

1. **`Brand.CERT` Release Pinning (`app/.../Brand.java`):** `CERT` remains `""` in checked-in source; release builds intentionally fail closed (`RELEASE_CERTIFICATE_NOT_CONFIGURED`) until the owner sets the production release signer SHA-256 fingerprint.
2. **Release Keystore Secrets (`app/build.gradle`):** Production release signing requires `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` supplied externally via CI secrets.
3. **Live Cloud Deployment:** Migration `0007` and `NexOra-Database-key-Gen` backend deployment must be applied on the owner's live Supabase instance prior to live device sync.
