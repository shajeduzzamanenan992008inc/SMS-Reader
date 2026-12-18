# Phase 2.4 Security Audit

**Audit Standard:** Zero trust, fail-closed authentication/authorization, zero plaintext credentials or raw SMS bodies in logs/storage/network payloads, strict secret scrubbing across Supabase Pooler URIs.

---

## 1. Security Controls Verified in Source & CI Gate

| Domain | Control & Code Location | Status |
|---|---|---|
| **Credential & SMS Encryption at Rest** | `Projects.java` (`project_creds.enc`), `Store.java` (`sms_store.enc` + `SmsEntity.encryptedEnvelope`), `AndroidKeyStoreCipher` (AES-256-GCM with AAD separation) | **PASS** |
| **Zero Plaintext Backups / Cleartext HTTP** | `AndroidManifest.xml` (`android:allowBackup="false"`, `android:usesCleartextTraffic="false"`); `Api.validateEndpoint` & `SupabasePoolerConfig` reject remote HTTP and `sslmode=disable` | **PASS** |
| **Supabase Pooler Password Protection** | `SupabasePoolerConfig.parsePostgresUri` decodes password only to compute hash digest, strips credentials from `canonicalInput` & `maskedLabel()`, and `scrubSecrets(...)` redacts userinfo & query tokens before exceptions/UI | **PASS** |
| **No `service_role` or Hardcoded JWTs in APK** | Checked by `scripts/security-gate.sh` across `app/src/main/`, `firebase/`, `supabase/`, `.github/`, `.env.example` | **PASS** |
| **Zero Raw SMS Body / OTP / PIN Egress** | `SmsRedactor.isSensitiveOtpOrAuth` + `PaymentPayload.assertNoForbiddenKeys` + `scripts/lib/check-executable-sms-refs.mjs` AST check + SQL `ingest_nexora_payments_batch` rejection (`42501`) | **PASS** |
| **Zero Unredacted Logging** | `scripts/security-gate.sh` blocks all `Log.*`, `printStackTrace()`, and `System.out|err` in `app/src/main/java/` | **PASS** |
| **Fail-Closed Auth Boundaries** | `BackendAuthorization.canActivateReader`, `canConsumeSupabaseReaderKey`, `canUploadSms` fail closed without tokens/project IDs; `Api.isReaderActive(db, key)` & `sendHeartbeat(db, key, ts)` throw `SecurityException` | **PASS** |
| **SQL Privilege & Search Path Locking** | Migrations `0001`–`0005`: `FORCE ROW LEVEL SECURITY`, `REVOKE ALL ... FROM PUBLIC, anon`, `SECURITY DEFINER SET search_path = pg_catalog, public`, immutability triggers (`42501`) | **PASS** |
| **Deleted Project & Cross-Project Quarantine** | `Store.updateForOwner` / `updateBatchForOwner` / `deleteForOwner` + `Projects.isDeleted` + Room tombstones + `Sync` per-project exception isolation | **PASS** |

---

## 2. Known Security & Configuration Conditions Remaining Outside Repo Scope

1. **Release Certificate Pinning (`Brand.java` / CI Secrets)**: `Brand.CERT` defaults to `""` in repository source; production release APKs must inject the release signing certificate SHA-256 via `Brand.CERT` / CI environment before release distribution (`Brand.CODE_RELEASE_CERT_MISSING` blocks unconfigured release builds fail-closed).
2. **Release Keystore Signing (`app/build.gradle`)**: `assembleRelease` / `bundleRelease` fail closed unless `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` are supplied externally.
3. **End-User Session Provisioning**: See `BACKEND-INTEGRATION-BLOCKERS.md` — unauthenticated Supabase calls remain intentionally blocked (`ACTIVATION_CONTRACT_BLOCKED`) rather than bypassing RLS with static keys.
