# Phase 12 — SMS Functional Parity

**অবস্থা: অসম্পূর্ণ; acceptance-এর জন্য Android runtime evidence বাকি।** Reference archive `SMSREADER_v1.2.zip`-কে functionality study-র baseline হিসেবে ব্যবহার করা হয়েছে; NexOra-র `com.omega.nexora` architecture ও security controls authoritative রাখা হয়েছে।

## Root cause ও পরিবর্তন

| Root cause | আগে | এখন |
|---|---|---|
| `SmsReceiver` PDU-র SMS timestamp বাদ দিয়ে `Sync.handle`-এর processing-time overload ডাকত; absent SIM attribution-ও receiver envelope-এ explicit unknown ছিল না। | receive/processing delay-এ timestamp বদলাত; absent SIM metadata project-routing boundary পর্যন্ত স্পষ্টভাবে অনুপস্থিত থাকত না। | PDU timestamp নেওয়া হয়; invalid হলে fallback। absent SIM attribution `IncomingSms.slot == null` থাকে এবং `Sync`-এর compatibility overload শুধু routing boundary-তে existing unknown sentinel প্রয়োগ করে। |
| Multipart segment-এর sender এক কি না যাচাই হতো না। | ভিন্ন sender বা ফাঁকা segment-সহ body গ্রহণের ঝুঁকি ছিল। | সব segment-এর sender প্রথম sender-এর সঙ্গে মেলাতে হয়; mismatch বা খালি body reject হয়। |
| Parser ordered first-match-এ conflicting credit/debit cue উপেক্ষা করত; generic confirmation-কে direction ছাড়া CREDIT হিসেবে ধরত। | ambiguous payment ভুল classification পেতে পারত। | credit ও debit দুই cue থাকলে, এবং directionহীন generic confirmation হলে, parser reject করে। |
| `Sync.handle` ingestion ব্যর্থ/duplicate হলেও `flushLocked` চেষ্টা করত। | অগ্রহণযোগ্য SMS-এর কারণে অপ্রয়োজনীয় sync cycle চলতে পারত। | `ingest()` false হলে return; গ্রহণ করা payment-ই scheduler ও flush পায়। |

`ProjectRouter`-এর exactly-one-owner নিয়ম, unknown SIM-এ SIM-specific project না বাছা, `Store`-এর transaction-ID dedupe, encrypted local persistence এবং authenticated/scoped sync অপরিবর্তিত। Unknown SIM-এর বৈধ payment স্থানীয়ভাবে `UNASSIGNED` থাকতে পারে, কিন্তু upload queue-তে ঢোকে না।

## সুনির্দিষ্ট পরিবর্তিত source ও test files

- `app/src/main/java/com/omega/nexora/SmsReceiver.java`
- `app/src/main/java/com/omega/nexora/Sync.java`
- `app/src/main/java/com/omega/nexora/SmsParser.java`
- `app/src/test/java/com/omega/nexora/SmsParserAndPayloadTest.java`
- `app/src/androidTest/java/com/omega/nexora/SmsReceiverInstrumentationTest.java`
- `app/src/androidTest/java/com/omega/nexora/EmulatorSmsPipelineSeedTest.java`
- `.github/workflows/android-emulator-e2e.yml`

## যাচাই ও সীমা

- `javac -encoding UTF-8 ...SmsParser.java` এবং JShell synthetic assertions: **PASS** — বৈধ credit গ্রহণ, conflicting direction ও directionহীন confirmation প্রত্যাখ্যান।
- `node --test scripts/test-security-gate.mjs`: **PASS**, 19/19।
- `node scripts/validate-localization.mjs`: **PASS**, 30 locale।
- `node scripts/filter-public-assets.mjs --check`: **PASS**।
- `node scripts/validate-firebase-rules.mjs`: **PASS**, 18+ policy checks।
- `node scripts/validate-supabase-migrations.mjs`: **PASS**।
- `node scripts/test-supabase-pglite.mjs`: **PASS**, disposable PGlite-এ migration/RLS/isolation assertions।
- `node --test scripts/test-verify-release-signing.mjs`: **চালানো যায়নি** — Android SDK নেই।
- `.\gradlew.bat :app:testDebugUnitTest --tests com.omega.nexora.SmsParserAndPayloadTest --tests com.omega.nexora.SmsParserLocalizationTest --tests com.omega.nexora.OwnershipAndIsolationTest --no-daemon --max-workers=1 --console=plain`: **চালানো যায়নি** — Gradle test task resolve হওয়ার আগেই SDK path অনুপস্থিত।
- Firebase Emulator harness: rules validation **PASS**, কিন্তু emulator **চালানো যায়নি** — `firebase-tools@15.35.0` Java 21+ চায়; এখানে Java 17। `adb`-ও অনুপস্থিত, তাই instrumentation/E2E execution হয়নি।

## Conservative evidence score

এগুলো completion claim নয়, evidence-maturity estimate—feature coverage বা test coverage শতাংশ নয়। Source/test authored হলে আংশিক ক্রেডিট; targeted checks চললে আরও, আর পূর্ণ Android runtime/integration evidence ছাড়া 100% নয়।

| বিভাগ | যাচাইকৃত স্কোর | প্রমাণ / ঘাটতি |
|---|---:|---|
| SMS receiving functionality | 50% | receiver/PDU/timestamp/multipart code ও instrumentation cases আছে; OS broadcast runtime test চালানো যায়নি। |
| Payment parser compatibility | 65% | parser source ও regression tests আছে; UTF-8 JVM smoke test চলে; সম্পূর্ণ Android/JUnit ও provider-format suite অচালিত। |
| SIM ও project assignment | 50% | fail-closed routing source ও unknown/ambiguous cases লেখা; emulator assertion চালানো হয়নি। |
| Sync reliability | 35% | accepted-only flush path ও isolated authorization assertions আছে; Android sync/retry/offline recovery runtime অপ্রমাণিত। |
| Automated testing | 50% | security, Firebase static, localization, assets, Supabase ও parser smoke checks চলে; Android test suite ব্লকড। |
| Android runtime certification | 0% | কোনো emulator বা physical-device execution নেই। |
| Security readiness | 65% | security gate ও offline database assertions pass; Firebase emulator, release signing ও production certificate pin বাকি। |
| Design preservation | 100% (source-level) | কোনো UI/resource/branding file বদলায়নি; visual runtime comparison হয়নি। |

## Blocker ও owner action

Android SDK (compile SDK 36), `adb`/API 34 বা 36 emulator এবং Java 21-সহ environment-এ Gradle unit/instrumentation, debug ও androidTest APK build এবং workflow E2E চালাতে হবে। বর্তমান workflow-তে আটটি SMS emulator broadcast হয়; unknown-SIM test এখন subscription/slot extras-বিহীন synthetic PDU Intent-কে production `SmsReceiver.fromIntent` extraction helper দিয়ে চালায়, `slot == null` assert করে, তারপর সেই nullable attribution দিয়ে safe persistence যাচাই করে—test input-এ slot `0` hardcode করে না। `Sync` boundary existing model-এর unknown sentinel-এ স্বাভাবিকীকরণ করে; SIM-specific project তবু match হয় না। তবু এটি OS-dispatched SMS broadcast নয়; runtime acceptance-এর জন্য unknown attribution-সহ broadcast test এখনও বাকি। Release owner-কে `Brand.CERT`-এ অনুমোদিত production signing fingerprint সেট করতে হবে। এসব প্রমাণ না পাওয়া পর্যন্ত Phase 12 সম্পূর্ণ নয়।
