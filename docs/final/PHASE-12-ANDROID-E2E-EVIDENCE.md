# Phase 12 — Android E2E Evidence

**চালিত Android E2E test: 0।** Workflow ও synthetic cases প্রস্তুত/সংশোধিত হয়েছে, কিন্তু এই মেশিনে Android SDK এবং `adb` নেই; তাই কোনো broadcast, instrumentation result, APK install, screenshot বা logcat evidence তৈরি হয়নি।

## Workflow-এর synthetic scenario

`.github/workflows/android-emulator-e2e.yml`-তে ৮টি `adb emu sms send` যোগ/রাখা আছে: valid bKash, Nagad, Rocket; ordinary personal SMS; OTP; PIN/password-reset; duplicate payment; conflicting credit/debit payment। Workflow isolated test project-এ encrypted persistence, transaction count/dedupe, owner assignment, OTP/personal exclusion, payload redaction ও upload authorization fail-closed থাকা যাচাই করার instrumentation step চালায়।

নবম unknown-SIM scenario `EmulatorSmsPipelineSeedTest.verifyUnknownSimAndAmbiguousSmsRouting()`-এ subscription/slot extras-বিহীন 3GPP PDU Intent তৈরি হয়; সেটি production `SmsReceiver.fromIntent` helper-এ decode/extract করে extracted sender/body/timestamp/attribution দিয়েই `Sync.ingest`-এ যায়। `IncomingSms.slot` nullable থাকে এবং test `null` assert করে—test explicitly slot `0` বসায় না। `Sync` compatibility overload শুধু routing/storage boundary-তে existing unknown sentinel ব্যবহার করে; SIM-specific project match না হওয়ায় payment persisted `UNASSIGNED`, empty owner, no-upload থাকে। `SmsReceiverInstrumentationTest.missingSubscriptionInSmsIntentPersistsPaymentWithoutSimSpecificAssignment()` একই path-কে দুটি SIM-bound project-এর বিরুদ্ধে যাচাই করে। তবে instrumentation থেকে protected `SMS_RECEIVED` action dispatch করা যায় না; helper path actual OS broadcast-to-`onReceive` evidence নয়। Ambiguous project routing-ও একই method-এ আলাদা synthetic ingestion-এ দেখা হয়। তাই মূল acceptance-এর real broadcast evidence অংশ এখনো অসম্পূর্ণ।

## যোগ করা Android test cases

- `SmsReceiverInstrumentationTest`: PDU timestamp বনাম fallback, একই sender-এর segment concatenate, sender mismatch reject, slot extras `0/1` map, metadata অনুপস্থিত হলে slot `0`, unknown SIM-এ SIM-specific project assignment না হওয়া।
- `EmulatorSmsPipelineSeedTest`: missing-subscription PDU receiver extraction থেকে unknown-SIM unassigned state, ambiguous ownership, upload authorization অনুপস্থিত থাকা।
- `SmsParserAndPayloadTest`: conflicting credit/debit এবং directionহীন confirmation প্রত্যাখ্যান।

এগুলো authored tests; Gradle/instrumentation দ্বারা চালিত ফল নয়। PDU multipart instrumentation-এ `SmsMessage[]` concatenate/helper path যাচাইয়ের test লেখা হয়েছে; real carrier multipart delivery-তে চালানো হয়নি।

## যাচাই, ব্যর্থতা ও evidence

| Check | ফল |
|---|---|
| Workflow YAML parse + manual dispatch/read-only permission/immutable action SHA checks | **PASS** (PyYAML-based local validation) |
| Repository Ruby workflow validator / `actionlint` | **চালানো যায়নি**: দুটিই এই environment-এ অনুপস্থিত |
| `:app:testDebugUnitTest` | **চালানো যায়নি**: SDK location অনুপস্থিত |
| `:app:compileDebugAndroidTestJavaWithJavac` | **চালানো যায়নি**: instrumentation compilation-এর আগেই SDK location অনুপস্থিত |
| `:app:assembleDebug` / `:app:assembleDebugAndroidTest` | **চালানো হয়নি**: একই SDK blocker |
| Android instrumentation / `adb emu sms send` / AVD workflow | **চালানো হয়নি**: `adb`/SDK নেই |
| Firebase RTDB emulator | Rules static validation **PASS**; emulator **BLOCKED**: `firebase-tools@15.35.0` Java 21+ চায়, এখানে Java 17 |
| Physical dual-SIM OEM run | **চালানো হয়নি**; কোনো physical device evidence নেই |

Firebase emulator command চালাতে `npm exec --yes --package=firebase-tools@15.35.0 -- bash scripts/run-firebase-emulator-ci.sh --report-dir app/build/reports/firebase-phase12` ব্যবহার করা হয়েছিল। এটি static rules phase পেরিয়ে Java version check-এ exit 1 করেছে; emulator assertions চালায়নি। Local Node `v26.13.0`, workflow Node `24`; npm engine warning-ও এসেছে, তবে দৃশ্যমান blocker ছিল Java 21-এর অভাব।

## পরবর্তী owner action

Java 21, Android SDK compile platform 36, API 34/36 emulator ও platform-tools `adb`-সহ supported environment-এ debug + androidTest APK build করে instrumentation এবং workflow চালাতে হবে। Unknown-SIM case-টি OS-dispatched SMS-এ SIM metadata ইচ্ছাকৃতভাবে অনুপস্থিত রেখে receiver-to-storage route দিয়ে যাচাই করতে হবে; বর্তমানে সরাসরি `Sync.ingest` test-টি এর বিকল্প নয়। Run শেষে sanitized logs, test XML, APK identities ও screenshot যোগ করুন। এই রিপোর্ট কোনো test pass বা real-device certification দাবি করে না।
