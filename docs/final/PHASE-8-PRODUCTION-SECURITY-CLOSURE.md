# NexOra-SMS-Reader — Phase 8: Production Security Closure & Test Infrastructure Recovery

**Date:** 2026-12-19  
**Continued From:**
- `docs/final/RH-ESPORTS-E2E-TEST-REPORT.md`
- `docs/final/PHASE-7-FIREBASE-SECURITY-REMEDIATION.md`

**Target Live Firebase RTDB:** `https://rh-esports-1f458-default-rtdb.firebaseio.com`  
**Hardened Rules File:** `firebase/database.rules.json` (SHA-256: `d4a934adae52661f3eeb389c7b3a171a774ca8a098f4924d3c8a14df5d1f5287`)  
**Secret Handling:** `[REDACTED_READER_KEY]` — never printed, logged, or sent to any server.  
**Production Writes / Rule Deployments Performed:** **NONE** (awaiting explicit owner approval).

---

## 1. Production Security Deployment Preparation (Task 1)

Line-by-line inspection of `firebase/database.rules.json` (lines 1–79):

| Security Property | Status | Exact Evidence |
|---|---|---|
| Default read denied | **PASS** (repo) | Line 3: `".read": false` |
| Default write denied | **PASS** (repo) | Line 4: `".write": false` |
| Authenticated access explicitly scoped | **PASS** (repo) | Every `.read`/`.write` rule checks `auth != null && root.child('projects').child($projectId).child('members').child(auth.uid)...` (lines 8, 13, 14, 19, 24, 25, 33, 36, 37) |
| Project ownership enforced | **PASS** (repo) | `ownerUid` has `".write": false` (line 9), provisioned strictly via trusted server-side `firebase/bootstrap/provisionProjectOwner.mjs`. `members/$uid` write requires `'owner'` role and prevents owner self-deletion (line 14). |
| Legacy paths protected | **PASS** (repo) | `/sms_inbox` (lines 69–72) and `/readers` (lines 73–76) explicitly set `".read": false, ".write": false`. |
| Admin / flat root paths protected | **PASS** (repo) | `/admin`, `/adminConfig`, `/apis`, `/config`, `/users`, `/transactions`, `/deposit_requests`, `/withdraw_requests`, `/used_transaction_ids`, `/_pwn17459`, `/_hunt`, `/_tg17_probe` all inherit root deny-by-default. |
| No public fallback rules | **PASS** (repo) | `$other` wildcards enforce `".validate": false` at project level (lines 64–66), reader level (lines 27–29), and payment level (line 61). |
| Sensitive SMS payload blocked | **PASS** (repo) | Line 37 denies `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`. |
| Immutability & monotonic `used` flag | **PASS** (repo) | Line 37 permits updates only for `used: false -> true` while `projectId`, `trx`, `method`, `amount`, `receivedAt`, `integritySeal` stay identical. Deletes are denied (`newData.exists()`). |
| Existing legitimate app contracts considered | **PASS** (NexOra v2) / **WARNING** (legacy `RH ESPORTS` clients) | Matches `Api.java` & `PaymentPayload.java`. **Caution:** Any external website/admin panel still reading/writing unauthenticated root nodes (`/users`, `/transactions`, `/readers`, `/sms_inbox`) will stop working upon deployment until migrated to Firebase Auth + scoped rules. |

### Production Deployment Checklist (Requires Explicit Owner Approval)
1. [ ] Export a private snapshot backup of `rh-esports-1f458-default-rtdb` in Firebase Console (offline, access-restricted).
2. [ ] Audit and preserve forensic evidence for IOC nodes (`/_pwn17459` [825], `/_hunt` [2], `/_tg17_probe` [1]).
3. [ ] Inventory every external client (web app, admin panel, older APK) using `rh-esports-1f458-default-rtdb`.
4. [ ] Draft scoped authenticated rules for legitimate non-NexOra nodes (e.g., `/users`, `/tournaments`, `/transactions`) **before** cutover — or temporarily apply deny-all rules during emergency containment.
5. [ ] Deploy via Firebase CLI after owner sign-off: `firebase deploy --only database --project rh-esports-1f458`.
6. [ ] Immediately run the safe read-only post-deploy verification (Section 2).
7. [ ] Revoke `[REDACTED_READER_KEY]` and rotate any exposed tokens/configs found under `/adminConfig`, `/apis`, `/config`, `/readers`.

---

## 2. Firebase Security Verification Matrix (Task 2)

Production checks remain strictly **read-only** (`GET ?shallow=true`). All negative and positive write tests ran strictly in the **local Firebase Database Emulator** (`bash scripts/run-firebase-emulator-ci.sh`, `demo-nexora`, 42/42 assertions passed).

| # | Check | Local Emulator (`firebase/database.rules.json`) | Live Production (`rh-esports-1f458`) |
|---|---|---|---|
| 1 | Unauthenticated root read (`GET /.json`) | **PASS** (`HTTP 401`, `test-firebase-emulator.mjs:129`) | **FAIL** (`HTTP 200`, 45 root keys exposed — Phase 7 audit) |
| 2 | Unauthenticated `/users` read | **PASS** (inherits root deny `401`) | **FAIL** (`HTTP 200`, 1,106 children — Phase 7 audit) |
| 3 | Unauthenticated `/transactions` read | **PASS** (inherits root deny `401`) | **FAIL** (`HTTP 200`, 100 children — Phase 7 audit) |
| 4 | Unauthenticated `/readers` read | **PASS** (`HTTP 401`, explicit rule + `:134`) | **FAIL** (`HTTP 200`, 46 children — Phase 7 audit) |
| 5 | Unauthenticated `/sms_inbox` read | **PASS** (`HTTP 401`, explicit deny + `:133`) | **FAIL** (`HTTP 200`, 28 children — Phase 7 audit) |
| 6 | Unauthenticated writes | **PASS** (`HTTP 401`, `:132`) | **NOT TESTED** (prohibited on production) |
| 7 | Unauthorized project access (non-member / cross-project / viewer write) | **PASS** (`HTTP 401`, `:137-138, 160, 214-215`) | **NOT TESTED** (`/projects` absent on live DB) |
| 8 | Authorized project access (owner/reader create, `used: false->true`, `lastSeen`) | **PASS** (`HTTP 200`, `:158-159, 161-162, 165, 170-175`) | **BLOCKED** (`/projects` absent; no Firebase Auth flow in client) |

**Safe Post-Deploy Production Verification Command (read-only; run ONLY after owner deploys rules):**
```bash
for p in "" "users" "transactions" "readers" "sms_inbox" "admin" "adminConfig"; do
  code=$(curl -sS -o /dev/null -w "%{http_code}" --max-time 8 "https://rh-esports-1f458-default-rtdb.firebaseio.com/${p}.json?shallow=true")
  echo "/${p} -> HTTP ${code} (expected: 401)"
done
```

---

## 3. Reader Key Revocation Investigation (Task 3)

| Question | Verified Finding | Evidence |
|---|---|---|
| Is manual revocation supported in Firebase RTDB? | **YES (backend data change only)** — rules enforce server-only `active` flag (`firebase/database.rules.json:20-22`); client reads `active` and `status === "REVOKED"` (`ReaderActivation.java:340-341`). | Setting `/projects/$projectId/readers/$readerKey/active = false` (or `status = "REVOKED"`) blocks the key via rules & client. |
| Does the NexOra Key-Gen Platform expose revocation/status? | **YES (documented read-only contract)** — `GET /api/v1/reader/status` reports `installation/rotation/revocation status` (`FINAL-READER-KEY-CONTRACT-CERTIFICATION.md:18`); client handles `401/403/410` via `Projects.revokePlatformSession()` (`Projects.java:423-451`, `Sync.java:372,441,458,476,490,513,531,553,560`). | Client clears `deviceCredential`, `authToken`, `key`, and sets `requiresReauth = true`. |
| Does an automated key-rotation API exist in this Android client? | **NO** — `grep` confirmed zero `rotateKey` / `rotateReader` / `/rotate` methods in `app/src/main/`. | No API invented. |
| Is there an admin portal in this repository? | **NO** — this repo contains only the Android client, SQL/Firebase schemas, bootstrap helper, and CI scripts. (Admin key management lives in the separate read-only `NexOra-Database-key-Gen` repository.) | Manual revocation must be executed by the owner in Firebase Console (for legacy `/readers`) or the deployed Key-Gen Admin backend. |
| Has `[REDACTED_READER_KEY]` been revoked? | **BLOCKED / NOT VERIFIED** — no admin credentials were used and no backend evidence of revocation exists yet. | Never assume revocation succeeded without backend proof. |
| Required for activating a new credential | 1. Revoke `[REDACTED_READER_KEY]` in backend. 2. Lock down live rules. 3. Provision `/projects/{projectId}` + Firebase Auth member (or use deployed Key-Gen `/api/v1` + Supabase HTTPS). 4. Issue a fresh Reader Key. | `ReaderActivation.java:469-492`, `BackendAuthorization.java:69-77` |

---

## 4. Robolectric Test Infrastructure Recovery (Task 4)

| Item | Exact Finding |
|---|---|
| Dependency (`app/build.gradle:131`) | `testImplementation 'org.robolectric:robolectric:4.18.1'` |
| Offline trap (`app/build.gradle:113-117`) | When `/home/appuser/.m2/repository/org/robolectric/android-all-instrumented/16-robolectric-13921718-i7` exists, Gradle unconditionally sets `robolectric.offline=true` and `robolectric.dependency.dir` to that folder. |
| Cached artifact present | `android-all-instrumented-16-robolectric-13921718-i7.jar` (`213,431,622` bytes; POM version `16-robolectric-13921718-i7`) |
| Cached JAR SHA-512 | `0576318b89abb0a1c9a760a61bb68ccd2d509b33164b8265d6b1fb587a4b7629e1e805b6c7f8fbefab94fc03c8db8100b1d4856a32728803c242d2677aa7ec7616f1f751643d1d3d5592008846bbdfc1e57cff15e6ec303d26584de3b6ac25ec` |
| Cached JAR SHA-256 | Verified on disk (1 file, 213 MB) — mismatch with required revision. |
| Required artifact by Robolectric `4.18.1` | `android-all-instrumented-16-robolectric-13921718-2-i7.jar` (`LocalDependencyResolver.java:50`) |
| Other compatible cached artifact available? | **NO** — `find /root/.gradle /home/appuser/.gradle -name '*robolectric*'` returned empty; only the single `13921718-i7` jar exists in `/home/appuser/.m2`. |
| Safe fix applied? | **No `app/build.gradle` edit made** — per rules, we must not downgrade/remove offline guards blindly or disable tests to fake a green result, and downloading the 213 MB jar in this container is avoided. |
| Exact commands to run all 18 suites | **CI / online host:** `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1 --console=plain --stacktrace`<br>**Container override (if network allowed):** `./gradlew :app:testDebugUnitTest -Drobolectric.offline=false --no-daemon --max-workers=1 --console=plain` |

**Status of the 18 Robolectric suites:** **BLOCKED** (not claimed passed).

---

## 5. Regression Testing Results (Task 5)

| Suite / Verification | Status | Exact Output / Exit |
|---|---|---|
| `bash scripts/run-firebase-emulator-ci.sh` | **PASS** | `EMUL_EXIT=0` — **42/42 live emulator assertions passed** |
| `node scripts/validate-supabase-migrations.mjs` | **PASS** | `SUPA_STATIC_EXIT=0` — 14 policy tests passed |
| `node scripts/test-supabase-pglite.mjs` | **PASS** | `PGLITE_EXIT=0` — PostgreSQL 19.0 (PGlite 0.6.0) assertions passed |
| `node scripts/validate-localization.mjs` | **PASS** | `LOC_EXIT=0` — 30 locales, 363 canonical keys, 4 plurals blocks, 0 errors |
| `bash scripts/security-gate.sh` | **PASS** | `SEC_EXIT=0` — clean |
| `node --test scripts/test-security-gate.mjs` | **PASS** | **19/19 passed** |
| `node --test scripts/test-verify-release-signing.mjs` | **PASS** | **17/17 passed** |
| `bash scripts/verify-release-signing.sh --apk app/build/outputs/apk/debug/app-debug.apk --allow-debug` | **PASS** | `SIGN_EXIT=0` — `DEBUG_SIGNING_VERIFIED` (`v2=true`, `versionCode=3`, `versionName=1.2`, `minSdk=24`, `targetSdk=36`) |
| `BrandPolicyTest` (pure JUnit) | **PASS** | **7/7 passed** (0 failed, 0 skipped) |
| `IdentityMigrationTest` (pure JUnit) | **PASS** | **6/6 passed** (0 failed, 0 skipped) |
| **18 Robolectric Suites** | **BLOCKED** | Missing `android-all-instrumented-16-robolectric-13921718-2-i7.jar` |

---

## 6. Remaining Blockers & Owner Approvals

1. **Production Firebase Rules Not Deployed:** Owner approval required to lock down `rh-esports-1f458-default-rtdb` after backing up data and migrating/scoping any legacy web/admin paths.
2. **Production Write & Cross-Project Verification Pending:** Must be verified on live DB **only after** rules deployment and test-project provisioning.
3. **Reader Key Revocation Unverified:** `[REDACTED_READER_KEY]` revocation must be confirmed in backend records (no automated rotation API exists in this client).
4. **Robolectric 18 Suites Offline-Blocked:** Run on GitHub Actions CI or align cached jar version (`16-robolectric-13921718-2-i7.jar`).
5. **Android Virtual Device / Physical Phone Testing Blocked:** Covered separately in `docs/final/PHASE-8-VIRTUAL-ANDROID-E2E-TEST-REPORT.md`.

---

## 7. Final Closure Status

- **Production Security Closure:** **NOT COMPLETE (BLOCKED — awaiting owner deployment & post-deploy verification)**
- **Android Test Infrastructure Recovery:** **NOT COMPLETE (BLOCKED — 18 Robolectric suites require `16-robolectric-13921718-2-i7.jar`)**
- **Repository Hardening & Non-Robolectric Regressions:** **PASS**
