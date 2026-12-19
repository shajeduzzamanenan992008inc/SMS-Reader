# Phase 12 — Design Preservation

**Source/resource-level design preservation: 100%।** Baseline commit `efe59ec16de83983208497f16dc797bb83eca9094a596efbb5bea85731f4167f`; final changeset-এ UI layout, theme/color, typography, icon, illustration, animation, navigation বা branding file নেই।

## Baseline বনাম final

| Surface | Baseline | Final | যাচাই |
|---|---|---|---|
| Android screens/layouts/themes | বিদ্যমান NexOra design | অপরিবর্তিত | `git diff --name-only -- app/src/main/res`-এ কোনো পরিবর্তন নেই |
| Root visual assets/branding | বিদ্যমান NexOra branding | অপরিবর্তিত | `git diff --name-only -- assets`-এ কোনো পরিবর্তন নেই |
| UI source / navigation / interactions | NexOra UI flow | কোনো UI source পরিবর্তন হয়নি | changed-file তালিকায় `MainActivity`, UI component বা navigation নেই |
| SMS functionality | PDU processing/parser/sync source | শুধু receiver, parser, sync ও সংশ্লিষ্ট tests/workflow বদলেছে | নিচে সুনির্দিষ্ট তালিকা |

পরিবর্তিত source files: `SmsReceiver.java`, `Sync.java`, `SmsParser.java`. Test/evidence workflow: `SmsParserAndPayloadTest.java`, `SmsReceiverInstrumentationTest.java`, `EmulatorSmsPipelineSeedTest.java`, `.github/workflows/android-emulator-e2e.yml`. `AndroidManifest.xml`, Gradle dependencies, layouts, themes, icons, app identity এবং assets বদলানো হয়নি। Reference project-এর কোনো visual component NexOra-তে কপি করা হয়নি।

## সীমা

Diff-ভিত্তিক design preservation যাচাই করা গেছে, কারণ UI/resource path-এ কোনো edit নেই। তবে Android SDK/`adb` অনুপস্থিত থাকায় baseline বনাম final screenshot, device-size, accessibility বা visual runtime comparison করা যায়নি। অতএব 100% স্কোরটি source/resource change scope-এর জন্য—runtime visual certification নয়। E2E run ও তার prerequisites [Android E2E report](PHASE-12-ANDROID-E2E-EVIDENCE.md)-এ আছে।
