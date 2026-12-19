# Phase 12 — Security Verification

**অবস্থা: offline/static controls যাচাই হয়েছে; production security certification নয়।** কোনো production Firebase access/write, live backend sync, Reader Key use, raw/private SMS, deployment, release signing বা secret পরিবর্তন করা হয়নি।

## Security boundary ও পরিবর্তন

- Payment-only classification এখনও OTP/PIN/authentication/personal SMS reject করে; ambiguous direction-ও fail-closed।
- Unknown SIM-এ payment স্থানীয়ভাবে `UNASSIGNED` হতে পারে, কিন্তু SIM-bound project-এ fallback হয় না এবং upload queue-তে ঢোকে না। একাধিক project match হলে `AMBIGUOUS`; কোনো arbitrary owner দেওয়া হয় না।
- `BackendAuthorization`, Reader Key validation, authenticated/scoped API contract, offline local storage এবং encrypted Room/vault policy অপরিবর্তিত। নতুন test project-এ backend credentials নেই; sync authorization অবশ্যই deny হওয়ার কথা।
- Receiver-এর multipart segment-এ sender mismatch হলে body reject হয়; raw SMS body/OTP/PIN log বা payload-এ যোগ করা হয়নি।
- Reference-এর plaintext `SharedPreferences`, multi-project routing ও direct Firebase credential flow কপি করা হয়নি।

## Executed security evidence

| Check | ফল |
|---|---|
| `node --test scripts/test-security-gate.mjs` | **PASS**, 19/19 — secret/body leak, permissions, project isolation, plaintext credential ও public asset policy regression cases |
| `node scripts/validate-firebase-rules.mjs` | **PASS**, 18+ static rules/bootstrap assertions |
| `node scripts/test-supabase-pglite.mjs` | **PASS**, isolated PostgreSQL/PGlite migration, RLS, one-time key, isolation ও injection-boundary assertions |
| `node scripts/validate-supabase-migrations.mjs` | **PASS**, migration invariants |
| `node --test scripts/test-verify-release-signing.mjs` | **চালানো যায়নি**: test Android SDK খুঁজে পায়নি |
| Firebase Emulator rules suite | static অংশ **PASS**; emulator assertions **চালানো যায়নি**: Firebase CLI Java 21+ চায়; current Java 17 |

`Brand.java`-তে `CERT` খালি রয়েছে। বর্তমান code অনুযায়ী debug build intended debug policy-তে চলতে পারে; non-debuggable release build-এ বৈধ production certificate fingerprint না থাকলে `Brand.valid()` fail-closed করবে। Certificate policy দুর্বল বা bypass করা হয়নি।

## অবশিষ্ট ঝুঁকি ও owner action

Java 21 + Android SDK দিয়ে release-signing suite, Android tests ও Firebase emulator suite চালাতে হবে। Release owner-কে অনুমোদিত release signing certificate-এর SHA-256 fingerprint `Brand.CERT`-এ configure করে release artifact verifier চালাতে হবে—fingerprint/keystore secret repository বা রিপোর্টে প্রকাশ করা যাবে না। এরপর isolated authorized test backend-এ retry/idempotency ও queue recovery E2E প্রমাণ করতে হবে; production credentials বা real SMS নয়। বর্তমান প্রমাণে কোনো compliance/security certification বা end-to-end production readiness দাবি করা হচ্ছে না।
