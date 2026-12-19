# FINAL-CI-CD-CERTIFICATION.md

তারিখ: 2026-12-19  
প্রমাণ সীমা: এই workspace-এ `.git` নেই; তাই GitHub Actions-এর live run এই মেশিন থেকে দেখা যায়নি। নিচে workflow ফাইল পর্যালোচনা, স্থানীয়ভাবে চালানো ধাপগুলোর ফলাফল ও owner blocker তালিকা।

## 1. `android-ci.yml`

পর্যালোচনা:
- Permissions `contents: read`; concurrency group আছে।
- JDK 21 (Robolectric SDK 36 bytecode requirement) ও Node 20।
- Gradle wrapper validation।
- Security gate `--require-git`, security-gate tests, localization validator।
- Firebase CLI pinned `firebase-tools@15.35.0`; emulator suite।
- Migration invariant validator ও PGlite integration।
- Signing verifier regression suite।
- `./gradlew :app:tasks`, unit tests, lint, assembleDebug, release javac + R8, debug APK signature verify।
- artifact upload 14 days; reports/apk/mapping/checksums।

স্থানীয়ভাবে চালানো:
- `node scripts/test-security-gate.mjs`: **19/19 pass** (আগের run-এ)।
- `bash scripts/security-gate.sh --skip-git`: PASS।
- `node scripts/validate-localization.mjs`: PASS (30 locales, 350 keys, 4 plurals, 0 errors)।
- `node scripts/validate-firebase-rules.mjs`: PASS।
- `node scripts/validate-supabase-migrations.mjs`: PASS।
- `node scripts/test-supabase-pglite.mjs`: PASS (PostgreSQL 19.0, PGlite 0.6.0)।
- `node --test scripts/test-verify-release-signing.mjs`: **17/17 pass** (Windows fix-এর পর)।
- `./gradlew :app:testDebugUnitTest` ও অন্যান্য Gradle ধাপ: `FINAL-TEST-AND-BUILD-REPORT.md` দেখুন।

চালানো হয়নি (স্থানীয় সীমাবদ্ধতা):
- Firebase emulator (`firebase-tools` install/live emulator) — CI-তে চলে; prior রিপোর্ট অনুযায়ী CI green।
- `--require-git` ধাপ (`.git` নেই)।

## 2. `android-release.yml`

- প্রথম ধাপে ৪টি secret নেই থাকলে `RELEASE_SIGNING_NOT_CONFIGURED` দিয়ে fail করা হয় — এটাই বর্তমান release failure-এর মূল কারণ (owner secret অনুপস্থিত)।
- Ephemeral keystore `$RUNNER_TEMP`-এ 600 permission-এ তৈরি, `keytool -list` যাচাই, alias check, শেষে `shred`/`rm` cleanup `if: always()`।
- Unit tests তারপর signed APK/AAB build (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` env থেকে)।
- `verify-release-signing.sh` APK/AAB certificate keystore-এর সাথে মেলায়, mapping/sha256 checksum করে, archive-এ secret scan করে।
- জ্ঞাত gap: workflow `Brand.CERT` ফাঁকা থাকা ধরতে পারে না। Release APK-তে `Brand.CERT` পিন না থাকলে অ্যাপ fail-closed হবে। এটি release pipeline-এ একটি pre-flight check হিসেবে যোগ করা উচিত; এই ফেজে owner certificate SHA-256 ছাড়া সঠিক value বসানো সম্ভব নয় (ভুয়া মান নিষিদ্ধ)।

## 3. `codeql.yml`

- Matrix: `actions`, `java-kotlin`, `javascript-typescript`, build-mode none; সাপ্তাহিক schedule ও push/PR main। Prior রিপোর্ট অনুযায়ী successful। পরিবর্তন করা হয়নি।

## 4. CI/CD verdict

- Workflow configuration সঠিক ও গোপনীয়তা-সচেতন।
- Repository-local scripts ও একটি বাস্তব Windows fix যাচাইকৃত।
- Signed release workflow **owner secrets ছাড়া চালানো অসম্ভব**; তাই "release signing verified with owner's real certificate" দাবি করা হচ্ছে না।

## Phase 2 update (2026-12-19)

- No GitHub Actions workflow was changed. Local CI-equivalent checks were re-run: unit tests, lint, debug build, release javac, R8, PGlite, security gate + its 19-test suite, localization, migrations, Firebase rules, signing tests. Results are in `PHASE-2-REGRESSION-REPORT.md`.
- Remote CI, live `.git` operation, and owner-signed release still cannot be verified in this workspace (no `.git`, no owner secrets). This remains an external blocker.
