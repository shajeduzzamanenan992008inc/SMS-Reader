# FINAL-SECURITY-CERTIFICATION.md

তারিখ: 2026-12-19  
Scope: Android reader app (`app/`), scripts, Supabase migrations, Firebase rules।

## 1. SMS privacy (Payment-only)

- `SmsScopePolicy`: শুধু `PAYMENT_ONLY`; non-payment SMS কখনো queue বা upload হয় না।
- `SmsParser`: bKash, Nagad, Rocket-এর payment confirmation pattern; OTP/PIN/password/auth/promo/failed/ambiguous reject।
- `SmsRedactor`: sensitive OTP/auth বাদ; parser ব্যর্থ হলে raw SMS store বা log হয় না।
- Log/Lint: `security-gate.sh` raw SMS logging ও `Log.*` PII নিয়ম যাচাই করে — PASS।
- সীমাবদ্ধতা: SMS parser হিউরিস্টিক; নতুন provider/ভাষার বার্তা যোগ হলে test ও pattern আপডেট প্রয়োজন।

## 2. Encryption ও credential সুরক্ষা

- `AndroidKeyStoreCipher`: AndroidKeyStore-এ AES-256-GCM key, randomized IV, authenticated tag যাচাই।
- `Projects`: Supabase/URL/token/reader credential encrypted SharedPreferences-এ; `authToken=""` + `requiresReauth` 401-এর পর।
- `Store`: SMS row-এর সংবেদনশীল field encrypted; `NexoraDatabase` SQLCipher/Android Keystore-backed helper (`EncryptedStorageAndCredentialsRobolectricTest`)।
- কোনো hardcoded key/secret source-এ নেই (security gate secrets scan)।
- `IntegritySeal`: tamper/root/integrity সংকেত fail-closed (`IntegritySeal.java`)।

## 3. Android platform security

- `AndroidManifest.xml`: `allowBackup=false`, `usesCleartextTraffic=false`; permission allowlist (security gate); exported `MainActivity` (intent filter) ও `SmsReceiver` (`android:permission="android.permission.BROADCAST_SMS"` — শুধু system পাঠাতে পারে); `BootReceiver exported=false`; `KeepAliveService` foreground service `specialUse` + `FOREGROUND_SERVICE_SPECIAL_USE`।
- `SmsReceiver` শুধু `SMS_RECEIVED` + `BROADCAST_SMS` permission-এ protected।
- Network: `DeviceId`, TLS standard; `SupabasePoolerConfig` URL যাচাই ও secret scrub।

## 4. Database security

- ৭টি migration-এ সব SECURITY DEFINER function `SET search_path = pg_catalog, public` (মূল 0001-এর function গুলো 0004-এ redefine করা; verify script এটি চেক করে)।
- `nexora_reader_keys` ও payment tables-এ project-scoped RLS; anon execute revoked, authenticated-only RPC grants; key consume atomic one-time (`FOR UPDATE`, consumed_at, device binding)।
- PGlite real PostgreSQL 19.0-এ RLS/isolation/consume race/revocation/idempotency assertion পাস।

## 5. Signing ও release security (repository side)

- `verify-release-signing.sh`: APK/AAB signature, keystore match, debug cert rejection (`--allow-debug` ছাড়া), R8 mapping non-empty, sha256, bundled secret scan।
- `test-verify-release-signing.mjs`: ১৭টি security regression test; Windows fix-এর পর **17/17 pass**।
- Owner prerequisites pending:
  - ৪টি release secrets অনুপস্থিত → signed release build CI-তে fail।
  - `Brand.CERT` ফাঁকা → release APK-এ sync fail-closed; owner-এর upload certificate SHA-256 পিন করতে হবে।

## 6. Security-gate ফলাফল

```
SECURITY GATE PASSED: Java source, manifest allowlist, secrets, logging, encryption, isolation, and raw SMS privacy checks clean.
```

`--skip-git` ব্যবহার করা হয়েছে কারণ workspace-এ `.git` নেই; CI-তে `--require-git` চালিত হবে।

## 7. বর্তমান ঝুঁকি ও সীমাবদ্ধতা

| Severity | বিষয় | অবস্থা |
|---|---|---|
| Critical | কোনো critical দেখানো gap নেই | — |
| High | Release certificate pin ফাঁকা | OWNER; অ্যাপ fail-closed, তাই data leak নেই; তবু release-ready নয় |
| High | Release signing secrets অনুপস্থিত | OWNER |
| Medium | Supabase/Key-Gen/Firebase live integration প্রমাণ নেই | OWNER |
| Medium | Android lint arbitrary warnings | `abortOnError false`; রিপোর্টে warning số উল্লেখ থাকবে |
| Medium | Key-Gen `_update_key_row` helper-এ defense-in-depth allowlist নেই | UPSTREAM; বর্তমান caller literal-নিরাপদ |
| Low | Physical device telephony behavior | OWNER QA |

Certification verdict: repository-local security posture **conditional pass**; উৎপাদনের চূড়ান্ত security certification owner actions সাপেক্ষে।

## Phase 2 update (2026-12-19)

- Security gate (`--skip-git`) passes; security-gate regression suite 19/19 passes.
- New PGlite SQL boundary tests pass for SQL-like keys, malicious project names, malicious device ids, oversized keys, empty device ids, and NULL inputs; catalog and payment rows remain intact.
- Audit of Key-Gen `_update_key_row` found no unsafe current caller, but the helper accepts a raw SQL SET fragment (upstream boundary gap; cannot be modified in the read-only repo).
- No known repository-local critical/high vulnerability was found. `Brand.CERT` is still empty; `lint { abortOnError false }` remains. Details: `PHASE-2-SQL-SECURITY-AUDIT.md`.
