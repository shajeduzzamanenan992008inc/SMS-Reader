# Security Final Audit — NexOra-SMS-Reader

---

## 1. Automated Security Gate Verification
- **`bash scripts/security-gate.sh --skip-git`**: Exit `0` (`SECURITY GATE PASSED`).
  - Zero forbidden raw SMS fields (`body`, `rawBody`, `smsBody`, `otp`, `pin`, `password`) in outbound `Api` / `PaymentPayload` upload builders.
  - Zero `Log.*`, `System.out`, `printStackTrace` calls leaking SMS content or credentials in production Java sources.
  - Zero hardcoded `service_role`, PEM private keys, or live secrets in source or Gradle config.
  - Zero prohibited dangerous permissions (`SEND_SMS`, `READ_EXTERNAL_STORAGE`); `READ_SMS` strictly isolated to `SmsInbox.java`.
  - Plaintext `SharedPreferences` contains zero `deviceCredential`, `authToken`, `keyPlatformUrl`, `dbUrl`, or `key` fields (audited by `Phase27` & `Phase28` assertions).
- **`node --test scripts/test-security-gate.mjs`**: `19 / 19` synthetic regression checks PASSED.

---

## 2. Cryptographic & Keystore Boundary
- **Credential Vault (`project_creds.enc`)**: Protected by `AndroidKeyStoreCipher` AES-256-GCM with AAD `nexora:project_creds:v1`, atomic `.tmp` write + FD sync + read-back verification (`Projects.java`).
- **SMS Store (`sms_store.enc`) & Room DB**: Protected via `AndroidKeyStoreCipher` + atomic tamper fail-closed handling (`Store.isIntegrityFailed()`).
- **Release Tamper Pin (`Brand.java`)**: `Brand.CERT` intentionally remains empty `""` (`RELEASE_CERTIFICATE_NOT_CONFIGURED`) on unsigned/debug source so a release build NEVER accidentally ships with a debug certificate pin; release builds require owner upload SHA-256 pin (`OWNER-ACTION-CHECKLIST.md`).
