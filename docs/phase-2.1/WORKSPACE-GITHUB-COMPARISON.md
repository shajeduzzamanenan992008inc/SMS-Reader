# Phase 2.1 — Local Workspace vs GitHub Reconciliation

**Project:** `NexOra-SMS-Reader` (`com.omega.nexora`)
**Founder & Builder:** Shajeduzzaman Enan
**Target Repository:** `https://github.com/shajeduzzamanenan992008inc/SMS-Reader` (`main`)
**Reported Baseline Commit:** `ade67e16e543d9cd20c554fddb4e5b6f1235ae7ce234d717cfbd4ee123a85472`

## 1. Repository & Git Connectivity Verification

| Check | Observed Result |
|---|---|
| Local `.git` directory | Absent (`NO_GIT_DIR_IN_WORKSPACE` — AI Studio container exports workspace without Git object store) |
| `Reference/` / `NexOra-Database-key-Gen/` | Absent locally |
| GitHub REST API (`api.github.com/repos/shajeduzzamanenan992008inc/SMS-Reader`) | HTTP `404` (private or unauthenticated repo unavailable from container) |
| Raw GitHub `main` fetch (`raw.githubusercontent.com/.../main/README.md`) | HTTP `404` |
| GitHub `main` live comparison status | **Not verified remotely via network** — reconciled against the user-reported pre-Phase-2 GitHub `main` baseline behavior |

### Root Cause of Previous Discrepancy
The Phase 2 security reconstruction and security-gate repairs were implemented locally inside the AI Studio workspace (alongside all 13 `docs/phase-2/` reports), while GitHub `main` (`ade67e16...`) remained unpushed/unmerged. Therefore inspecting GitHub `main` alone still reflected the pre-Phase-2 source.

## 2. Exact File-by-File Reconciliation

| Component | Baseline `main` Behavior (Reported) | Local Workspace Current Status | Synchronization State |
|---|---|---|---|
| `Sync.java` | Multi-target `targets`, `crossBlock()`, unauthenticated DB writes, legacy `sms_inbox/` paths | Single-owner routing via `ProjectRouter.route`, fail-closed `BackendAuthorization`, owner-scoped `Store.updateForOwner`, zero `crossBlock` | **Implemented locally, absent on GitHub `main`** |
| `Sms.java` | Multi-project `targets` list | Explicit `OwnershipState` (`ASSIGNED`, `UNASSIGNED`, `AMBIGUOUS`, `LEGACY_UNVERIFIED`), `ownerProjectId`, `candidateCount`, strict `canEnterUploadQueue()` | **Implemented locally, absent on GitHub `main`** |
| `ProjectRouter.java` | Absent | New single-owner deterministic router (1 match -> `ASSIGNED`, 0 -> `UNASSIGNED`, >1 -> `AMBIGUOUS`) | **Implemented locally, absent on GitHub `main`** |
| `Store.java` | Plaintext `sms_store.json` | Encrypted at rest in `sms_store.enc` via `AndroidKeyStoreCipher` AES-256-GCM + one-time `LEGACY_UNVERIFIED` migration + fail-closed `integrityFailed` flag | **Implemented locally, absent on GitHub `main`** |
| `CryptoEngine.java` & `AndroidKeyStoreCipher.java` | Absent | Android Keystore AES-256-GCM cipher + versioned `[MAGIC\|VERSION\|IV_LEN\|IV\|CT]` envelope + test hook | **Implemented locally, absent on GitHub `main`** |
| `Project.java` & `Projects.java` | Plaintext `projects` JSON in `SharedPreferences`; unknown SIM bypass (`slot != 0 && smsSlot != 0`) | Non-sensitive metadata in `projects_meta_v2`; encrypted `dbUrl` & `key` in `project_creds.enc`; strict `slot != 0 && smsSlot != slot`; localized `maskedEndpoint`/`filterText` | **Implemented locally, absent on GitHub `main`** |
| `Api.java` & `PaymentPayload.java` & `IntegritySeal.java` | Direct unauthenticated REST puts; raw risk | Loopback-gated HTTPS enforcement; strict project-scoped `PaymentPayload`; `If-Match: null_etag`; zero raw SMS body upload | **Implemented locally, absent on GitHub `main`** |
| `BackendAuthorization.java` | Absent | Fail-closed evaluator (`SYNC_AUTHORIZATION_BLOCKED` without `backendProjectId` + `authToken`) | **Implemented locally, absent on GitHub `main`** |
| `Brand.java` | `CERT = ""` silently allowed unpinned release | `CERT = ""` retained for owner key; `evaluateReleasePolicy` fails closed in release (`RELEASE_CERTIFICATE_NOT_CONFIGURED`) | **Implemented locally, absent on GitHub `main`** |
| `SmsParser.java` | English-only credit filter | Added Bengali incoming credit phrases & strict Bengali OTP/PIN/debit/promo rejection | **Implemented locally, absent on GitHub `main`** |
| `SmsReceiver.java` & `SmsInbox.java` & `SimSlot.java` | Intake pipeline | Verified intact, no `crossBlock` or plaintext leaks; dual-SIM attribution preserved | **Verified locally; push status unknown without GitHub access** |
| `AndroidManifest.xml` & `app/build.gradle` | Pre-Phase-2 config | Strict permission allowlist, `allowBackup="false"`, `usesCleartextTraffic="false"`, `supportsRtl="true"`, `localeConfig`, Robolectric 4.16.1 test setup | **Implemented locally, absent on GitHub `main`** |
| `scripts/security-gate.sh` & `scripts/lib/check-executable-sms-refs.mjs` & `scripts/verify-release-signing.sh` | Kotlin paths / broken Windows quoting | Repaired for Java paths, Build-Tools 37 `apksigner`, comment-aware `s.body` check, plaintext storage/credential gates, Git-tracked secret checks | **Implemented locally, absent on GitHub `main`** |
| `firebase/` & `supabase/` & `.github/workflows/` | Pre-Phase-2 or unverified | RTDB rules, SQL migrations, emulator CI scripts, release signing gate workflow present locally | **Implemented locally, absent on GitHub `main`** |
| `docs/phase-2/` (13 reports) | Absent on GitHub `main` | All 13 Markdown reports present locally on disk | **Present locally, absent on GitHub `main`** |
| Multilingual (`LocaleManager`, `res/values-*`, tests) | Not present | Complete Bengali (`bn-BD`) + English (`en`) localization + 7 new tests | **Implemented locally, absent on GitHub `main`** |

## 3. Regressions / Defects Found During Phase 2.1 Audit
1. Zero Phase 2 security regressions were found (`crossBlock`, `.targets`, `putString("projects")`, `sms_inbox/` active code references are all absent from `app/src/main/java/`).
2. Minor localization hygiene: during Multilingual rollout, `Sync.errorText`, `Project.maskedEndpoint/filterText`, `SmsAdapter.stateLabel`, `KeepAliveService`, and `MainActivity` were migrated from hardcoded Bengali strings to `LocaleManager`-aware resources while preserving unlocalized security codes (`SYNC_AUTHORIZATION_BLOCKED`, `REAUTH_REQUIRED`, `RELEASE_CERTIFICATE_NOT_CONFIGURED`).

## 4. Verification Boundaries
- **Verified locally:** File contents, security gates, unit/Robolectric tests, R8 build, emulator checks.
- **Not verified remotely:** Exact byte-for-byte diff against remote `ade67e16...` on GitHub due to HTTP `404` and absence of local `.git`.
