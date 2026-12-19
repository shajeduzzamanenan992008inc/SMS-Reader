# COMPLETE-REPOSITORY-INVENTORY.md

তারিখ: 2026-12-19  
Workspace: `D:\FTP\SMS-Reader`  
প্যাকেজ: `com.omega.nexora`  
অ্যাপ: `NexOra-SMS-Reader` (versionCode 2, versionName 1.1)

## 1. মোট ফাইল

`.gradle/`, `app/build/`, `build/` Build output বাদ দিয়ে workspace-এ মোট **457** ফাইল আছে।
এর মধ্যে এই ফেজে নতুন যোগ করা regression test: `app/src/test/java/com/omega/nexora/FinalRegressionTest.java` (1 ফাইল)।
মূল baseline (এই ফেজের আগে) ছিল **456** ফাইল। Mission-এ উল্লেখিত 562 সংখ্যা এই workspace snapshot-এর সাথে মেলে না।

## 2. ডিরেক্টরি অনুযায়ী হিসাব

| ডিরেক্টরি | ফাইল সংখ্যা | বিষয় |
|---|---:|---|
| root | 12 | `build.gradle`, `settings.gradle`, `gradle.properties`, `gradlew`, `gradlew.bat`, `README.md`, `README-usage.md`, `SECURITY.md`, `CODE_OF_CONDUCT.md`, `LICENSE`, `SMS-READER-PACKAGE-VALIDATION.json`, `.gitignore` |
| `app/` | 194 | `build.gradle`, `proguard-rules.pro`, Java source/test, resource, Room schema |
| `android/` | 33 | Play Store icon source/export assets |
| `assets/` | 35 | README/branding/image/GIF assets |
| `docs/` | 151 | আগের phase রিপোর্ট (এই ফেজের ১২টি নতুন ডকুমেন্ট যোগে 163 হবে) |
| `firebase/` | 3 | `database.rules.json`, `firebase.json`, `bootstrap/provisionProjectOwner.mjs` |
| `gradle/` | 2 | wrapper jar + properties (Gradle 9.3.1) |
| `scripts/` | 14 | security gate, signing verifier, localization, migration, PGlite, Firebase emulator script |
| `supabase/` | 7 | ৭টি migration SQL |
| `.github/` | 4 | ৩টি workflow + root CA/codeowners? |

## 3. Java উৎস

- Main source: **51** ফাইল, মোট 13,411 লাইন (`app/src/main/java/com/omega/nexora/`).
- Test source: **19** ফাইল (18 baseline + `FinalRegressionTest.java`), 101টি `@Test` মেথড।
- বড় ফাইল: `MainActivity.java` (1,801), `ReaderActivation.java` (1,275), `DashboardDialogs.java` (831), `Store.java` (721), `Sync.java` (700+), `Api.java` (589), `Projects.java` (604)।

মূল কম্পোনেন্ট:
- Activation/contract: `ReaderActivation`, `Api`, `BackendAuthorization`, `SupabasePoolerConfig`, `SupabaseAuthManager`, `HttpError`.
- Local security: `AndroidKeyStoreCipher`, `CryptoEngine`, `IntegritySeal`, `Brand`, `SmsRedactor`, `LocalCleanupManager`.
- Storage/data: `Store`, `NexoraDatabase`, `SmsDao`, `SmsEntity`, `CleanupAuditEntity`, `ProjectTombstoneEntity`, `Sms`, `Project`, `Projects`, `Prefs`.
- Sync/routing: `Sync`, `SyncWorker`, `SyncScheduler`, `KeepAliveService`, `BootReceiver`, `SmsReceiver`, `SmsInbox`, `ProjectRouter`, `SimSlot`, `PaymentPayload`.
- SMS parsing/scope: `SmsParser`, `SmsScopePolicy`.
- UI/i18n: `MainActivity`, `DashboardDialogs`, `DashboardFilter`, `LocaleManager`, `ThemeManager`, `NexoraTypography`, `MotionHelper`, `GlowStyleHelper`, `Ui`, custom views, dialogs.

## 4. Resource

- মোট `app/src/main/res` ফাইল: **119**।
- `values*` ফোল্ডার: 33 (default, night, v31 + 30 ভাষা)।
- layout 8, drawable 32, menu 1, xml 1, anim 4, color 4, font 2, adaptive icon mipmap ডিরেক্টরি 2+2, এবং ঘনত্বভিত্তিক mipmap PNG।
- ভাষা: ar, bn, de, en, es, fa, fr, gu, hi, in, it, ja, ko, mr, ms, ne, nl, pl, ps, pt, ru, si, sw, ta, th, tr, ur, vi, zh-rCN, zh-rTW (মোট 30)।

## 5. Room schema

- `NexoraDatabase` version **2** (`NexoraDatabase.java:18`)।
- Schema JSON: `app/schemas/com.omega.nexora.NexoraDatabase/1.json`, `2.json` — version 2-এর সাথে মেলে।
- নোট: আগের কিছু ডকুমেন্টে "Room v3" লেখা আছে; প্রকৃত কোড ও schema অনুযায়ী এটি **v2**। এই ডকুমেন্ট discrepancy রিপোর্ট করে।

## 6. Database migration (৭টি)

1. `202611230001_nexora_projects_and_memberships.sql`
2. `202611230002_nexora_payments_project_scoped_rls.sql`
3. `202611230003_legacy_body_column_quarantine.sql`
4. `202611230004_nexora_owner_bootstrap_and_isolation_hardening.sql`
5. `202612170005_nexora_one_time_reader_keys_and_batch_sync.sql`
6. `202612180006_nexora_schema_init_identity_and_payment_fields.sql`
7. `202612180007_nexora_preflight_identity_and_deep_schema.sql`

## 7. Firebase

- `firebase/database.rules.json`: `/projects/$projectId/payments/$trx`-এর জন্য authenticated, project-scoped rules; legacy absolute `/readers` root path blocked।
- `firebase/bootstrap/provisionProjectOwner.mjs`: server-side owner bootstrap helper।
- `firebase/firebase.json`: emulator config।

## 8. GitHub workflows

- `.github/workflows/android-ci.yml` — security gate, Firebase emulator, migration validator, PGlite, signing verifier tests, unit tests, lint, debug APK, release javac + R8, signature verify।
- `.github/workflows/android-release.yml` — owner secrets check, ephemeral keystore, unit tests, signed APK/AAB, verifier, checksums, cleanup।
- `.github/workflows/codeql.yml` — actions, java-kotlin, javascript-typescript।

## 9. Scripts

14টি ফাইল। উল্লেখযোগ্য: `security-gate.sh`, `verify-release-signing.sh`, `test-verify-release-signing.mjs`, `validate-localization.mjs`, `validate-supabase-migrations.mjs`, `test-supabase-pglite.mjs`, `validate-firebase-rules.mjs`, `run-firebase-emulator-ci.sh`, `test-firebase-emulator.mjs`, `filter-public-assets.mjs`, `lib/check-executable-sms-refs.mjs`।

## 10. Baseline limitation

এই workspace-এ `.git` ডিরেক্টরি নেই। তাই branch, HEAD SHA, remote ও tracked-file তালিকা সরাসরি যাচাই করা যায়নি। এগুলো GitHub remote থেকে যাচাই করতে হবে (দেখুন `BASELINE-VERIFICATION.md`)।

## Phase 2 update (2026-12-19)

- `docs/final/` now has **17 files**: the 12 Phase 1 documents (updated with Phase 2 notes) + `PHASE-2-CONTRACT-AUDIT.md`, `PHASE-2-SQL-SECURITY-AUDIT.md`, `PHASE-2-SUPABASE-AUTH-VERIFICATION.md`, `PHASE-2-SCHEMA-COMPATIBILITY.md`, `PHASE-2-REGRESSION-REPORT.md`.
- Total project files (excluding build outputs): 474.
- Phase 2 source/test/script files changed: `ReaderActivation.java`, `Sync.java`, `Projects.java`, `FinalRegressionTest.java`, `Phase24LifecycleAndSyncTest.java`, `ProductionUpgradeVerificationTest.java`, `Phase28ProductionCertificationTest.java`, `scripts/test-supabase-pglite.mjs`.
