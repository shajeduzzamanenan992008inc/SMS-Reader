# PHASE 17 — Final Android Runtime, Visual & End-to-End Certification

**Application:** `NexOra-SMS-Reader`  
**Package / Application ID:** `com.omega.nexora`  
**Version:** `versionName="1.2"` (`versionCode=3`)  
**SDK Configuration:** `minSdk=24` · `compileSdk=36` · `targetSdk=36`  
**Canonical Attribution:** `Founder & Builder: Shajeduzzaman Enan`  
**Scope:** Evidence-based post-Phase 16 certification only. Zero new features, zero UI redesign, zero commits/pushes/PRs/releases, zero production Firebase writes or rule changes, zero secrets embedded.

---

## Executive Certification Verdict

**Overall Production-Certification Status:** **`NOT RUN / BLOCKED (NOT PRODUCTION-CERTIFIED)`**

- **Offline Automated Software, Security, Localization, Firebase Rules Emulator & Build Verification:** **`PASS`** (every executable check in this container passed cleanly with zero failures and zero errors).
- **Live Android Emulator & Physical-Device Runtime/Visual Verification:** **`NOT RUN`** (container runs `4.19.0-gvisor` with no `/dev/kvm`, no `emulator` binary, no Android system images, and no attached `adb` device).
- **Production Firebase Token-Exchange Authorization & Production Release Signing:** **`NOT RUN`** (fail-closed `BackendAuthorization` remains enforced; production token-exchange backend and upload keystore signing are owner-only external steps).

---

## 1. Repository Baseline & Worktree Status

| Check | Result | Evidence |
|---|---|---|
| Local `.git` directory | `NOT RUN` | `NO_GIT_DIRECTORY` — workspace has no `.git/` metadata; `git rev-parse HEAD` and `git status` cannot be executed locally. |
| Last documented remote HEAD (prior report) | Reference only | `2e413a10bf54ae258476f4d68e5417b1c6176d91` (from `docs/final/PHASE-13-FIREBASE-SYNC-DELETE-TYPOGRAPHY-SIGNIN-REMOVAL.md`; not re-verified locally). |
| Kernel / Runtime | Observed | `Linux localhost 4.19.0-gvisor #1 SMP Sun Jan 10 15:06:54 PST 2016 x86_64 GNU/Linux` |
| App Identity & Gradle Config | `PASS` | `namespace=com.omega.nexora`, `applicationId=com.omega.nexora`, `compileSdk=36`, `minSdk=24`, `targetSdk=36`, `versionCode=3`, `versionName=1.2` |
| Release Certificate Pin (`Brand.CERT`) | `PASS` | Configured (64-char hex SHA-256 present in `Brand.java`; `BrandPolicyTest` 7/7 passed) |
| Sensitive Local Files Absent | `PASS` | `app/google-services.json=False`, `google-services.json=False`, `.env=False` |
| Unfinished Code Markers (`TODO`/`FIXME`/`HACK`) | `PASS` | `0` hits in `app/src/main/` |
| Previous Reports Reviewed | `PASS` | `PHASE-13`, `PHASE-14`, `PHASE-15`, `PHASE-16` reports reviewed |

---

## 2. Device / Emulator Availability & Android Runtime Matrix

### Actual Environment Capability
| Capability | Status | Evidence |
|---|---|---|
| `/dev/kvm` | Absent | `ls: cannot access '/dev/kvm': No such file or directory` |
| `emulator` binary | Absent | `which emulator` returned nothing |
| System images (`/opt/android/sdk/system-images`) | Absent | `No such file or directory` |
| Connected `adb` devices (`adb devices -l`) | Empty | `List of devices attached` (0 virtual or physical devices) |
| `adb`, `avdmanager`, `sdkmanager`, `java`, `node`, `firebase` | Present | Available in container |

### Runtime Verification by Category
| Category | JVM / Robolectric | Live Emulator / Physical Device | Key Evidence |
|---|---|---|---|
| App launch, restart & lifecycle | `PASS` | `NOT RUN` | `Phase24LifecycleAndSyncTest` (9/9), `Phase15RemediationTest` (6/6), `Phase232UiAndAnimationTest` (6/6), `Phase233AuditTest` (5/5) |
| Project Add, validation, persistence, editing & deletion | `PASS` | `NOT RUN` | `FirebaseProjectAddTest` (15/15), `ReaderActivationAndDialogTest` (7/7), `Phase13RemediationTest` (6/6), `Phase16BrandTypographyTest` (8/8) |
| SMS permission handling & payment-SMS classification | `PASS` | `NOT RUN` | `SmsParserAndPayloadTest` (5/5), `SmsParserLocalizationTest` (3/3), `PrivacyDisclosuresTest` (3/3) |
| Exactly-one-project assignment & isolation | `PASS` | `NOT RUN` | `OwnershipAndIsolationTest` (7/7) |
| Transaction list, search, filtering & details | `PASS` | `NOT RUN` | `Phase25GapClosureTest` (4/4), `FinalRegressionTest` (15/15), `Phase15RemediationTest` (6/6) |
| Light/Dark mode & typography across supported scripts | `PASS` | `NOT RUN` | `DesignSystemAndThemeTest` (7/7), `Phase16BrandTypographyTest` (8/8), `MultilingualAndLocaleRobolectricTest` (4/4), `ThirtyLanguageLocalizationTest` (8/8) |
| Keyboard, scrolling, dialogs, navigation & screen resizing | `PASS` (structural/Robolectric) | `NOT RUN` (visual IME/resize) | `ScrollView` wrapping & `>=48dp` targets verified; visual IME/inset rendering requires real Android runtime |
| Background execution, process restart & offline recovery | `PASS` (Robolectric/unit) | `NOT RUN` (real Doze/OEM) | `SyncWorker` retry cap, `Store` reload, `Phase24LifecycleAndSyncTest` (9/9); OEM battery killing requires physical hardware |

*No Robolectric test is counted as an Android Emulator or physical-device execution.*

---

## 3. SMS & Privacy Validation

| Control | Status | Evidence |
|---|---|---|
| Payment-only classification (bKash / Nagad / Rocket incoming credit) | `PASS` | `SmsParserAndPayloadTest` (5/5), `SmsParserLocalizationTest` (3/3) |
| OTP, PIN, password, login, auth & personal SMS exclusion | `PASS` | `SmsParserAndPayloadTest`, `PaymentPayload` strict allowlist, `security-gate.sh` |
| Ambiguous / unassigned messages excluded from sync | `PASS` | `OwnershipAndIsolationTest` (7/7) |
| Duplicate prevention (`TrxID`) & single-project ownership | `PASS` | `OwnershipAndIsolationTest` (7/7), `FinalRegressionTest` (15/15) |
| Cross-project isolation (no Project A write to Project B) | `PASS` | `OwnershipAndIsolationTest` (7/7), `test-firebase-emulator.mjs` (42 assertions) |
| Sensitive Android permissions & manifest hygiene | `PASS` | `allowBackup="false"`, `usesCleartextTraffic="false"`, `BootReceiver` & `KeepAliveService` `exported="false"`. Only 10 justified permissions (`INTERNET`, `ACCESS_NETWORK_STATE`, `RECEIVE_SMS`, `READ_SMS`, `READ_PHONE_STATE`, `POST_NOTIFICATIONS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`). |
| Synthetic test data only | `PASS` | Zero real SMS messages, real Reader Keys, or production credentials used. |

---

## 4. Offline & Online Synchronization

| Check | Status | Evidence |
|---|---|---|
| Offline encrypted storage (`AES-256-GCM` + Room) | `PASS` | `EncryptedStorageAndCredentialsRobolectricTest` (7/7), `ProductionUpgradeVerificationTest` (5/5) |
| Network loss, recovery & retry cap (`MAX_RETRY_COUNT`) | `PASS` | `Phase24LifecycleAndSyncTest` (9/9), `Phase15RemediationTest` (6/6) |
| Duplicate prevention (`If-Match: null_etag` / idempotency) | `PASS` | `SyncAuthorizationAndHttpSentinelTest` (3/3), `Phase13RemediationTest` (6/6) |
| Sync success shown only after backend confirmation | `PASS` | `Phase13RemediationTest` (6/6), `SyncAuthorizationAndHttpSentinelTest` (3/3) |
| Fail-closed `BackendAuthorization` on missing/invalid auth | `PASS` | `Phase16BrandTypographyTest`, `Phase13RemediationTest`, `FirebaseProjectAddTest` (zero outbound writes) |
| Live production Firebase end-to-end sync | `NOT RUN` | Strictly excluded by policy and blocked on server-side token-exchange endpoint |

---

## 5. Firebase Emulator & Security Verification

| Check | Status | Evidence |
|---|---|---|
| `node scripts/validate-firebase-rules.mjs` | `PASS` | `ALL 18+ FIREBASE RTDB RULE & SERVER-SIDE OWNER BOOTSTRAP POLICY CHECKS PASSED` |
| `bash scripts/run-firebase-emulator-ci.sh` (`demo-nexora`) | `PASS` | `ALL LIVE FIREBASE RTDB EMULATOR RULES TESTS PASSED (42 ASSERTIONS)` — emulator shut down cleanly; no `database-debug.log` left behind |
| `bash scripts/security-gate.sh --skip-git` | `PASS` | Exit code `0` |
| `node --test scripts/test-security-gate.mjs` | `PASS` | `19/19` passed |
| `node --test scripts/test-verify-release-signing.mjs` | `PASS` | `19/19` passed (includes large signed AABs >64KB) |
| Secret / Admin SDK / logging scan on `app/src/main/` | `PASS` | `0` hits for `AIza*`, private keys, `service_role`, Firebase Admin SDK, `Log.*`, `System.out/err`, `printStackTrace` |
| Production Firebase rules & backend untouched | `PASS` | Zero remote writes, zero rule deployments |

---

## 6. Typography, Localization & Branding

| Check | Status | Evidence |
|---|---|---|
| `node scripts/validate-localization.mjs` | `PASS` | `344` canonical translatable keys, `4` plural blocks, `30` locales, `122` allowlisted loanword notices, `0` errors |
| Whole-repo zero-occurrence legacy identity scan | `PASS` | `538` text files scanned (plus filenames), `0` matches |
| Canonical attribution (`Founder & Builder: Shajeduzzaman Enan`) | `PASS` | Verified in `README.md`, default `values/strings.xml`, all 30 locale `about_text` packs (`v1.2`), and `Brand.text()` |
| Script-safe headers, dynamic `EditText`, recycled rows & footer | `PASS` (Robolectric) | `Phase16BrandTypographyTest` (8/8) passed across Latin, Bengali conjuncts, Arabic RTL, mixed scripts, Dark/Light themes |
| On-device visual glyph shaping & font rendering | `NOT RUN` | Requires real Android Emulator or physical handset |
| Minor known localization note | Note | `DashboardDialogs.java` lines 325/341/351 keep `"Show account number"` / `"Hide account number"` in English (tracked as 3 `SetTextI18n` lint warnings; low-risk cosmetic item from Phase 15) |

---

## 7. Regression Suites, Lint, Build & Artifact Hashes

Clean full rebuild executed with `--rerun-tasks --no-daemon --console=plain` (offline Robolectric jar linked into temp dir with cleanup trap): **`BUILD SUCCESSFUL in 2m 8s` (`82 actionable tasks: 82 executed`)**.

### Exact Unit & Robolectric Test Breakdown (`24/24` suites · `159/159` passed · `0` fail · `0` error · `0` skipped)
| Suite | Tests | Fail | Err | Skip |
|---|---:|---:|---:|---:|
| `BrandPolicyTest` | 7 | 0 | 0 | 0 |
| `DesignSystemAndThemeTest` | 7 | 0 | 0 | 0 |
| `EncryptedStorageAndCredentialsRobolectricTest` | 7 | 0 | 0 | 0 |
| `FinalRegressionTest` | 15 | 0 | 0 | 0 |
| `FirebaseProjectAddTest` | 15 | 0 | 0 | 0 |
| `IdentityMigrationTest` | 6 | 0 | 0 | 0 |
| `MultilingualAndLocaleRobolectricTest` | 4 | 0 | 0 | 0 |
| `OwnershipAndIsolationTest` | 7 | 0 | 0 | 0 |
| `Phase13RemediationTest` | 6 | 0 | 0 | 0 |
| `Phase15RemediationTest` | 6 | 0 | 0 | 0 |
| `Phase16BrandTypographyTest` | 8 | 0 | 0 | 0 |
| `Phase232UiAndAnimationTest` | 6 | 0 | 0 | 0 |
| `Phase233AuditTest` | 5 | 0 | 0 | 0 |
| `Phase24LifecycleAndSyncTest` | 9 | 0 | 0 | 0 |
| `Phase25GapClosureTest` | 4 | 0 | 0 | 0 |
| `Phase27UniversalReaderKeyTest` | 7 | 0 | 0 | 0 |
| `Phase28ProductionCertificationTest` | 6 | 0 | 0 | 0 |
| `PrivacyDisclosuresTest` | 3 | 0 | 0 | 0 |
| `ProductionUpgradeVerificationTest` | 5 | 0 | 0 | 0 |
| `ReaderActivationAndDialogTest` | 7 | 0 | 0 | 0 |
| `SmsParserAndPayloadTest` | 5 | 0 | 0 | 0 |
| `SmsParserLocalizationTest` | 3 | 0 | 0 | 0 |
| `SyncAuthorizationAndHttpSentinelTest` | 3 | 0 | 0 | 0 |
| `ThirtyLanguageLocalizationTest` | 8 | 0 | 0 | 0 |
| **Total** | **159** | **0** | **0** | **0** |

### Android Lint (`app/build/reports/lint-results-debug.sarif`)
- **Errors:** `0`
- **Warnings:** `114` (`42` `UnusedResources`, `31` `TypographyEllipsis`, `15` `ApplySharedPref`, `4` `NotifyDataSetChanged`, `4` `Autofill`, `3` `SetTextI18n`, `2` `PluralsCandidate`, `2` `Overdraw`, `2` `MonochromeLauncherIcon`, `1` `AppBundleLocaleChanges`, `1` `BatteryLife`, `1` `ObsoleteSdkInt`, `1` `StaticFieldLeak`, `1` `UseCompoundDrawables`, `1` `NestedWeights`)

### APK Artifacts, Signing & SHA-256 Hashes
| Artifact | Size | SHA-256 | Signing Verification |
|---|---|---|---|
| `app/build/outputs/apk/debug/app-debug.apk` | `8.9M` | `6c128cf0906a3515cb6b38e40b2bc0017dc810fd7b759c0605cc0c9fd377aa19` | `SIGNING_STATUS=DEBUG_SIGNING_VERIFIED` (`v2=true`, DN `CN=Android Debug, O=Android, C=US`, cert SHA-256 `5e5f3816343a462ce572fad10c2c1dc7822c5e841c5b10698e0c2a2066b1d7c0`) |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `390K` | `4ef2eda2c4cd975184823cc90fca546f7b4324c54c5ca7494fe6a96a70afd146` | Built cleanly via `:app:assembleDebugAndroidTest` |

*Note: Fresh `--rerun-tasks` repackaging produced a new archive timestamp hash for `app-debug.apk` while `app-debug-androidTest.apk` hash matched Phase 15/16 byte-for-byte.*

---

## 8. Final Certification Category Summary

| Category | Status |
|---|---|
| Repository baseline & clean Git HEAD verification | `NOT RUN` (`NO_GIT_DIRECTORY`) |
| Code, architecture, brand & zero-occurrence hygiene | `PASS` |
| SMS classification, privacy & project isolation (automated) | `PASS` |
| Offline/online sync contract & fail-closed auth (automated) | `PASS` |
| Firebase RTDB rules (static + live local emulator, 42 assertions) | `PASS` |
| Security gate, secret scan & signing script tests | `PASS` |
| 30-locale validation & typography/script-safety (Robolectric) | `PASS` |
| Full Gradle unit/Robolectric tests, Lint & Debug/AndroidTest APKs | `PASS` |
| Debug APK signature verification (`--allow-debug`) | `PASS` |
| Live Android Emulator / physical-device runtime & visual QA | `NOT RUN` |
| Production Firebase token-exchange backend & live sync | `NOT RUN` |
| Signed production release APK/AAB verification (owner keystore) | `NOT RUN` |

---

## 9. Known Blockers & Owner-Only Actions Before Production Certification

1. **Run live Android Emulator & physical-device QA (`OWNER ACTION REQUIRED`):** Execute `android-emulator-e2e.yml` or install `app-debug.apk` + `app-debug-androidTest.apk` on a KVM-enabled emulator and physical dual-SIM Android handset to verify real SMS broadcasts, IME keyboard resizing, Doze/background persistence, Light/Dark contrast, and visual script shaping across Bengali, Arabic RTL, Indic, CJK, and Latin locales.
2. **Deploy server-side Firebase Reader Key token-exchange backend (`OWNER ACTION REQUIRED`):** Implement and deploy the authenticated HTTPS endpoint that validates Reader Keys server-side and issues scoped `backendProjectId` + Firebase Auth tokens so live sync can run without bypassing `BackendAuthorization`.
3. **Deploy hardened Firebase RTDB rules (`OWNER ACTION REQUIRED`):** After owner backup and client migration review, deploy `firebase/database.rules.json` to production RTDB.
4. **Verify signed release build (`OWNER ACTION REQUIRED`):** Run the release workflow with owner upload keystore secrets (`ANDROID_UPLOAD_*`) matching the pinned `Brand.CERT` SHA-256 and confirm signed APK/AAB verification passes cleanly.
5. **Optional cleanup:** Localize the `"Show account number"` / `"Hide account number"` toggle strings in `DashboardDialogs.java` across all 30 locale packs in a future localization pass.
