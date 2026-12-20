# PHASE 13 — Firebase Sync Unblock Audit, Visible Project Delete, Transactions Typography & Sign-In Removal

## 1. Repository Baseline & Audit
- **Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader.git` (target branch `main`)
- **Local Git Metadata:** Container has no `.git` directory (`NO_DOT_GIT`); prior documented remote HEAD baseline `2e413a10bf54ae258476f4d68e5417b1c6176d91` with Phase 12 Firebase-first snapshot files present on disk.
- **App Identity:** `NexOra-SMS-Reader` (`com.omega.nexora`), `versionCode=3`, `versionName="1.2"`, `compileSdk=36`, `targetSdk=36`, `minSdk=24`, AGP `9.5.3`, Gradle `9.9.4`.
- **Scope Preserved:** Supabase Pooler/activation internals, `SupabaseAuthManager.java`, `NexOra-Database-key-Gen`, production Firebase data, and `firebase/database.rules.json` were **not** modified. No commit, push, merge, or release performed. All real Reader Keys are redacted as `[REDACTED_READER_KEY]`.

---

## 2. Root Cause — Firebase Sync Blocked (`AUTH_BLOCKED`)
1. `FirebaseProjectAdd.addProject()` validates `GET {dbUrl}/readers/{key}.json` (requiring strict boolean `active === true`) and creates a `Project` with `connectionType="firebase_rtdb"`, `activationStatus="ACTIVE"`, `keyStatus="ACTIVE"`, and **empty** `backendProjectId`, `authToken`, `deviceCredential`, and `keyPlatformUrl`.
2. On `Sync.flush()`, `BackendAuthorization.evaluate(p)` calls `p.hasProjectScopedAuth()`, which requires a non-empty `backendProjectId` **plus** a valid project-scoped credential (`authToken`, or `deviceCredential + keyPlatformUrl`, or universal platform credential). Because none exist, `evaluate(p)` returns `SYNC_AUTHORIZATION_BLOCKED` (`syncStateLabel = "AUTH_BLOCKED"`).
3. Under hardened `firebase/database.rules.json`:
   - Legacy root `/readers` is explicitly denied (`".read": false, ".write": false`).
   - `/projects/$projectId/payments/$trx` and `/projects/$projectId/readers/$readerKey/lastSeen` require `auth != null && (members[auth.uid] === 'owner' || members[auth.uid] === 'reader')` with `newData.projectId === $projectId`.
4. **Why Android cannot "self-unblock" securely:** No Firebase Auth custom-token/ID-token exchange backend exists in this repository. Bypassing `BackendAuthorization.evaluate()`, writing to `/sms_inbox/`, treating `active=true` as device auth, or bundling service-account keys would violate fail-closed security.

---

## 3. Exact Android Fix & Missing Backend Contract
- **Implemented safely on Android (fail-closed preserved):**
  - `FirebaseProjectAdd.java`: Immediately marks newly added direct Firebase RTDB projects lacking project-scoped auth with `lastError = BackendAuthorization.CODE_BLOCKED` and `syncStateLabel = "AUTH_BLOCKED"` so the UI never misleadingly flashes `"Verifying..."` before the first sync attempt.
  - `MainActivity.renderProjects()`: Renders the localized `R.string.state_auth_blocked` (`"Authorization blocked"`) pill for `SYNC_AUTHORIZATION_BLOCKED` and `R.string.project_state_reauth` for `REAUTH_REQUIRED`, while preserving raw error codes in `p.lastError` for diagnostics.
  - `BackendAuthorization.evaluate()`, `canUploadSms()`, and `Api.putProjectScopedPayment()` remain strictly fail-closed.
- **Exact Missing Backend Contract Required for Live Firebase Sync:**
  - Server-side activation endpoint (e.g., `POST /api/v1/firebase/reader/activate` or Firebase Cloud Function) accepting `{ reader_key, device_id, project_name? }` over HTTPS, validating the key server-side (atomic single-use/device-binding), binding `members/{uid} = "reader"` under `/projects/{projectId}`, and returning `{ project_id, uid, id_token (or custom_token), expires_at, reader_id, reader_name }`.
  - Once that endpoint supplies `backendProjectId` and `authToken`, the existing Android upload pipeline (`Api.putProjectScopedPayment` -> `PUT /projects/{backendProjectId}/payments/{trx}.json?auth=...`, `GET .../used.json`, `PUT .../readers/{key}/lastSeen.json`) works without weakening rules.

---

## 4. Upload Pipeline Verification Evidence (Unit-Tested Against Mock RTDB Server)
Verified in `Phase13RemediationTest`:
- Direct Firebase project without project-scoped auth: `AUTH_BLOCKED`, `canUploadSms == false`, **0 outbound writes** during `Sync.flush()`.
- Authorized Firebase project (`backendProjectId` + `authToken`): persists across `Projects.resetCacheForTesting()`, uploads sanitized JSON payload via `PUT /projects/proj-alpha-99/payments/FBUPL0001.json?auth=...` with zero forbidden keys (`PaymentPayload.assertNoForbiddenKeys`), never writes to `/sms_inbox/`, checks `GET .../used.json`, marks `SYNC_USED`, updates `lastOk` / `SYNCED`, and sends `PUT .../readers/NX-GOOD-0001/lastSeen.json`.
- `401` sets `requiresReauth = true` and `REAUTH_REQUIRED`.
- `403` sets `PERMISSION_DENIED` while keeping `requiresReauth = false` and preserving `authToken`.

---

## 5. Visible Project Delete Button
- Added vector drawable `app/src/main/res/drawable/ic_delete.xml`.
- Updated `app/src/main/res/layout/item_project.xml`: separated clickable `@+id/projectRowContent` (opens project options) from a dedicated visible `ImageButton` (`@+id/btnDeleteProject`, `48dp x 48dp`, `minWidth="48dp"`, `minHeight="48dp"`, `?attr/selectableItemBackgroundBorderless`, `@drawable/ic_delete`, tinted `@color/nx_error`, `contentDescription="@string/project_opt_delete"`).
- Wired `btnDeleteProject` in `MainActivity.renderProjects()` directly to existing `confirmDelete(p)` (dialog names exact project, Cancel leaves intact, Confirm calls `SyncScheduler.cancelProjectWork()`, `Projects.remove()` with tombstone & `Store.quarantineDeletedProject()`, stops `KeepAliveService` if empty, resets signatures, and refreshes UI immediately).
- Verified multi-project isolation and zero resurrection on subsequent `Sync.flush()`.

---

## 6. Transactions Typography & Letter Spacing Fix
- **Root Cause:**
  1. `page_sms.xml` title used `android:tag="nx_display_glow"`, which applied **Orbitron Bold** (wide futuristic display glyphs) to English `"Transactions"`.
  2. `item_sms.xml` `tvAmount` used `fontFamily="monospace"` + `android:tag="nx_stat"`, which switched inconsistently between Orbitron Bold (ASCII digits) and Inter Bold (when `৳` appeared).
  3. `SmsAdapter.onBindViewHolder()` never re-typed `h.txMeta` and never reset `setLetterSpacing(0f)` on recycled `TextView`s.
- **Fix Applied:**
  - `page_sms.xml`: Added `@+id/tvTransactionsTitle`, `android:letterSpacing="0"`, and switched tag to `nx_title_glow` (Inter Bold / native sans-serif bold + `0f` spacing + subtle NexOra heading glow).
  - `item_sms.xml`: Added `android:letterSpacing="0"` to `tvMethodName`, `tvTrx`, `tvTxMeta`, `tvTime`, `tvProjects`, `tvAmount`, `tvState`. Changed `tvAmount` to `android:fontFeatureSettings="tnum"` (removed `monospace` and `nx_stat`). Kept `tvTrx` monospace (`nx_mono`).
  - `SmsAdapter.java`: Explicitly calls `setLetterSpacing(0f)` on all bound row text views, sets `h.txMeta` via `resolveUiTypeface(ctx, metaText, false)`, and sets `h.amount` via `resolveUiTypeface(ctx, h.amount.getText(), true)` + `setFontFeatureSettings("tnum")`.
  - `NexoraTypography.java`: Resets `letterSpacing(0f)` in `applyDisplayTitle()` for non-Latin/non-Orbitron fallbacks and handles `nx_title_glow`.
- Verified on light and dark themes across English, Bangla, mixed-language, and polluted recycled rows.

---

## 7. Complete Sign-In Option Removal
- Removed `btnAuthLogin`/`tvAuthLogin` from `app/src/main/res/layout/layout_login.xml` (language pill remains cleanly right-aligned).
- Removed Cloud Account section header, `cardCloudAuth`, and `rowCloudAuth` from `app/src/main/res/layout/page_settings.xml`.
- Removed all Sign-in view fields, bindings, click handlers, card styling, and `renderCloudAuthStatus()` from `MainActivity.java`.
- Removed `showSupabaseAuthDialog(...)` from `DashboardDialogs.java` (kept internal `SupabaseAuthManager.java` untouched).
- Removed 25 unused Sign-in / Cloud Account / obsolete activation-instruction string keys across **all 31** `app/src/main/res/values*/strings.xml` files (775 entries removed, 100% 30-locale parity preserved).
- Verified **0 matches** for removed Sign-in UI IDs, dialog methods, and strings across `app/src/main/`.

---

## 8. Secret Hygiene Finding Fixed
- Forensic grep caught a pre-existing real Reader Key literal in `app/src/test/java/com/omega/nexora/ReaderActivationAndDialogTest.java:371`. Replaced with synthetic placeholder `"NX-SYNTH-TEST1-MOCK2-00001"` so zero real/partial Reader Key tokens remain tracked in `app/`, `firebase/`, `scripts/`, or `docs/`.

---

## 9. Changed Files
- `app/src/main/res/drawable/ic_delete.xml` (new)
- `app/src/main/res/layout/item_project.xml`
- `app/src/main/res/layout/item_sms.xml`
- `app/src/main/res/layout/page_sms.xml`
- `app/src/main/res/layout/layout_login.xml`
- `app/src/main/res/layout/page_settings.xml`
- `app/src/main/res/values*/strings.xml` (31 files, 25 unused keys removed per file = 775 entries)
- `app/src/main/java/com/omega/nexora/FirebaseProjectAdd.java`
- `app/src/main/java/com/omega/nexora/MainActivity.java`
- `app/src/main/java/com/omega/nexora/DashboardDialogs.java`
- `app/src/main/java/com/omega/nexora/SmsAdapter.java`
- `app/src/main/java/com/omega/nexora/NexoraTypography.java`
- `app/src/test/java/com/omega/nexora/Phase13RemediationTest.java` (new, 6 tests)
- `app/src/test/java/com/omega/nexora/Phase25GapClosureTest.java`
- `app/src/test/java/com/omega/nexora/ReaderActivationAndDialogTest.java`
- `docs/final/PHASE-13-FIREBASE-SYNC-DELETE-TYPOGRAPHY-SIGNIN-REMOVAL.md` (this report)

---

## 10. Verification Results
- **Unit & Robolectric Tests:** `22` suites, `145` tests, `0` failures, `0` errors, `0` skipped (ran offline using pre-cached Robolectric 16 jar via temp symlink dir; removed afterward).
- **Android Lint (`:app:lintDebug`):** PASS (`lint-results-debug.sarif`: 0 errors, 0 warnings, 145 `none` informational entries).
- **Debug APK (`:app:assembleDebug`):** PASS — `app/build/outputs/apk/debug/app-debug.apk` (`8.9M`, SHA-256: `4ec8ab89e8f1ab7e4ae285430faa91daa1aaa07eea53f01870131edbe855c669`).
- **Debug AndroidTest APK (`:app:assembleDebugAndroidTest`):** PASS — `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` (`390K`).
- **Debug Signing Verification (`verify-release-signing.sh --allow-debug`):** `SIGNING_STATUS=DEBUG_SIGNING_VERIFIED` (v2 verified).
- **Localization Check (`node scripts/validate-localization.mjs`):** PASS (all 30 target locales + default).
- **Security Gate (`bash scripts/security-gate.sh`):** PASS.
- **Security Gate Tests (`node --test scripts/test-security-gate.mjs`):** `19/19` PASS.
- **Release Signing Script Tests (`node --test scripts/test-verify-release-signing.mjs`):** `17/17` PASS.
- **Firebase RTDB Emulator Rules (`bash scripts/run-firebase-emulator-ci.sh`):** `42/42` assertions PASS.
- **Release Signing Readiness:** Production upload signing secrets (`ANDROID_UPLOAD_*`) and pinned `Brand.CERT` are not configured in this environment (expected; signing guards preserved).

---

## 11. Honest Status Separation
| Dimension | Status |
|---|---|
| **Implemented** | 100% (Delete button, Transactions typography, Sign-in removal, honest `AUTH_BLOCKED` fail-closed state) |
| **Unit-tested** | 100% (22/22 suites, 145/145 Robolectric & JVM tests passing; mock RTDB upload verified) |
| **Build-verified** | 100% (`lintDebug`, `assembleDebug`, `assembleDebugAndroidTest`, `verify-release-signing.sh --allow-debug`) |
| **Emulator-verified** | Firebase Rules Emulator: 42/42 PASS. Android Emulator runtime: **NOT run in this container** (no AVD/`/dev/kvm`/`adb`) |
| **Physical-device-verified** | **NOT verified** (no physical device attached) |
| **Production-backend-verified** | **BLOCKED** (missing Firebase Auth token-exchange endpoint + hardened production RTDB rules not deployed) |

## 12. Remaining Blockers
1. Deploy a server-side Firebase Reader Key activation / Auth custom-token exchange endpoint so direct Firebase RTDB projects receive scoped `backendProjectId` + `authToken` (`members/{uid} = 'reader'`).
2. Obtain explicit owner approval to deploy hardened `firebase/database.rules.json` to production RTDB and remove legacy root exposure.
3. Run the remote GitHub Actions Android Emulator E2E workflow (`android-emulator-e2e.yml`) and verify on a physical device for live UI/SMS runtime certification.
4. Configure production upload keystore secrets (`ANDROID_UPLOAD_*`) and `Brand.CERT` when preparing a signed release APK/AAB.
