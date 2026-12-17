# Phase 2.1 — Fail-Closed Backend Authorization & Privacy Boundary Verification

## 1. Local Implementation Verified
- **Fail-Closed Gate (`BackendAuthorization.java` & `Sync.java`):**
  - Without an authenticated, project-scoped backend contract (`backendProjectId` + `authToken`), `BackendAuthorization.evaluate(project)` returns `SYNC_AUTHORIZATION_BLOCKED` (`REAUTH_REQUIRED` if credentials are missing/corrupted).
  - `Sync.flushLocked` records `BackendAuthorization.CODE_BLOCKED` per project and never invokes `Api.putProjectScopedPayment` or `Api.get` for payment upload/reconciliation.
- **Untranslated Security Contract Codes:**
  - `SYNC_AUTHORIZATION_BLOCKED`, `REAUTH_REQUIRED`, and `RELEASE_CERTIFICATE_NOT_CONFIGURED` remain canonical invariant tokens across Bengali and English UI locales.
- **Strict Payload Sanitization (`PaymentPayload.java` & `Api.java` & `SmsParser.java`):**
  - Only incoming `"CREDIT"` SMS matching `bkash`, `nagad`, or `rocket` senders with valid `TrxID` and finite amount are accepted.
  - OTPs, PINs, login alerts, debits, reversed/failed, and promotional SMS (in both English and Bengali) are rejected before storage (`SmsParser.parse(...) == null`).
  - `PaymentPayload.buildProjectScoped` constructs strictly scoped JSON containing `trx`, `method`, `amount`, `receivedAt`, `used`, `projectId`, `integritySeal`, `direction`, `sender` and throws `SecurityException` if forbidden keys (`body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`) appear.
  - `Api.java` rejects non-HTTPS URLs (except guarded loopback test hook), requires non-empty `authToken`, and sends `If-Match: null_etag` to enforce create-once idempotency.

## 2. Local Automated & Emulator Evidence
- **`SyncAuthorizationAndHttpSentinelTest` (3/3 passed):**
  - Proves `Sync.flush` produces `SYNC_AUTHORIZATION_BLOCKED` with **0 HTTP requests** captured by the local sentinel socket when project-scoped auth is absent.
  - Proves authorized sync sends `/projects/backend_alpha/payments/{trx}.json?auth=...` with `If-Match: null_etag` and zero raw body / OTP / cross-project leaks.
- **`SmsParserAndPayloadTest` (4/4) & `SmsParserLocalizationTest` (3/3):** Verify both English & Bengali SMS extraction, OTP/PIN/debit rejection, and strict payload sanitization.
- **`check-executable-sms-refs.mjs` & `security-gate.sh`:** Verify zero executable `s.body` references in `Api.java`, `Sync.java`, `PaymentPayload.java`, `BackendAuthorization.java`, zero `Log.*` calls, and zero embedded secrets or `service_role` tokens in Java code.

## 3. Verification Boundaries
- **Verified locally:** Local HTTP sentinel socket, unit/Robolectric tests, RTDB emulator (33 assertions), PGlite PostgreSQL 19.0.
- **Not verified in live cloud:** No live Firebase project or live Supabase project has been deployed or queried from this container.
