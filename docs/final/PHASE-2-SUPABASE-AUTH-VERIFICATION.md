# PHASE-2-SUPABASE-AUTH-VERIFICATION.md

তারিখ: 2026-12-19

## 1. Phase 1 HTTP 401 change reviewed

- `app/src/main/java/com/omega/nexora/Sync.java`: `flushLocked()` catch `HttpError` — HTTP 401 marks the project `REAUTH_REQUIRED` via `Projects.requireSupabaseReauth()` (clears encrypted `authToken`, sets `requiresReauth=true`, `lastError=REAUTH_REQUIRED`, `syncStateLabel=REAUTH_REQUIRED`).
- `Api.postSupabaseRpcInternal()` (`Api.java:193-236`) attempts one transparent Supabase session refresh on 401 (`allowRefreshRetry=true`). If the refreshed call still returns 401, or no refresh session exists, `HttpError(401)` reaches `Sync`.
- `BackendAuthorization.evaluate()` returns `REAUTH_REQUIRED` for `requiresReauth`/invalid credentials, so subsequent `Sync.flush()` returns before any network call.

## 2. Defects found in Phase 1 implementation

1. **Re-authentication could never resume sync** — `Projects.refreshSupabaseBearerToken()` and `Projects.updateCredentials()` recomputed `p.requiresReauth = !p.hasValidCredentials()` while `requiresReauth` was still `true`; `Project.hasValidCredentials()` immediately returns `false` when `requiresReauth` is true. So after a successful sign-in/token refresh or credential update the block stayed forever.
   - Fix (`Projects.java`):
     - `updateCredentials`: set `requiresReauth=false` first, then recompute; clear `REAUTH_REQUIRED` label to `IDLE`.
     - `refreshSupabaseBearerToken`: update when token differs **or** `requiresReauth` is set; clear flag first, recompute, clear `lastError`/label when valid.
2. **403 handling** — Phase 1 only checked `401 && isSupabaseBackend()`; 403 fell into generic `RETRY_REQUIRED`. Requirement: 403 must not be treated as ordinary auth expiry, and must not cause an infinite retry loop.
   - Fix (`Sync.java`): 403 sets `lastError=PERMISSION_DENIED`, `syncStateLabel=AUTH_BLOCKED`; token/credentials are **not** cleared; message contains `PERMISSION_DENIED` so `SyncWorker` returns `Result.failure()` (`AUTH_BLOCKED`) instead of `Result.retry()`. Pending rows stay queued (`markRetryRequiredForOwner`, because 403 is not in `isNonRetryableClientError`).
3. **429 retry instructions ignored** — error text showed Retry-After seconds but the next flush ignored it and sent another request immediately.
   - Fix (`Sync.java`): on 429 with `retryAfterSeconds > 0`, persist a deadline in `Prefs` (`sync_retry_after_<projectId>`). Before syncing a project, if remaining time > 0, skip all network calls and report the remaining seconds. On successful sync the deadline is cleared. WorkManager still applies exponential backoff (`SyncScheduler`: 15s base immediate, 30s periodic; `SyncWorker` returns `Result.retry()` for rate-limit/5xx).
4. **401 for non-Supabase project-scoped legacy/Firebase/gateway projects** now also produces `REAUTH_REQUIRED` instead of retrying forever (Key-Gen platform credentials were already handled inside `syncAuthorizedProject` → `revokePlatformSession` on 401/403/410).

## 3. Behavior matrix (implemented & tested)

| Server response | Project state | Token | Pending SMS | Retry behavior |
|---|---|---|---|---|
| 401 (after one refresh attempt) | `requiresReauth=true`, `lastError=REAUTH_REQUIRED`, label `REAUTH_REQUIRED` | cleared | kept (`SYNC_PENDING`/`RETRY_REQUIRED`), not marked uploaded | Next flush → zero network calls |
| Re-auth success (`refreshSupabaseBearerToken` / `signInWithEmail`) | `requiresReauth=false`, lastError cleared | new token saved encrypted | kept until next flush | Next flush uploads and marks uploaded on ACK |
| 403 | `requiresReauth=false`, label `AUTH_BLOCKED`, `lastError=PERMISSION_DENIED` | preserved | kept queued, not uploaded | `SyncWorker` returns failure (no infinite retry); no token wipe |
| 429 with `retry_after_seconds` | label `RETRY_REQUIRED` | preserved | kept queued, not uploaded | No network calls before deadline; message shows seconds; resumes after deadline |
| 5xx (e.g. 503) | label `RETRY_REQUIRED` | preserved | marked `RETRY_REQUIRED`, still uploadable, not uploaded | One HTTP attempt per flush; WorkManager exponential backoff |

## 4. Tests added (`FinalRegressionTest.java`)

| Test | What it proves |
|---|---|
| `supabaseAuthoritative401MarksReauthAndBlocksFurtherSync` (Phase 1, re-run) | 401 → `REAUTH_REQUIRED`, token cleared, payment not uploaded, zero network calls on next flush |
| `successfulSupabaseReauthResumesPendingSync` (new) | After 401 block, `refreshSupabaseBearerToken` clears `requiresReauth`; next flush sends the preserved payment and marks it uploaded only after ACK |
| `supabase403IsNotTreatedAsAuthExpiry` (new) | 403 keeps token, `requiresReauth=false`, label `AUTH_BLOCKED`, message contains `PERMISSION_DENIED` not `REAUTH_REQUIRED`, payment preserved |
| `supabase429HonorsRetryAfterAndKeepsPending` (new) | 429 message contains `45`; blocked flush makes zero new requests; after deadline elapses, payment uploads and is marked uploaded |
| `supabase5xxUsesControlledRetryAndKeepsPending` (new) | 503 keeps payment uploadable; second flush succeeds and marks uploaded |
| `updateCredentialsClearsReauthOnlyWhenCredentialsComplete` (new) | Valid credentials clear `requiresReauth`; empty credentials keep it blocked |

## 5. No infinite retry loop — verified paths

- 401: blocked before any network call on subsequent flushes; `SyncWorker` returns `Result.failure()` because message contains `REAUTH_REQUIRED`.
- 403: `SyncWorker` AUTH_BLOCKED branch matches `PERMISSION_DENIED`.
- 429: per-project deadline prevents request storms; worker retries with WorkManager exponential backoff.
- 5xx: one batch RPC per flush; worker returns `Result.retry()`; WorkManager backoff (`SyncScheduler` 15s exponential base / periodic 15 min).
- Batch RPC 4xx 400/404/422 mark the affected SMS `FAILED` (terminal) so they leave the upload queue.

Remaining limitation: WorkManager's exact backoff timing is controlled by the OS; the 429 deadline is honored exactly at the app layer, while worker scheduling uses the system's exponential backoff.
