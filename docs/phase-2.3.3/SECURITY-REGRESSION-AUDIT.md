# Security & Business-Logic Non-Regression Audit (Phase 2.3.3)

**Gate Command:** `bash scripts/security-gate.sh --skip-git` (Exit Code: **0**)  
**Policy Test Suites:** `scripts/test-security-gate.mjs` (**19/19 passed**), `scripts/validate-firebase-rules.mjs` (**18+ checks passed**), `scripts/validate-supabase-migrations.mjs` (**14 tests passed**), `scripts/test-verify-release-signing.mjs` (**17/17 passed**).

---

## 1. Security Boundary Verification

| Invariant / Boundary | Verified Status | Evidence |
|---|---|---|
| **Sensitive Core Files Unchanged** | **PASS** | `AndroidManifest.xml`, `Sync.java`, `Api.java`, `PaymentPayload.java`, `BackendAuthorization.java`, `Project.java`, `Projects.java`, `Store.java`, `SmsParser.java`, `SmsReceiver.java`, `ProjectRouter.java`, `Brand.java`, `BrandFooterView.java`, `AndroidKeyStoreCipher.java`, and `firebase/database.rules.json` remain untouched in Phase 2.3.3. |
| **SMS Intake Privacy & Credit-Only Parsing** | **PASS** | `SmsParser` rejects OTP/PIN/auth/login/debit/failed/reversed/promo SMS; `PaymentPayload` prohibits `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`. `security-gate.sh` confirms `READ_SMS` is confined to `MainActivity` & `SmsInbox`. |
| **Encrypted Local Storage (`AES-256-GCM`)** | **PASS** | `Store` (`sms_store.enc`) and `Projects` (`project_creds.enc`) use `AndroidKeyStoreCipher` AES-256-GCM with atomic temp write + read-back verification (`EncryptedStorageAndCredentialsRobolectricTest`: 7/7 passed). |
| **Zero Logging / Secret Leaks** | **PASS** | Zero `Log.*`, `printStackTrace()`, `System.out`, or hardcoded keys in `app/src/main/java/com/omega/nexora/*.java` (`security-gate.sh` + APK verifier clean). |
| **Fail-Closed Ownership & Sync Gates** | **PASS** | `OwnershipAndIsolationTest` (7/7), `SyncAuthorizationAndHttpSentinelTest` (3/3), and `ReaderActivationAndDialogTest` (6/6) enforce `ASSIGNED`-only queue entry and block missing/unverified project auth (`ACTIVATION_CONTRACT_BLOCKED`, `SYNC_AUTHORIZATION_BLOCKED`). |
| **Release Identity Pinning** | **PRESERVED FAIL-CLOSED** | `Brand.CERT` remains `""` (`RELEASE_CERTIFICATE_NOT_CONFIGURED` / `NX-CFG-001` on unsigned/unpinned release builds); `BrandPolicyTest` (5/5 passed). |

---

## 2. Production Contract & Signing Blockers Preserved (Honest Disclosure)

Phase 2.3.3 confirms **no security bypasses were introduced**. The following pre-existing production integration blockers remain intentionally active until owner provisioning:
1. **`Brand.CERT` is unconfigured (`""`)** -> release builds enforce `NX-CFG-001` (`RELEASE_CERTIFICATE_NOT_CONFIGURED`).
2. **3-Field Project Dialog vs Scoped Backend Auth Contract** -> `MainActivity.showProjectDialog` passes empty `backendProjectId`/`authToken` on new project addition, so `ReaderActivation` & `Sync` fail closed (`ACTIVATION_CONTRACT_BLOCKED` / `SYNC_AUTHORIZATION_BLOCKED`) until paired with authenticated project token provisioning (`firebase/database.rules.json` intentionally blocks unauthenticated root `/readers`).
3. **Upload Keystore Secrets Required for CI Release Signing** -> `.github/workflows/android-release.yml` fails closed unless `ANDROID_UPLOAD_KEYSTORE_BASE64`, `ANDROID_UPLOAD_STORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS`, and `ANDROID_UPLOAD_KEY_PASSWORD` are set.
