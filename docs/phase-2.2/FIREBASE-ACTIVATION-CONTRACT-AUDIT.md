# FIREBASE READER ACTIVATION CONTRACT AUDIT

- **Status Summary:**
  - **Implemented:** `ReaderActivation.java`, `BackendAuthorization.canActivateReader(...)`, updated `MainActivity.java` dialog verification flow, fail-closed legacy `/readers/` methods in `Api.java`, plus project-scoped `Api.isReaderActive` / `Api.sendHeartbeat` overloads.
  - **Locally verified:** `ReaderActivationAndDialogTest` verifies zero network calls when auth session is absent (`ACTIVATION_CONTRACT_BLOCKED`), path-traversal Reader Key rejection, legacy `Api.isReaderActive`/`sendHeartbeat` `SecurityException`, and exact `/projects/{backendProjectId}/readers/{key}` pathing when authenticated.
  - **Emulator verified:** Live Firebase Realtime Database Emulator (`scripts/test-firebase-emulator.mjs`, 42 assertions passing) verifies authenticated project members read `/projects/$projectId/readers/$readerKey`, disabled readers report `active: false` and cannot write `lastSeen`, clients cannot flip `active`, and unauthenticated / non-member / cross-project / legacy `/readers/` requests fail with HTTP `401`.
  - **Owner action required:** Provision authenticated project-scoped Reader Activation / Firebase Auth token exchange service (issuing verified UID token + server-resolved `backendProjectId`) before enabling live project activation from the mobile client.
  - **Blocked / Not verified:** End-to-end activation against owner's live Firebase production project (requires authenticated backend issuance; client intentionally blocks unauthenticated activation).

## 1. Root Defect Fixed

Previously:
- `MainActivity.showProjectDialog` called `Api.get(url, "readers/" + key)` against legacy root `/readers/{key}` without auth.
- `Api.isReaderActive(db, key)` and `Api.sendHeartbeat(db, key, ...)` targeted unauthenticated `/readers/{key}/...`.
- `firebase/database.rules.json` explicitly denies `/readers` (`.read: false, .write: false`) and requires `auth != null && root.child('projects').child($projectId).child('members').child(auth.uid).exists()` on `/projects/$projectId/readers/$readerKey`.

## 2. Remediated Fail-Closed Architecture

1. `ReaderActivation.verify(dbUrl, key, backendProjectId, authToken)`:
   - Validates HTTPS endpoint (`Api.validateEndpoint`).
   - Validates `Reader Key` against `^[A-Za-z0-9_-]{4,64}$` locally (blocks `../`, `/`, query smuggling, spaces).
   - Calls `BackendAuthorization.canActivateReader(backendProjectId, authToken)`. If false, returns `ACTIVATION_CONTRACT_BLOCKED` **before opening any socket**.
   - Queries `/projects/{backendProjectId}/readers/{key}.json?auth={authToken}`.
   - Maps HTTP `401`/`403` to `ACTIVATION_CONTRACT_BLOCKED`, `"null"` to `KEY_NOT_FOUND`, `active: false` to `KEY_DISABLED`, and `active: true` to `ACTIVATED`.
2. `Api.isReaderActive(db, key)` & `Api.sendHeartbeat(db, key, time)` throw `SecurityException(ACTIVATION_CONTRACT_BLOCKED)` with zero network traffic.
3. No `projectId` guessing, no public `/readers` rule relaxation, and no client-self-activation writes exist anywhere.
