# Bengali Translation Completeness Report (`bn-BD`)

**Resource File:** `app/src/main/res/values-bn/strings.xml`
**Default Launch Language:** Yes (`LocaleManager.TAG_BENGALI = "bn-BD"`)

## 1. Key Coverage Verification
- **Total translatable keys in `values/strings.xml`:** `170` (`4` keys marked `translatable="false"`: `app_name`, `method_bkash`, `method_nagad`, `method_rocket`).
- **Keys present in `values-bn/strings.xml`:** `170 / 170` (**100% coverage, 0 missing keys**).
- **Empty strings verified by automated test:** `0` (`MultilingualAndLocaleRobolectricTest.allStringResourcesRenderNonEmptyInBothBengaliAndEnglishAndPreserveConjuncts` reflects all `R.string` constants under `bn-BD`).

## 2. Localized UI Domains Covered in Bengali
- Navigation (`হোম`, `লেনদেন`, `সেটিংস`), Onboarding (`প্রজেক্ট যোগ করুন`), Greetings (`শুভ সকাল`, `শুভ দুপুর`, `শুভ বিকাল`, `শুভ সন্ধ্যা`, `শুভ রাত্রি`), Weekdays (`র`, `সো`, `ম`, `বু`, `বৃ`, `শু`, `শ`).
- Dashboard telemetry, empty states, SMS list chips & badges (`অব্যবহৃত`, `ব্যবহৃত`, `আপলোড বাকি`, `অথোরাইজেশন ব্লকড`, `প্রজেক্ট মেলেনি`, `অনিশ্চিত মালিকানা`, `লিগ্যাসি অযাচাইকৃত`).
- Transaction Details dialog (Amount, Time, SIM, Ownership status, Project name, Copy TrxID).
- Settings, Language picker (`বাংলা (বাংলাদেশ)`, `English`, `ফোনের সিস্টেম ভাষা`), Project Add/Edit/Re-auth validation & options, Delete/Clear confirmations, Permissions & Autostart OEM guide, Tamper & Sync status messages, Foreground service notification (`KeepAliveService`), and Accessibility `contentDescription` labels.

## 3. Bengali Typography & Conjuncts Verification
- Verified Unicode UTF-8 encoding and Android resource compilation preserve Bengali conjuncts (`যুক্তাক্ষর`) and vowel signs (`কার ও ফলা`), e.g. `সংরক্ষণ`, `এনক্রিপ্টেড`, `প্রজেক্টসমূহ`, `অথোরাইজেশন`, `ব্যাটারি`, `নির্বাচন`, `পুনরায়`, `পর্যবেক্ষণ`.
- Verified **locally** via Robolectric SDK 36; physical OEM Android device visual rendering on Noto Sans Bengali / system fonts remains pending device QA.
