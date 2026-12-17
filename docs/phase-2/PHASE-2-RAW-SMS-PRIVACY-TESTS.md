# Phase 2 Raw SMS Privacy Boundary and Sentinel Tests

## Privacy Controls Implemented
1. **Transient Parsing & Sensitive Message Rejection (`SmsParser.java`):**
   - Rejects OTP, PIN, verification code, authentication code, security code, login alert, unauthorized login, new device login, password reset, and `"do not share"` messages.
   - Rejects outgoing debits (`"you have sent"`, `"cash out"`, `"payment of tk"`, `"paid tk"`, `"debited"`, `"withdrawn"`, `"bill pay"`, `"mobile recharge"`), failed/reversed/declined/cancelled transactions, and promotional (`"cashback offer"`, `"promo code"`, `"discount"`, `"voucher"`, `"campaign"`) messages.
   - Requires an explicit incoming credit phrase (`INCOMING_CREDIT`), valid provider (`bkash`, `nagad`, `rocket`), valid `TrxID` (`[A-Za-z0-9]{6,64}`), finite positive amount, and `direction = "CREDIT"` before `SmsParser.isValidForQueue` permits ingestion.
2. **Outbound Sanitization (`PaymentPayload.java`):**
   - Builds outbound JSON strictly from structured numeric/ID fields (`trx`, `method`, `amount`, `receivedAt`, `used`, `projectId`, `integritySeal`, `direction`, `timeDisplay`, optional `sender`).
   - `PaymentPayload.assertNoForbiddenKeys` actively rejects `"body"`, `"sms_body"`, `"raw_body"`, `"message"`, `"otp"`, `"pin"`, `"auth_code"`, and `"smsBody"`.
3. **Logging & UI (`MainActivity.java`, `SmsAdapter.java`, `scripts/security-gate.sh`):**
   - Zero `Log.*`, `printStackTrace()`, or `System.out`/`System.err` calls in `app/src/main/java/`.
   - Removed raw `s.body` rendering from `SmsAdapter.java`; replaced with structured amount/TrxID/ownership status summary.

## Verification Status

- **Implemented:** `SmsParser.java`, `PaymentPayload.java`, `Sync.java`, `SmsAdapter.java`.
- **Locally tested:**
  - `SmsParserAndPayloadTest` (4/4): verified OTP/PIN/auth/debit/failed/promo rejection and payload key sanitization.
  - `SyncAuthorizationAndHttpSentinelTest` (3/3): verified with an in-process `ServerSocket` HTTP/1.1 sentinel that (a) blocked sync sends zero HTTP requests, and (b) authorized project-scoped HTTP payloads contain zero canary raw SMS strings (`SECRET_RAW_CANARY_9911`), zero forbidden keys, and zero legacy `/sms_inbox/` paths.
- **GitHub CI verified:** Pending remote CI run.
- **Backend emulator verified:** Firebase Emulator (33 assertions) and PGlite PostgreSQL RLS tests confirm backend rejects raw body fields (`sms_body`, `raw_body`, `body`, `message`) and quarantines legacy columns.
- **Production verified:** Not verified.
- **Physical device verified:** Not verified.
- **Owner action required:** Periodically review `SmsParser.java` regex patterns against real carrier/MFS template updates without weakening OTP/debit exclusions.
