# FINAL-PRODUCTION-READINESS.md

তারিখ: 2026-12-19

## 1. এক নজরে সিদ্ধান্ত

**Production certification: এখনো দেওয়া হয়নি (NOT YET CERTIFIED)।**  
Repository-local engineering কাজ ও তার যাচাই সম্পন্ন; কিন্তু release signing certificate/ secrets, live backend acceptance, physical device QA, upstream Reader-Name/metadata provisioning ও Git/CI baseline owner-এর হাতে বাকি। তাই "100% production-ready" দাবি করা হয়নি।

## 2. Weighted Score (100-এর মধ্যে)

| খাত | ওজন | স্কোর | ওজন×স্কোর | ভিত্তি |
|---|---:|---:|---:|---|
| A. Repository-local engineering completion | 40% | 94/100 | 37.6 | ৫টি কোড/টেস্ট ফিক্স + ডক সংশোধন; 101/101 tests; lint 0 errors; R8/debug APK/verify pass; security gate pass। 147টি warning ও ছোট ডক drift-এর জন্য ৬ পয়েন্ট কর্তন |
| B. Security & contract posture (repo-local) | 15% | 88/100 | 13.2 | payment-only, encryption, RLS, atomic key, fail-closed; `Brand.CERT` ফাঁকা ও upstream helper gap-এর জন্য কর্তন |
| C. Test, build & CI script automation | 15% | 92/100 | 13.8 | সব script ও Gradle ধাপ চালিত; Firebase emulator local ও remote CI run অ-যাচাইকৃত |
| D. External production acceptance | 30% | 20/100 | 6.0 | live backend, signed release with owner cert, physical device QA, live RLS/RTDB — কোনোটিই প্রমাণিত নয় |
| **মোট** | **100%** | | **70.6 ≈ 71/100** | |

Interpretation: 71/100 = শক্তিশালী repository-local ভিত্তি, কিন্তু production-এ যাওয়ার আগে বাধ্যতামূলক owner actions বাকি।

## 3. A. Repository-local engineering completion (94/100)

সম্পন্ন ও প্রমাণিত:
- Payment-only SMS pipeline, ownership/isolation, encryption, sync/retry/reauth, migration/RLS/key lifecycle, 30-language localization, debug APK build, release javac + R8, signing verifier tests (17/17)।
- এই ফেজে ফিক্স: signing test Windows batch invocation; activation metadata fabrication removal; `schema_version` default 0; pre-007 consume RPC backward compatibility; Supabase 401 → `REAUTH_REQUIRED` block; 3টি regression test।
- Executed ফলাফল: 101 tests/19 suites, 0 failure/error/skip; lint 0 error, 147 warning; security gate, localization, migration, Firebase rule validator ও PGlite pass।

## 4. B. Security posture (repo-local, 88/100)

- কোনো known critical/high repository-local vulnerability নেই (security gate + lint + static review)।
- `AndroidKeyStoreCipher` AES-256-GCM, encrypted credentials/SMS, allowBackup=false, cleartext=false, exported component নিয়ন্ত্রণ, permission allowlist।
- Fail-closed: missing `reader_name`, missing `Brand.CERT`, wrong project, revoked device, 401 reauth, replay/cross-project deny।
- কর্তনের কারণ: `Brand.CERT` ফাঁকা থাকায় signed release অ্যাপ sync করবে না; Key-Gen `_update_key_row`-এ internal allowlist নেই (upstream, বর্তমান caller literal-নিরাপদ); lint gate `abortOnError false`।

## 5. C. Test/build/CI automation (92/100)

- সব CI ধাপের স্ক্রিপ্ট লোকালি চালানো গেছে (security gate `--require-git` ছাড়া, Firebase emulator ছাড়া, owner-signed release ছাড়া)।
- কর্তন: Firebase emulator local run নেই; `.git` না থাকায় remote CI/branch/HEAD verify নেই; dependency vulnerability scanner আলাদা নেই।

## 6. D. External production acceptance (20/100)

- 20 পয়েন্ট শুধু repository-local rehearsal ও CI workflow সঠিক থাকার জন্য; live Supabase/Key-Gen/Firebase, owner-signed APK/AAB, Brand.CERT pin verify, physical dual-SIM QA কোনোটিই সম্পন্ন হয়নি।

## 7. C. Owner-dependent blockers (সম্পূর্ণ তালিকা)

`FINAL-OWNER-ACTION-CHECKLIST.md`-এ বিস্তারিত; সংক্ষেপে:
1. GitHub signing secrets ৪টি (`ANDROID_UPLOAD_KEYSTORE_BASE64`, `ANDROID_UPLOAD_STORE_PASSWORD`, `ANDROID_UPLOAD_KEY_ALIAS`, `ANDROID_UPLOAD_KEY_PASSWORD`)।
2. আসল upload certificate-এর SHA-256 `Brand.CERT`-এ pin।
3. Git commit/CI run/CodeQL baseline নিশ্চিত করা (`.git` নেই)।
4. Live backend acceptance (Supabase migration apply, Key-Gen activate/heartbeat/status/revoke, Firebase RTDB/RLS, cross-project, replay, network recovery)।
5. Physical dual-SIM device QA (SIM switch, unknown SIM, Doze, reboot, network loss, permission revoke)।
6. `nexora_reader_keys.reader_name` provisioning।
7. Key-Gen upstream (পৃথক read-only repo): activation response-এ identity metadata, `_update_key_row` allowlist, `reader_keys` vs `nexora_reader_keys` reconciliation।

## 8. D. Remaining defects / warnings

- Lint warnings 147 (TypographyEllipsis 62, UnusedResources 43, ApplySharedPref 14, অন্যান্য) — functional নয়।
- `lint { abortOnError false }` ভবিষ্যতে error লুকাতে পারে — CI-তে `abortOnError true` করা সুপারিশ।
- `Migration 007`-এর পরে live Supabase-এ PostgREST schema cache reload নিশ্চিত করা দরকার।
- Key-Gen activation response-এ `reader_name`/metadata না থাকায় Key-Gen পথে canonical identity অসম্পূর্ণ (Android fail-closed)।
- Firebase emulator results local-এ reproduce করা হয়নি (CI-নির্ভর)।
- `Baseline commit` SHA (64 hex) Git SHA-1 নয়; owner-কে প্রকৃত commit SHA নিশ্চিত করতে হবে।

## 9. E. Actual final production readiness

| প্রশ্ন | উত্তর |
|---|---|
| Repository-local কোড production-quality? | হ্যাঁ, শর্তসাপেক্ষে — সব executed check pass |
| Owner ছাড়া signed release তৈরি সম্ভব? | না |
| Owner actions ছাড়া live backend-এ নিরাপদে চালানো যাবে? | না — `Brand.CERT` empty থাকায় signed release-এ sync fail-closed; debug build production-এ ব্যবহার নিষিদ্ধ |
| Physical device QA ছাড়া telephony আচরণ প্রমাণিত? | না |
| চূড়ান্ত production-ready? | **না — 71/100, owner actions সাপেক্ষে conditional** |

Owner checklist-এর A–F সম্পন্ন হলে এবং live acceptance + device QA রেকর্ড হলে production certification পুনরায় মূল্যায়ন করা যাবে।

## Phase 2 update (2026-12-19) — updated weighted score

| Area | Weight | Score | Weighted | Basis |
|---|---:|---:|---:|---|
| A. Repository-local engineering completion | 40% | 96/100 | 38.4 | Strict contract/schema/auth closure, 113 tests pass, lint 0 errors (147 warnings), build/R8 pass, PGlite SQLi boundary tests pass |
| B. Security & contract posture (repo-local) | 15% | 91/100 | 13.65 | Fail-closed metadata/schema/auth, SQLi boundary tests pass; `Brand.CERT` empty, lint gate `abortOnError false`, upstream `_update_key_row` gap |
| C. Test, build & CI script automation | 15% | 93/100 | 13.95 | All local checks executed and pass; no `.git` / remote CI; no separate dependency scanner |
| D. External production acceptance | 30% | 20/100 | 6.0 | Unchanged: no live backend acceptance, no owner-signed release, no physical device QA |
| **Total** | **100%** | | **72.0 ≈ 72/100** | |

Production certification is still **NOT GIVEN**. The score rises only for repository-local fixes. External owner blockers dominate the remaining gap. Details: `PHASE-2-REGRESSION-REPORT.md`.
