# Payment SMS Security Report — Strict `PAYMENT_ONLY` & Privacy Architecture

**Relevant Classes:** `SmsParser.java`, `SmsRedactor.java`, `SmsScopePolicy.java`, `PaymentPayload.java`, `Store.java`, `AndroidKeyStoreCipher.java`, `scripts/security-gate.sh`

---

## 1. Strict `PAYMENT_ONLY` Intake & Non-Payment Filtering

- **Provider Allowlist:** `SmsParser` only parses verified **bKash**, **Nagad**, and **Rocket/DBBL** sender patterns; unsupported senders never enter financial parsing.
- **Sensitive Content Rejection (`SmsRedactor` & `SmsParser`):** Messages containing OTPs, PINs, passwords, verification/login codes, debit failures, reversals, or promotions are strictly rejected before storage/egress.
- **Default Scope (`SmsScopePolicy`):** `PAYMENT_ONLY` is enforced by default; enabling `ALL_ELIGIBLE_SMS` requires explicit user consent dialog confirmation and retains strict OTP/PIN redaction guards so sensitive messages never leave the device.
- **System SMS Inbox Integrity:** NexOra NEVER auto-deletes or mutates Android system SMS Inbox entries.

---

## 2. Outbound Payload Allowlist (`PaymentPayload.java`)

- Outbound JSON builds strictly whitelisted structured payment fields (`trx`, `amount`, `provider`, `direction`, `transactionType`, `sender`, `receiver`, `account`, `balance`, `transactionAt`, `simSlot`, `projectId`, `integritySeal`).
- Raw SMS body, OTP, PIN, and free-form message keys are statically forbidden and asserted by both `PaymentPayload` validation and `Phase27UniversalReaderKeyTest` (`SECRET_CANARY_HYB` negative test), `SmsParserAndPayloadTest`, and `scripts/security-gate.sh`.

---

## 3. At-Rest Cryptography & Static Security Gate

- **At-Rest Encryption:** Local SMS history (`sms_store.enc` + `NexoraDatabase`) and project credentials (`project_creds.enc`) use separate Android Keystore-backed AES-256-GCM vaults; tampering fails closed (`Store.isIntegrityFailed()`).
- **Manifest & Storage Hygiene:** `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, least-privilege SMS/telephony permissions (`SEND_SMS` / `READ_EXTERNAL_STORAGE` prohibited).
- **Automated Enforcement:** `bash scripts/security-gate.sh --skip-git` passed and `node --test scripts/test-security-gate.mjs` passed `19/19` regression assertions.
