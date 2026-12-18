# Phase 2.7 Independent Audit — NexOra-SMS-Reader

**Primary Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader.git` (`main`, `com.omega.nexora`, `versionCode = 2`, `versionName = "1.1"`)  
**Reference Repository (Strict Read-Only):** `https://github.com/shajeduzzamanenan992008inc/NexOra-Database-key-Gen.git` (`main`, commit `0be7e77ef28f0c5e230f370d5cd5456a98963e85`)  
**Founder & Builder:** Shajeduzzaman Enan  

---

## 1. Independent Verification Summary

Every claim in `docs/phase-2.7/FINAL-ACCEPTANCE-REPORT.md` and `docs/phase-2.7/BASELINE-REPOSITORY-AUDIT.md` was re-verified directly against checked-in source files in `app/src/main/java/com/omega/nexora/`, database migrations, Gradle outputs, and reference backend files in `/tmp/ref-keygen`.

### Verified Accurate from Phase 2.7
1. **Build & Baseline Repair**: The 28 baseline `javac` errors (`BL-01`..`BL-05`) were genuinely fixed in Phase 2.7; `:app:compileDebugJavaWithJavac`, `:app:lintDebug` (`0` errors), `:app:assembleDebug`, `:app:compileReleaseJavaWithJavac`, and `:app:minifyReleaseWithR8` execute cleanly.
2. **Envelope & Field-Level Error Parsing**: `HttpError.extractErrorCode()` and `HttpError.extractRetryAfterSeconds()` parse the live `NexOra-Database-key-Gen` `backend/errors.py` envelope (`{"error":{"code","message","request_id","details":{"retry_after_seconds","fields"}}}`), and `ReaderActivation.mapPlatformHttpError()` handles all error codes including 422 field errors.
3. **Database & Rules Tooling**: PostgreSQL `19.0` (`PGlite 0.6.0`) tests (`Migrations 0001–0007`), Supabase policy validator, Firebase RTDB rules validator, 30-language validator, and signing/security gates all run cleanly with exit code `0`.
4. **Honest External Boundaries**: Live backend QA, remote CI execution, release keystore signing (`Brand.CERT` is still `""`), and physical dual-SIM hardware QA were accurately left unverified/blocked.

### Remaining Gaps Uncovered During Phase 2.8 Independent Audit (Closed in Code)
| Gap ID | Affected File(s) | Exact Source Defect Found in Post-2.7 Audit | Phase 2.8 Resolution |
|---|---|---|---|
| **P28-01** | `ReaderActivation.java` | `activateViaNexoraPlatform()` unconditionally called `Projects.recordConsumedReaderKey()` and hardcoded `keyStatus = "USED"` even when backend metadata returned non-one-time/regenerable/multi-device attributes. | Added `isAuthoritativeOneTimeResult()` inspecting server metadata (`one_time`, `lifecycle.can_regenerate`, `device_policy.max_devices`, `key_status`, `key_type`), locking locally ONLY for one-time keys. |
| **P28-02** | `ReaderActivation.java`, `MainActivity.java` | In `NexOra-Database-key-Gen`, `/api/v1/reader/activate` only redeems `status='generated'` `reader` keys and returns `400 KEY_INVALID_STATE` for `'active'` keys (`device` or `custom` with `device_access`), causing valid non-reader Universal Keys to fail in the 3-field dialog. Also `MainActivity` capped key input at `100` chars (`isValidReaderKey`). | Added `isValidUniversalKey()` (`4..200` chars), fallback from `400 KEY_INVALID_STATE` (or `>100` char keys) to `POST /api/v1/access/authenticate` with `permission="device_access"` and `expectedProjectName` validation; denied non-device keys return `PERMISSION_DENIED`. |
| **P28-03** | `Project.java`, `Sync.java`, `DashboardDialogs.java`, `MainActivity.java` | Projects authenticated via `/api/v1/access/authenticate` do not receive `device_credential`, so clearing `key` in `MainActivity` caused `hasValidCredentials()` & `hasProjectScopedAuth()` to evaluate `false` (`REAUTH_REQUIRED`). | Added `Project.hasUniversalPlatformCredential()`, retained encrypted `key` in `project_creds.enc` only (never `SharedPreferences`) when `deviceCredential` is empty on `NEXORA_KEYGEN_API`, and added live `/api/v1/access/authenticate` status + 401/403/410 fail-closed revocation cleanup in `Sync` & `DashboardDialogs`. |

---

## 2. Workspace vs. External Gate Status
- **Local Workspace Repository State**: All Kotlin/Java build, unit/Robolectric (`18` suites, `98/98` tests), Lint, R8, migration, rules, localization, security gate (`19/19`), and signing-harness (`17/17`) checks executed and passed with exit code `0`.
- **Git / Remote CI**: This execution workspace contains no `.git` remote history or remote CI runner credentials; remote commit/push & GitHub Actions re-verification remain owner actions.
- **Read-Only Reference Guarantee**: Zero files inside `/tmp/ref-keygen` (`NexOra-Database-key-Gen`) were modified.
