# Phase 12 — Reference Comparison

**Reference:** `SMSREADER_v1.2.zip`, package `com.ishan.sms`. **NexOra:** `com.omega.nexora`. Archive source-ийг REA inventory/static source review-ээр харьцуулсан; archive-ийг runtime-ээр ажиллууিনি, তাই observed runtime parity দাবি করা হচ্ছে না।

## কার্যকরী পার্থক্য ও নিরাপদ সিদ্ধান্ত

| বিষয় | Reference-এ দেখা আচরণ | NexOra baseline / Phase 12 সিদ্ধান্ত |
|---|---|---|
| SMS lifecycle | Reference-এর receiver/worker-ভিত্তিক intake। | NexOra-র Android broadcast, inbox fallback ও background lifecycle অক্ষুণ্ণ; PDU timestamp এখন `Sync.handle` পর্যন্ত যায়। |
| Multipart ও sender | Reference behavior দেখে নেওয়া হয়েছে; NexOra আগে segment sender এক কি না যাচাই করত না। | NexOra এখন sender mismatch/খালি body fail-closed করে, segment body জোড়া দেয়। |
| Classification | Reference-কে feature baseline ধরা হয়েছে, নিরাপত্তার কর্তৃত্ব নয়। | NexOra parser-এর conflicting direction ও directionহীন confirmation এখন reject হয়; OTP/PIN/personal-SMS filter অক্ষুণ্ণ। |
| Ownership/SIM | Reference-এর multi-project/fallback আচরণ NexOra-তে স্থানান্তর করা হয়নি। | NexOra-র exactly-one-project owner invariant রাখা হয়েছে; unknown SIM-এ SIM-bound project নির্বাচন হয় না, ambiguous match upload হয় না। |
| Local storage | Reference raw SMS body `SharedPreferences`-এ রাখে। | NexOra encrypted Room/vault ও cleanup policy-ই ব্যবহার করে; plaintext body storage কপি করা হয়নি। |
| Backend | Reference সরাসরি Firebase REST path ব্যবহার করে। | NexOra-র `BackendAuthorization`, scoped API contract, Reader Key validation এবং offline queue-ই authoritative; কোনো direct-write বা credential shortcut যোগ হয়নি। |
| Product UI | Reference UI আলাদা product-এর। | NexOra-র UI/branding/design assets কপি বা পরিবর্তন করা হয়নি। |

## NexOra-র প্রকৃত regression root cause

Baseline-এ receiver PDU time ফেলে দিয়ে processing time দিত; multipart array-তে sender consistency যাচাই ছিল না; `SmsParser` ordered cue-র কারণে conflicting credit/debit-এ প্রথম cue বেছে নিত এবং directionহীন generic confirmation-কে CREDIT করত; `Sync.handle` ingest ব্যর্থ হলেও sync flush চেষ্টা করত। এগুলো সংশোধিত হয়েছে `SmsReceiver.java`, `SmsParser.java`, `Sync.java`-তে। `ProjectRouter.java`, `Project.java`, `Projects.java`, `Store.java`, `Api.java`, `Brand.java`, manifest ও Gradle configuration পরিবর্তন করা হয়নি।

## পরিবর্তিত files

Implementation: `app/src/main/java/com/omega/nexora/SmsReceiver.java`, `Sync.java`, `SmsParser.java`. Regression/instrumentation: `app/src/test/java/com/omega/nexora/SmsParserAndPayloadTest.java`, `app/src/androidTest/java/com/omega/nexora/SmsReceiverInstrumentationTest.java`, `EmulatorSmsPipelineSeedTest.java`. Workflow: `.github/workflows/android-emulator-e2e.yml`.

## Evidence boundary ও not-copied list

Reference-এর raw-body plaintext persistence, multi-project dispatch/fallback, unknown-SIM-কে SIM-bound owner-এ জোর করে বসানো এবং direct Firebase REST credential model ইচ্ছাকৃতভাবে কপি হয়নি। Reference UI/layout/colors/icons/typography/navigation-ও কপি হয়নি। Static comparison-এ কোনো source feature-কে NexOra runtime-এ parity-verified বলা হচ্ছে না: Android SDK/`adb` অনুপস্থিতির কারণে Android tests ও E2E চালানো হয়নি। Test results, blockers ও owner actions: [functional report](PHASE-12-SMS-FUNCTIONAL-PARITY.md), [E2E evidence](PHASE-12-ANDROID-E2E-EVIDENCE.md), [security verification](PHASE-12-SECURITY-VERIFICATION.md)।
