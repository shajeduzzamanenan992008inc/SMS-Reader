# NexOra-SMS-Reader — Phase 7: Critical Firebase Security Remediation & Integration Readiness

**Date:** 2026-12-19  
**Repository:** `NexOra-SMS-Reader` (`com.omega.nexora`, `versionCode 3`, `versionName 1.2`)  
**Previous Report:** `docs/final/FIREBASE-E2E-TEST-REPORT.md` (50% completion)  
**Target Live Firebase RTDB:** `https://<target-firebase-rtdb>.firebaseio.com`  
**Secret Credential Handling:** Test Reader Key is strictly redacted as `[REDACTED_READER_KEY]`. Zero credentials were logged, printed, committed, or sent to any server.  
**Production Changes Made:** **NONE** (strictly read-only `?shallow=true` metadata probes only; zero writes, zero deletions, zero rule deployments).

> **Important Status Clarification:** A prepared security ruleset and remediation design is **not** equivalent to a deployed and verified production fix. Until the owner locks down live Firebase RTDB rules, investigates prior probe nodes, rotates exposed credentials, and aligns backend/client auth contracts, the live incident remains **OPEN / FAIL**.

---

## 1. Security Incident Assessment (P0)

| Aspect | Status | Evidence |
|---|---|---|
| Unauthenticated root read access | **FAIL (CRITICAL)** | `GET https://<target-firebase-rtdb>.firebaseio.com/.json?shallow=true` returned **`HTTP 200`** with **45 visible root nodes** without any auth token. |
| Unauthenticated read access to sensitive paths | **FAIL (CRITICAL)** | 21 of 21 existing paths checked with `?shallow=true` returned **`HTTP 200`** without authentication (Section 2). |
| Unauthenticated write access on production | **NOT TESTED** | Strictly prohibited on production (`PUT`/`PATCH`/`POST`/`DELETE` were **never** executed against the live database). Suspicious existing probe nodes (`/_pwn17459`, `/_hunt`, `/_tg17_probe`) strongly suggest prior unauthorized probing or writes. |
| Legacy `/readers` & `/sms_inbox` exposure | **FAIL (CRITICAL)** | `/readers` (`46` children) and `/sms_inbox` (`28` children) are both publicly readable with `?shallow=true` returning `HTTP 200`. |
| Project-scoped `/projects` node presence | **FAIL (MISSING)** | `GET /projects.json?shallow=true` returned `HTTP 200`, value `null` (`EXISTS=false`). |
| Repo hardcoded credential / log-leak scan | **PASS** | `grep` across `app/src/main/java/` found **zero** `Log.*`, `System.out`, `System.err`, `printStackTrace`, `AIza...` keys, `service_role` tokens, or hardcoded legacy-prefix Reader Keys. No `google-services.json` exists in the repo. `bash scripts/security-gate.sh` returned `EXIT=0`. |

---

## 2. Exact Vulnerable Paths (Read-Only `?shallow=true` Audit)

All checks below used strictly `GET /<path>.json?shallow=true` (zero record values fetched, zero user PII/financial content inspected, zero writes performed):

| Path | HTTP Status | Type | Child Count / Existence | Unauth Read | Unauth Write | Risk Assessment |
|---|---|---|---|---|---|---|
| `/` (root) | `200` | `object` | `45` root keys | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — full database structure exposed |
| `/users` | `200` | `object` | `1106` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — potential user PII / account exposure |
| `/transactions` | `200` | `object` | `100` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — financial transaction metadata |
| `/deposit_requests` | `200` | `object` | `15` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — financial request records |
| `/withdraw_requests` | `200` | `object` | `21` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — payout / withdrawal records |
| `/used_transaction_ids` | `200` | `object` | `8` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — TrxID replay/enumeration surface |
| `/readers` | `200` | `object` | `46` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — legacy Reader Key namespace |
| `/sms_inbox` | `200` | `object` | `28` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — legacy raw/parsed SMS inbox |
| `/sms_reader_config` | `200` | `object` | `9` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — reader configuration exposed |
| `/Auto Pay` | `200` | `object` | `9` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — payment automation configuration |
| `/admin` | `200` | `object` | `1` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — admin node exposed |
| `/adminConfig` | `200` | `object` | `2` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL** — admin configuration exposed |
| `/apis` | `200` | `object` | `1` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — API endpoint/config exposure |
| `/app_settings` | `200` | `object` | `28` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — application settings |
| `/settings` | `200` | `object` | `13` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — settings node |
| `/config` | `200` | `object` | `15` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — config node |
| `/apps` | `200` | `object` | `2` | **FAIL (OPEN)** | `NOT TESTED` | **MEDIUM** — app registry |
| `/logs` | `200` | `object` | `16` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — operational logs |
| `/support_tickets` | `200` | `object` | `4` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH** — user support messages |
| `/_pwn17459` | `200` | `object` | `825` | **FAIL (OPEN)** | `NOT TESTED` | **CRITICAL (IOC)** — indicator of prior probing/unauthorized write |
| `/_hunt` | `200` | `object` | `2` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH (IOC)** — indicator of prior probing |
| `/_tg17_probe` | `200` | `object` | `1` | **FAIL (OPEN)** | `NOT TESTED` | **HIGH (IOC)** — indicator of prior probing |
| `/projects` | `200` | `null` | `EXISTS=false` | N/A (absent) | `NOT TESTED` | **BLOCKER** — required schema missing on live DB |

Additional root keys visible in `/` shallow listing (24 more keys, **not** individually fetched): `categories`, `chats`, `coupons`, `customer_orders`, `customer_transactions`, `games`, `global_chat`, `inbox`, `ludo_matches`, `match_participants`, `notifications`, `products`, `promotions`, `rechargeRequests`, `referralCodes`, `referral_codes`, `referral_rewards`, `referrals`, `reward_requests`, `shop`, `spin_history`, `teams`, `tournaments`, `withdrawals`.

---

## 3. Root Cause & Dependency on Public Access

1. **Permissive Live Rules (External Backend):** Live Firebase RTDB rules allow unauthenticated `.read` (likely `".read": true` at root or test mode left enabled). Exact live rules JSON cannot be read via REST without admin access.
2. **Legacy Flat Database Schema:** The live database predates the NexOra v2 project-scoped schema (`/projects/$projectId/...`) and uses flat legacy nodes (`/readers`, `/sms_inbox`, `/users`, `/transactions`).
3. **Does `NexOra-SMS-Reader` depend on public access?** **NO.**
   - `Api.java:96-98` (`isReaderActive(db, key)`) throws `SecurityException("ACTIVATION_CONTRACT_BLOCKED")` unconditionally.
   - `Api.java:115-117` (`sendHeartbeat(db, key, time)`) throws `SecurityException("ACTIVATION_CONTRACT_BLOCKED")` unconditionally.
   - `Api.java:385` explicitly prohibits writing to legacy `/sms_inbox/`.
   - `ReaderActivation.java:323-325` and `:475-477` reject unauthenticated activation with zero network calls.
   - **External Warning:** Other external clients (e.g., an existing `TARGET-PROJECT` website, admin panel, or older APK) **may** still depend on unauthenticated `/users`, `/transactions`, `/readers`, or `/sms_inbox` access. Deploying strict rules without migrating those clients will break them — coordinate cutover carefully.

---

## 4. Proposed Secure Firebase RTDB Rules (Prepared & Emulator-Verified — NOT Deployed)

The repository already contains a hardened ruleset at **`firebase/database.rules.json`** (lines 1–79) plus the trusted server-side owner bootstrap helper at **`firebase/bootstrap/provisionProjectOwner.mjs`** (lines 1–93).

### Key Protections Verified in `firebase/database.rules.json`
- **Default Deny (lines 3–4):** Root `".read": false`, `".write": false` immediately closes all 45 exposed root nodes (including `/admin`, `/adminConfig`, `/users`, `/transactions`, `/_pwn17459`, `/_hunt`, `/_tg17_probe`).
- **Explicit Legacy Lockdown (lines 69–76):** `/sms_inbox` and `/readers` explicitly enforce `".read": false`, `".write": false`.
- **Project-Level Auth & Ownership Isolation (lines 5–68):**
  - `projects/$projectId/ownerUid`: read only by authenticated `members`; client write `false` (must be provisioned server-side via `provisionProjectOwner.mjs` using Firebase Admin SDK and verified ID token).
  - `projects/$projectId/members/$uid`: self-or-owner read; owner-only write with role ∈ `{owner, reader, viewer}` and self-delete prevention.
  - `projects/$projectId/readers/$readerKey`: member-only read; `active` write `false` (server-controlled); `lastSeen` write only by `owner`/`reader` when `active === true` with type/length bounds; `$other` `.validate: false`.
  - `projects/$projectId/payments/$trx`: member-only read; `owner`/`reader`-only create when `!data.exists()` with required fields (`trx`, `method`, `amount`, `receivedAt`, `used === false`, `projectId === $projectId`, `integritySeal` 16–128 chars); forbids `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`; update allowed **only** for `used: false -> true` with immutable fields unchanged; delete denied (`newData.exists()` required); `$other` `.validate: false`.

### Verification Status
- `node scripts/validate-firebase-rules.mjs` → **PASS** (`EXIT=0`, 18+ policy checks)
- `bash scripts/run-firebase-emulator-ci.sh` → **PASS** (`EMUL_EXIT=0`, **42/42 live emulator assertions passed**)
- **Production Deployment Status:** **NOT DEPLOYED** (requires explicit owner approval and coordination with any legacy `TARGET-PROJECT` web/admin clients).

---

## 5. Reader Key Security & Rotation Status (P0)

### Current Lifecycle in `NexOra-SMS-Reader`
| Stage | Actual Implementation | Status |
|---|---|---|
| Local Consumption Tracking | `Projects.java:542-553` (`fingerprintReaderKey`, `isReaderKeyLocallyConsumed`, `recordConsumedReaderKey`) | **PASS** — stores SHA-256 fingerprint, never raw key in prefs |
| Credential Storage at Rest | `Projects.java:47-51` (`project_creds.enc` via Android Keystore AES-256-GCM) | **PASS** — never stored in `projects_meta_v2` `SharedPreferences` |
| Revocation Handling (Client-Side) | `Projects.java:423-451` (`revokePlatformSession`) clears `deviceCredential`, `authToken`, `key`, sets `requiresReauth = true`, `activationStatus = "REVOKED"` | **PASS** — triggered by `Sync.java:372,441,458,476,490,513,531,553,560` on `REVOKED` / `401` / `403` / `410` |
| Key Status Detection | `ReaderActivation.java:340-341` (`REVOKED` → `READER_KEY_REVOKED`), `:955` (`KEY_REVOKED` / `KEY_DEACTIVATED`), `:972` (`DEVICE_REVOKED`) | **PASS** |
| Logging / APK Exposure | Zero `Log.*`, `System.out`, `printStackTrace`, or hardcoded legacy-prefix keys in `app/src/main/java/` | **PASS** |
| **Query-String Token Note** | `Api.java:67` appends `?auth=<token>` to Firebase RTDB REST URLs | **MINOR HARDENING NOTE** — TLS protects transit, though query tokens may appear in intermediary logs; prefer `Authorization: Bearer` if Firebase ID tokens are migrated later. |
| **Key Rotation API (Server / Client)** | `grep` confirmed **zero** rotation endpoints or methods (`rotateKey`, `rotateReader`, `/rotate`) in `app/src/main/` | **BLOCKED (MISSING CONTRACT)** |

### Required Owner Action for `[REDACTED_READER_KEY]`
Because `[REDACTED_READER_KEY]` was used against an unauthenticated, publicly readable live database (`/readers` had 46 exposed nodes), treat it as **potentially compromised**:
1. Revoke/delete `[REDACTED_READER_KEY]` immediately from your Firebase/Admin backend (no automated rotation API exists in this client).
2. Issue a fresh credential **only after** security rules are locked down.
3. Never reuse `[REDACTED_READER_KEY]` in production.

---

## 6. Missing Project Integration Contract — Exact Code Trace (P1)

| Step | File & Exact Lines | Actual Behavior | Gap vs. Live Firebase RTDB |
|---|---|---|---|
| 1. Project Creation UI | `MainActivity.java:327-328, 889-930`; `dialog_project.xml` | Strictly 3 inputs (`etPName`, `etPUrl`, `etPKey`). Neutral `Sign In` button appears only for Supabase auth failure (`MainActivity.java:1190-1191`). | No `backendProjectId` input and no Firebase Auth sign-in UI. |
| 2. Provider Detection | `SupabasePoolerConfig.java:314-315` | `*.firebaseio.com` / `*.firebasedatabase.app` → `ConnectionType.FIREBASE_RTDB`. | Works correctly. |
| 3. Token & Project ID Resolution | `MainActivity.java:1020, 1030-1036` | Sets `backendProjectId = ""` for new projects; fetches `effectiveToken` from `SupabaseAuthManager` **only** when `cfg.isSupabase()` is true. | Always passes `backendProjectId = ""` and `effectiveToken = ""` for new Firebase RTDB projects. |
| 4. Reader Key Validation Gate | `ReaderActivation.java:310-325, 411-477`; `BackendAuthorization.java:69-73` | `canActivateReader(backendProjectId, authToken)` requires valid `projectId` (`^[A-Za-z0-9_-]{3,64}$`) **and** non-empty token. Fails closed with `ACTIVATION_CONTRACT_BLOCKED`. | No Firebase Auth session provider exists in the client. |
| 5. Admin Activation | `ReaderActivation.java:469-492` (`activateViaNexoraPlatform` vs `activateViaSupabaseRpc` vs `verify`) | Firebase RTDB calls `ReaderActivation.verify()` (`GET /projects/{pid}/readers/{key}.json?auth={tok}`), **not** `/api/v1/reader/activate`. | Live DB has **no `/projects` node** and **no** Firebase RTDB activation endpoint for minting a scoped session/projectId. |
| 6. Heartbeat & Status | `Api.java:96-132` | Project-scoped `isReaderActive(db, pid, key, tok)` & `sendHeartbeat(db, pid, key, time, tok)` hit `/projects/{pid}/readers/{key}/{active|lastSeen}.json?auth={tok}`. Legacy overloads throw `SecurityException`. | Live DB uses legacy `/readers` (no `/projects/{pid}/readers`). |
| 7. Project ID Generation | `MainActivity.java:1110, 1157`; `firebase/bootstrap/provisionProjectOwner.mjs:60-79` | Client expects server-returned `backendProjectId` matching `^[A-Za-z0-9_-]{3,64}$`; bootstrap script accepts caller-supplied `projectId` only on a trusted server with Firebase Admin SDK. | No deployed server endpoint creates `/projects/{projectId}` for `TARGET-PROJECT`. |
| 8. Firebase Path Resolution & Upload | `Sync.java:602`; `Api.java:387-407`; `PaymentPayload.java:62-114` | Writes sanitized JSON via `PUT /projects/{backendProjectId}/payments/{trx}.json?auth={tok}` with `If-Match: null_etag`. | Incompatible with live DB's `/sms_inbox` & `/transactions` schema and missing `/projects`. |
| 9. Error Messaging | `MainActivity.java:1079-1086` | Displays `err_activation_firebase_blocked` with `ACTIVATION_CONTRACT_BLOCKED` explaining Firebase Auth + Project ID are not configured. | Accurate and fail-closed. |

---

## 7. Authenticated Integration Design (Architecture — Not Implemented)

To securely connect `NexOra-SMS-Reader` without exposing Firebase Admin credentials, `service_role`, or privileged Postgres credentials:

### Recommended Path A — Existing Supported Architecture (Preferred, Zero Client Changes Needed)
- Deploy the **NexOra Key-Gen Platform** (`/api/v1`) and **Supabase HTTPS** backend with the verified SQL migrations (`scripts/test-supabase-pglite.mjs` verified).
- Users authenticate via **Sign In** (Supabase Auth) → activate Reader Key through Key-Gen `/api/v1/reader/activate` (or Supabase RPCs) → server returns canonical `project_id`, `reader_id`, and scoped credential → sync runs via sanitized `ingest_nexora_payments_batch` RPC.

### Alternative Path B — Native Firebase RTDB Architecture (Requires Backend + Client Work)
1. **Trusted Server / Cloud Function** (holds Firebase Admin SDK, **never** bundled in APK):
   - Verifies caller Firebase ID token (`auth.verifyIdToken(idToken, true)`).
   - Calls `provisionProjectOwner` (`firebase/bootstrap/provisionProjectOwner.mjs`) to create `/projects/{projectId}/ownerUid` and `/members/{uid} = "owner"`.
   - Validates and consumes the Reader Key atomically server-side, writing `/projects/{projectId}/readers/{keyHash}/active = true`, returning `{ project_id, reader_id, key_status }` over HTTPS.
   - Exposes a key-revocation/rotation endpoint to flip `active = false` / `status = "REVOKED"` and issue a replacement key.
2. **Firebase Security Rules:** Deploy `firebase/database.rules.json` (plus separate authenticated rules for any remaining `TARGET-PROJECT` website paths so legitimate game/shop features are not exposed or silently broken).
3. **Android Client Additions:** Add Firebase Auth email/password REST sign-in (equivalent to `SupabaseAuthManager`, storing ID/refresh tokens in Keystore AES-256-GCM) and wire server-issued `backendProjectId` into `MainActivity.showProjectDialog()` — never bypass `BackendAuthorization.canActivateReader()`.
4. **Hardening:** Switch Firebase REST auth from `?auth=<token>` query string (`Api.java:67`) to server-side or header-based auth where supported, keeping zero tokens in logs/URLs.

---

## 8. Regression Verification & Robolectric Blocker Diagnosis (P2)

### Test Execution Results
| Suite / Script | Status | Evidence |
|---|---|---|
| `node scripts/validate-firebase-rules.mjs` | **PASS** | `EXIT=0` (18+ checks) |
| `bash scripts/run-firebase-emulator-ci.sh` | **PASS** | `EMUL_EXIT=0` (**42/42 assertions**) |
| `node scripts/validate-supabase-migrations.mjs` | **PASS** | `EXIT=0` (14 policy tests) |
| `node scripts/test-supabase-pglite.mjs` | **PASS** | PostgreSQL 19.0 (PGlite 0.6.0) migration/RLS/batch/quarantine checks passed |
| `node scripts/validate-localization.mjs` | **PASS** | `EXIT=0` (30 locales, 363 canonical keys, 4 plurals blocks) |
| `bash scripts/security-gate.sh` | **PASS** | `EXIT=0` |
| `node --test scripts/test-security-gate.mjs` | **PASS** | **19/19 passed** |
| `node --test scripts/test-verify-release-signing.mjs` | **PASS** | **17/17 passed** |
| `BrandPolicyTest` (JUnit) | **PASS** | **7/7 passed** |
| `IdentityMigrationTest` (JUnit) | **PASS** | **6/6 passed** |
| **18 Robolectric Test Suites** | **BLOCKED** | See exact diagnosis below — **never claimed as passed** |
| Live Android Device / Emulator E2E | **BLOCKED** | No emulator/ADB/device in container |

### Exact Diagnosis of the 18 Blocked Robolectric Suites
- **Configured dependency (`app/build.gradle:131`):** `testImplementation 'org.robolectric:robolectric:4.18.1'`
- **Required artifact:** `android-all-instrumented-16-robolectric-13921718-2-i7.jar`
- **Available offline artifact:** `/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7/android-all-instrumented-16-robolectric-13921718-i7.jar` (`213,431,622` bytes; POM version `16-robolectric-13921718-i7`)
- **Offline trap (`app/build.gradle:113-117`):** When that directory exists, Gradle unconditionally sets:
  ```groovy
  systemProperty 'robolectric.offline', 'true'
  systemProperty 'robolectric.dependency.dir', localRoboDir.absolutePath
  ```
  So even if the container has network access, Robolectric refuses to download `13921718-2-i7.jar` and throws `LocalDependencyResolver.java:50: Path is not a file`.
- **Can this container run the 18 suites offline without changing `app/build.gradle`?** **NO** (the `13921718-2-i7.jar` revision is absent from `/home/appuser/.m2` and Gradle caches).
- **Exact commands for a complete test run:**
  - **On GitHub Actions CI / clean machine** (where `localRoboDir` does not exist):  
    `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain --stacktrace`
  - **On this container (once allowed to fetch from Maven Central):**  
    `./gradlew :app:testDebugUnitTest -Drobolectric.offline=false --no-daemon --max-workers=1 --console=plain`  
    (Or pre-populate `android-all-instrumented-16-robolectric-13921718-2-i7.jar` and pass `-Drobolectric.dependency.dir=<dir>`.)

---

## 9. Remaining Owner Actions (Prioritized)

1. **P0 — Immediate Containment:** In Firebase Console for `<target-firebase-project>`, export a private backup, investigate `/_pwn17459` (825 children), `/_hunt`, and `/_tg17_probe`, and replace open rules with deny-by-default rules immediately (coordinating authenticated rules for any active `TARGET-PROJECT` web/admin users so legitimate traffic is migrated safely).
2. **P0 — Rotate Exposed Credentials:** Revoke `[REDACTED_READER_KEY]` and audit/rotate any tokens, API keys, or admin credentials stored under `/admin`, `/adminConfig`, `/apis`, `/config`, or `/readers`.
3. **P1 — Choose & Deploy One Backend Contract:** Either deploy the supported **NexOra Key-Gen Platform + Supabase HTTPS** stack (Path A), or build the trusted server activation/rotation Cloud Function + Firebase Auth client flow with `firebase/database.rules.json` (Path B).
4. **P2 — Resolve Robolectric Cache Alignment:** Align `robolectric` version and cached `android-all-instrumented` jar (or run `./gradlew :app:testDebugUnitTest` on GitHub Actions CI) so all 18 Robolectric suites execute and report real pass/fail evidence.
5. **P3 — Live Device E2E & Signed Release:** Verify runtime SMS permissions, dual-SIM capture, app-restart persistence, and isolated test-project live sync on a real Android device, then configure GitHub Actions upload signing secrets.

---

## 10. Phase 7 Completion Checklist

| Criterion | Status | Note |
|---|---|---|
| Vulnerability understood & affected paths catalogued | **PASS** | 21/21 existing paths returned `HTTP 200` unauth (read-only `?shallow=true`); 3 IOC nodes identified |
| Secure ruleset prepared & emulator-verified | **PASS** | `firebase/database.rules.json` verified (42/42 emulator assertions); **NOT deployed to production** |
| Reader Key lifecycle & rotation gaps documented | **PASS** | Revocation verified client-side; server rotation API confirmed **absent** |
| Project integration contract gaps traced with line numbers | **PASS** | Traced across 9 files with exact line references |
| Existing regression checks executed (honest Robolectric reporting) | **PASS** (runnable) / **BLOCKED** (18 Robolectric suites) | Exact root cause & CI commands documented |
| Production remediation applied & verified live | **BLOCKED (owner approval required)** | Prepared fix is **not** a deployed production fix |
