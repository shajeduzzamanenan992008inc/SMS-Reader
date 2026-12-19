# NexOra-SMS-Reader — Phase 11: Security Verification

**Date:** 2026-12-19  
**Remote `main` HEAD SHA:** `2e413a10bf54ae258476f4d68e5417b1c6176d91`  
**Production Security Score:** **35% — OPEN / NOT CERTIFIED**

---

## 1. P0 — Scratch Artifact & Security Gate Verification
- Confirmed `public/assets/aistudio/photo_2026-12-19_21-53-17_cec49a2a.jpg` is tracked on remote `2e413a1` and caused `Android CI #52` job `Security, Privacy, Secret, Localization & Play Policy Gate` to fail.
- Removed locally (`public/assets/aistudio/` directory removed) and added `/public/assets/aistudio/` to `.gitignore:27`.
- `bash scripts/security-gate.sh` → exit `0` (`SECURITY GATE PASSED`).
- `bash scripts/security-gate.sh --require-git` → exit `2` locally only because `.git` is absent in this container (must be re-verified on GitHub CI after `git rm`).
- `node scripts/filter-public-assets.mjs --fail-on-blocked` → exit `0` (`allowed=0 blocked=0`).
- `node --test scripts/test-security-gate.mjs` → exit `0` (`19/19` passed).

---

## 2. P0 — Live Firebase Production Security Audit (Read-Only, Zero Writes)

Target host: `https://rh-esports-1f458-default-rtdb.firebaseio.com`

| Read-Only Probe | HTTP Status | Meaning & Distinction |
| --- | ---: | --- |
| `GET /.json?shallow=true` | **`200`** | **UNAUTHENTICATED ROOT KEY ENUMERATION STILL OPEN.** (Distinction: shallow query verifies key names are publicly enumerable; actual record-content reads were NOT repeated to avoid unnecessary data exposure.) |
| `GET /projects.json?shallow=true` | **`200`** | Endpoint publicly reachable unauthenticated (returned `null` in Phase 7; zero record content fetched here). |
| `GET /.settings/rules.json` | **`403`** | Deployed production ruleset **cannot** be independently read without Firebase owner/admin credentials (**BLOCKED**). |
| Production writes / destructive tests | **NOT PERFORMED** | Strictly prohibited. |

### Local Checked-In Ruleset (`firebase/database.rules.json`)
- **SHA-256:** `d4a934adae52661f3eeb389c7b3a171a774ca8a098f4924d3c8a14df5d1f5287`
- Root defaults: `.read: false`, `.write: false` (`lines 3-4`).
- Legacy paths explicitly denied: `/sms_inbox` (`lines 69-72`), `/readers` (`lines 73-76`).
- Project-scoped paths (`/projects/$projectId/...`): require `auth != null` and membership lookup under `members/$uid` (`lines 5-67`).
- Server-only fields: `ownerUid` `.write: false` (`line 9`), `readers/$readerKey/active` `.write: false` (`line 21`).
- Payment privacy & immutability (`line 37`, `lines 38-61`): explicitly forbids `body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`; `$other: { ".validate": false }` also blocks `smsBody` and any unwhitelisted field; updates allow only monotonic `used: false -> true` with immutable financial fields; deletes denied.
- **Emulator verification (NOT production!):** `bash scripts/run-firebase-emulator-ci.sh` → exit `0` (**42/42 assertions PASS**, `demo-nexora`).

---

## 3. Reader Key Compromise & Revocation Status
- Any previously exposed Reader Key is treated as compromised and strictly redacted as `[REDACTED_READER_KEY]`.
- Zero Reader Keys appear in `app/src/main/`, `app/src/test/`, `app/src/androidTest/`, workflows, or Phase 11 reports.
- **No automated key-rotation API exists in this repository.** Revocation must be performed manually by the owner in the backend (`active=false` / `status="REVOKED"`). Client fails closed on `401/403/410` via `Projects.revokePlatformSession()` (`Projects.java:423-451`).
- **Status:** **BLOCKED** pending owner backend revocation evidence.

---

## 4. Backend Authorization, Payload Privacy & Client Source Audit
- **`BackendAuthorization.java:31-77`:** Requires valid non-reauth credentials + `hasProjectScopedAuth()` + matching canonical identity; missing/invalid auth returns `REAUTH_REQUIRED`, `SYNC_AUTHORIZATION_BLOCKED`, or `IDENTITY_MISMATCH`.
- **`Api.java:96-132`:** Legacy unauthenticated `isReaderActive(db, key)` and `sendHeartbeat(db, key, time)` unconditionally throw `SecurityException(ACTIVATION_CONTRACT_BLOCKED)` with zero network request.
- **`PaymentPayload.java:23-125`:** Strict allowlist + `FORBIDDEN_KEYS` check (`body`, `sms_body`, `raw_body`, `message`, `otp`, `pin`, `auth_code`, `smsBody`); rejects non-payment, non-`ASSIGNED`, invalid TrxID, and invalid amounts.
- **No `service_role` / PostgreSQL credentials in Android:** `grep` over `app/src/main/` confirmed **0 matches** (`CLEAN_IN_ANDROID_SRC`).
- **Supabase migrations (`0001`–`0007`) & RLS:**
  - `node scripts/validate-supabase-migrations.mjs` → exit `0` (`14` static policy tests).
  - `node scripts/test-supabase-pglite.mjs` → exit `0` (PostgreSQL `19.0` / PGlite `0.6.0` ephemeral DB).
  - **Live cloud Supabase verification:** **NOT EXECUTED** (requires owner-provisioned cloud project).
- **Code audit observation:** `Api.java:67` passes Firebase RTDB auth token via `?auth=` query parameter (standard for RTDB REST; noted as a minor hardening item to avoid proxy/query logging).

---

## 5. Unresolved Production Blockers & Owner Actions
1. **Back up & investigate live Firebase RTDB**, review previously noted IOC root nodes, and deploy hardened project-scoped rules (**requires explicit owner approval**).
2. **Verify deployed production rules** independently via Firebase Console or authenticated Admin CLI (`/.settings/rules.json` returns `403` publicly).
3. **Manually revoke `[REDACTED_READER_KEY]`** and verify revocation through the authorized backend console/API.
4. **Provision and verify live authenticated activation backend** (Path A: Key-Gen `/api/v1` + Supabase HTTPS, or Path B: Firebase Admin Cloud Function + Firebase Auth client flow).
5. **Re-run GitHub Actions `Android CI`** after removing the tracked scratch file with `git rm`.
