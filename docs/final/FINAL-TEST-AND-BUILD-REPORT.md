# FINAL-TEST-AND-BUILD-REPORT.md

তারিখ: 2026-12-19  
Environment: Windows (Git Bash), Node v26.13.0, Python 3.15.2, Android SDK platform 36 + build-tools 36.0.0 (temp install), JDK 21 (temp install; system Java 17 Gradle/Robolectric SDK 36-এর জন্য যথেষ্ট নয়)।

## 1. Executed test ও validation ফলাফল

| # | যাচাই | কমান্ড | ফলাফল |
|---:|---|---|---|
| 1 | Security gate (non-git checks) | `bash scripts/security-gate.sh --skip-git` | **PASS** (exit 0) |
| 2 | Security-gate test suite | `node --test scripts/test-security-gate.mjs` (আগের run) | **19/19 pass** |
| 3 | Localization validator | `node scripts/validate-localization.mjs` | **PASS** — 30 locales, 350 keys, 4 plurals, 0 errors |
| 4 | Migration validator | `node scripts/validate-supabase-migrations.mjs` | **PASS** — 14 policy tests |
| 5 | Firebase rules validator | `node scripts/validate-firebase-rules.mjs` | **PASS** — 18+ checks |
| 6 | PGlite real PostgreSQL integration | `node scripts/test-supabase-pglite.mjs` (আগের run) | **PASS** — PostgreSQL 19.0, PGlite 0.6.0 |
| 7 | Signing verifier regression tests | `ANDROID_SDK_ROOT=<sdk> node --test scripts/test-verify-release-signing.mjs` | **17/17 pass, 0 fail, 0 skipped** (~196s; Windows fix-এর পর) |
| 8 | Java compile (debug main) | `./gradlew :app:testDebugUnitTest` (compile ধাপ) | **PASS** |
| 9 | Unit + Robolectric tests | `./gradlew :app:testDebugUnitTest` | **PASS** — 19 suites, **101 tests, 0 failures, 0 errors, 0 skipped** (7m29s) |
| 10 | Android Lint (debug) | `./gradlew :app:lintDebug` | **PASS** — **0 errors, 147 warnings** (সব severity=Warning; report `app/build/reports/lint-results-debug.txt`) |
| 11 | Debug APK assembly | `./gradlew :app:assembleDebug` | **PASS** — `app/build/outputs/apk/debug/app-debug.apk` (8,301,221 bytes, versionCode 2/1.1, minSdk 24, targetSdk 36, signed debug) |
| 12 | Release Java compilation | `./gradlew :app:compileReleaseJavaWithJavac` | **PASS** |
| 13 | R8 shrinking (release) | `./gradlew :app:minifyReleaseWithR8` | **PASS** — `mapping.txt` 119,668 lines (`app/build/outputs/mapping/release/`) |
| 14 | Debug APK signature/secret verification | `STORE_PASS=android KEY_PASS=android bash scripts/verify-release-signing.sh --apk ... --mapping ... --keystore debug.keystore --alias androiddebugkey --allow-debug` | **PASS** — `SIGNING_STATUS=DEBUG_SIGNING_VERIFIED`, v2 verified; bundled secret scan clean |
| 15 | SHA-256 রেকর্ড | `sha256sum app-debug.apk mapping.txt` | APK `8eacf31e...3bfad330`; mapping `9d1d8d73...288c6b6` |

দ্রষ্টব্য: debug APK-এর জন্য `debug.keystore` সাময়িকভাবে workspace root-এ তৈরি (CI-র মতো `androiddebugkey`/`android`) এবং যাচাই শেষে **মুছে দেওয়া হয়েছে**। `app/build.gradle`-এর `debugConfig` `${rootDir}/debug.keystore` চায়; তাই `.git`/keystore ছাড়া কেউ চাইলে assembleDebug প্রথমে fail করবে — CI `Materialize debug keystore` ধাপে এটি তৈরি করে।

## 2. Test suite বিস্তারিত (19 suites)

| Suite | Tests | Fail/Error/Skip |
|---|---:|---:|
| BrandPolicyTest | 5 | 0 |
| DesignSystemAndThemeTest | 7 | 0 |
| EncryptedStorageAndCredentialsRobolectricTest | 7 | 0 |
| **FinalRegressionTest (নতুন)** | **3** | **0** |
| IdentityMigrationTest | 6 | 0 |
| MultilingualAndLocaleRobolectricTest | 4 | 0 |
| OwnershipAndIsolationTest | 7 | 0 |
| Phase232UiAndAnimationTest | 6 | 0 |
| Phase233AuditTest | 5 | 0 |
| Phase24LifecycleAndSyncTest | 5 | 0 |
| Phase25GapClosureTest | 4 | 0 |
| Phase27UniversalReaderKeyTest | 7 | 0 |
| Phase28ProductionCertificationTest | 6 | 0 |
| ProductionUpgradeVerificationTest | 5 | 0 |
| ReaderActivationAndDialogTest | 6 | 0 |
| SmsParserAndPayloadTest | 4 | 0 |
| SmsParserLocalizationTest | 3 | 0 |
| SyncAuthorizationAndHttpSentinelTest | 3 | 0 |
| ThirtyLanguageLocalizationTest | 8 | 0 |
| **মোট** | **101** | **0 / 0 / 0** |

## 3. Lint warning শ্রেণিবিভাগ (0 errors)

`app/build/reports/lint-results-debug.xml` অনুযায়ী সব 147টি `Warning`:
- TypographyEllipsis 62
- UnusedResources 43
- ApplySharedPref 14
- NotifyDataSetChanged 4
- Autofill 4
- PluralsCandidate 2, ObsoleteSdkInt 2, Overdraw 2, MonochromeLauncherIcon 2, ClickableViewAccessibility 2, UnusedAttribute 1, AppBundleLocaleChanges 1

কোনো Error/High-severity lint issue নেই। `app/build.gradle`-এ `lint { abortOnError false; checkReleaseBuilds false }` থাকায় future error-ও CI gate ভাঙবে না — এটি একটি উন্নতির সুপারিশ (এই ফেজে অপরিবর্তিত)।

## 4. Gradle initial failure ও কারণ

প্রথম Gradle run (offline) ব্যর্থ হয়েছিল শুধু `guava-33.8.0-android.jar` cache না থাকায়; অনলাইন rerun-এ সমাধান হয়েছে। প্রথম combined build (`lintDebug assembleDebug ...`) `:app:validateSigningDebug`-এ ব্যর্থ হয়েছিল `debug.keystore` অনুপস্থিতির কারণে; CI-র মতো debug keystore তৈরি করে পুনরায় চালানো হয়েছে। এগুলো কোড ত্রুটি নয়, পরিবেশ/চেকআউট সীমাবদ্ধতা।

## 5. চালানো হয়নি (unverified)

- Firebase emulator integration (লোকাল `firebase-tools`/emulator চালানো হয়নি; static validator পাস)।
- Signed release APK/AAB with owner certificate (`ANDROID_UPLOAD_*` secrets ও `Brand.CERT` নেই)।
- GitHub Actions live runs (workspace-এ `.git` নেই; prior runs-এর সফলতার দাবি শুধু ডকুমেন্ট-ভিত্তিক)।
- Dependency/vulnerability audit tool (`./gradlew dependencyCheck` ইত্যাদি repo-তে নেই; সরানো হয়নি)।
- Live backend/Supabase/Firebase acceptance ও physical dual-SIM device QA (`FINAL-OWNER-ACTION-CHECKLIST.md`)।
- Windows signing test-এর abort/timeout behavior প্রথমে ধীর environment-এর কারণে হয়েছিল (প্রতিটি keytool/java invocation ~15s Windows scan); 17/17 পূর্ণ run সফল হয়েছে।

## 6. উপসংহার

Repository-local build ও test সব executed ও pass; কোনো test delete/weaken/skip করা হয়নি। বাকি release/live/device যাচাই owner-dependent; সেগুলোকে pass বলে দাবি করা হয়নি।

## Phase 2 update (2026-12-19)

- Unit + Robolectric: **19 suites, 113 tests, 0 failures, 0 errors, 0 skipped** (FinalRegressionTest now has 15 tests).
- PGlite: PASS with new SQL-injection boundary section (PostgreSQL engine 19.0, PGlite 0.6.0).
- Security gate test suite: 19/19 pass. Localization: PASS. Migration validator: PASS (14 policy tests). Firebase rules validator: PASS.
- Lint debug: PASS — 0 errors, 147 warnings. Debug APK: built (8,303,525 bytes). Release javac and R8: PASS (mapping 12,405,531 bytes, 119,774 lines). Gradle combined build exit 0.
- Signing verifier tests: first run failed only because `ANDROID_SDK_ROOT` was unset; rerun with the temp SDK env and results are recorded in `PHASE-2-REGRESSION-REPORT.md`.
