# Payment-Only Security Certification — NexOra-SMS-Reader

---

## 1. Strict `PAYMENT_ONLY` Intake Pipeline

All SMS messages entering via `SmsReceiver` (`SMS_RECEIVED`) or `SmsInbox` (`READ_SMS` safety-net scan) pass through `Sync.ingest()`:

1. **Sensitivity Fail-Closed Gate (`SmsRedactor.isSensitiveOtpOrAuth`)**:
   - Rejects OTP, PIN, verification codes, 2FA/TOTP, login alerts, reset passwords, and authentication messages immediately before classification or persistence.
2. **Sender Allowlist (`SmsParser.provider`)**:
   - Only recognized **bKash**, **Nagad**, and **Rocket/DBBL** sender addresses are eligible; unknown senders return `null` and are dropped without touching local storage.
3. **Credit Classification (`SmsParser.parse` & `SmsParser.isValidForQueue`)**:
   - Normalizes Bangla numerals (`০-৯` -> `0-9`) and Unicode.
   - Rejects failed, reversed, cancelled, expired, promotional/offer, and non-payment SMS.
   - Accepts validated payment transactions with valid alphanumeric `TrxID` (`isValidTrxId`) and strictly positive finite amount (`0 < amount <= 100,000,000`).
4. **Outbound Sanitization (`PaymentPayload.buildProjectScoped` & `assertNoForbiddenKeys`)**:
   - Outbound JSON uploads permit ONLY safe structured financial metadata (`projectId`, `trx`, `method`, `amount`, `sender`, `transactionType`, `direction`, `currency`, `simSlot`, `time`, `idempotencyKey`, `integritySeal`, `category`, `readerId`, `sourceDeviceId`).
   - Any attempt to include `body`, `rawBody`, `smsBody`, `message`, `rawSms`, `otp`, `pin`, `password`, or `authCode` throws `SecurityException`.

---

## 2. Verified Post-Sync 8-Point Raw Payload Cleanup
- `Store.applyVerifiedLocalCleanup()` delegates cleanup strictly AFTER confirmed remote acknowledgment (`SYNC_UPLOADED`/`SYNC_USED`) to `LocalCleanupManager`.
- Wipes `sms.body = ""` across Room SQLite (`NexoraDatabase` v3 `SmsEntity`) and AES-256-GCM `sms_store.enc`, preserving structured payment history while guaranteeing raw SMS strings cannot remain persisted after upload confirmation.
- Confirmed by `Phase28ProductionCertificationTest` (`assertEquals("", afterClean.get(0).body)` and OTP rejection `assertFalse(Sync.ingest(...))`) plus `security-gate.sh` (`19/19` tests PASS).
