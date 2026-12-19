# FINAL-REPOSITORY-AUDIT.md

তারিখ: 2026-12-19  
Scope: `D:\FTP\SMS-Reader` (workspace snapshot, no `.git`)

## 1. Build ও app identity

- `app/build.gradle`: namespace `com.omega.nexora`, applicationId `com.omega.nexora`, compileSdk 36, minSdk 24, targetSdk 36, versionCode 2, versionName "1.1"।
- AGP 9.1.1, Gradle wrapper 9.3.1, Java source/target 17, JDK 21 দিয়ে unit/Robolectric test চালানো হয়েছে (CI-র মতো)।
- Dependencies: appcompat 1.7.0, material 1.12.0, recyclerview 1.3.2, room 2.7.0, work 2.10.0। Test: junit 4.13.2, robolectric 4.16.1, androidx.test core 1.6.1, room-testing, work-testing।
- Room database version **2**; schema JSON 1 ও 2 আছে।
- Lint config: `abortOnError false`। এটি দুর্বল নয়নীতি নয়, তবে lint warning গুলো failure করবে না; CI log আলাদা যাচাই করতে হবে।

## 2. Code health

- কোনো `TODO`/`FIXME`/`XXX`/`HACK` চিহ্ন `app/src/main/java`, `scripts`, `supabase`, `firebase`-এ পাওয়া যায়নি।
- Duplicate/unused class: static search-এ সন্দেহজনক dead code পাওয়া যায়নি; সব ৫১টি Java ফাইল কম্পোনেন্ট-ভিত্তিক ও ব্যবহৃত (test-এও cover করা)।
- `SmsScopePolicy` শুধু `PAYMENT_ONLY` allow করে; `ALL_ELIGIBLE_SMS` code path নেই (따라서 générale SMS upload অসম্ভব)।
- `SmsInbox` system inbox পড়লেও প্রতিটি SMS `Sync.ingest`-এ যায়, যেখানে `SmsRedactor.isSensitiveOtpOrAuth` ও `SmsParser.provider/parse/isValidForQueue` ফিল্টার করে; unsupported/non-payment কিছুই store/upload হয় না।

## 3. এই ফেজে আবিষ্কৃত ও সমাধানকৃত ত্রুটি

1. `scripts/test-verify-release-signing.mjs`: Windows-এ `.bat` spawn `EINVAL` → cmd.exe wrapper। আগে test fail, এখন 17/17 pass।
2. `ReaderActivation.activateViaNexoraPlatform`: সার্ভার না দেওয়া key metadata বানিয়ে নেওয়া → fabrication বাদ।
3. `ReaderActivation.activateViaSupabaseRpc`: `schema_version` ডিফল্ট 6 → 0।
4. `ReaderActivation`: pre-0007 server-এ 4-arg consume RPC call → preflight সফল হলেই 4th arg পাঠানো।
5. `Sync` + `Projects`: Supabase 401-এ পুনঃপ্রমাণীকরণ বাধ্যতামূলক।
6. ডক discrepancy: Room version v2 (v3 নয়)।

## 4. আগের রিপোর্টের সাথে অমিল

- `docs/phase-2.8/FINAL-100-PERCENT-ACCEPTANCE.md`-তে score 88/100 এবং 98 tests উল্লেখ; এই ফেজে 19টি test class ও 101+ `@Test` মেথড (নতুন ৩টি সহ) পাওয়া যায়। পুরোনো সংখ্যাটি সেই সময়ের baseline; বর্তমান সংখ্যা `FINAL-TEST-AND-BUILD-REPORT.md`-এ।
- উক্ত ডকুমেন্টে "Room v3" উল্লেখ ভুল; কোডে `version = 2`।
- Phase 2.8-এ `room-testing` schema version 3? Test `ProductionUpgradeVerificationTest` schema_version 6 ও 7 মক ব্যবহার করে; DB migration 007-এর project schema_version 7 ডিফল্ট। Room DB-এর version এর সাথে project-এর `schema_version` আলাদা — বিভ্রান্তি এড়াতে হবে।

## 5. Documentation vs implementation

- Project creation dialog ঠিক ৩টি ইনপুট: `etPName` (Project Name), `etPUrl` (Database URL), `etPKey` (Reader Key); provider selector নেই (`dialog_project.xml`, `MainActivity.showProjectDialog`)।
- Reader app-এ admin/deployment UI নেই।
- 30টি ভাষা resource packs ও validator পাস।
- Brand credit: `Brand.CERT` ফাঁকা; release build-এ এটি fail-closed করবে — OWNER action প্রয়োজন।

## 6. উপসংহার

Repository-local কোড গুণমান মোটামুটি ভালো এবং আগের phase-গুলোতে hardening করা। এই ফেজে ৫টি কোড/টেস্ট ত্রুটি ও ১টি ডকু discrepancy সংশোধন করা হয়েছে। Production readiness এখনো owner secrets, release certificate pin, live backend ও physical device QA-এর ওপর নির্ভরশীল।

## Phase 2 update (2026-12-19)

- Phase 2 found and fixed repository-local defects across token re-authentication, 403/429 handling, schema-version enforcement, preflight capability detection, identity matching, and consumed-key marker ordering. Files changed: `ReaderActivation.java`, `Sync.java`, `Projects.java`, 4 test files, `scripts/test-supabase-pglite.mjs`, and `docs/final/`.
- No new features were added. No reference repository files were changed. No tests were deleted or weakened.
- Weighted score updated from 71 to **72/100**; production certification remains **not given**. Details: `PHASE-2-REGRESSION-REPORT.md`.
