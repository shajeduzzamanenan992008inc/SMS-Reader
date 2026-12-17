# SMS Parser Localization & Privacy Tests Report

## 1. Parser Localization Enhancements (`SmsParser.java`)
- **Bangla Numerals & Formatting (`normalize`):** Converts Bangla digits (`০-৯` / `\u09E6-\u09EF`) to ASCII digits and strips NBSP/zero-width invisible chars inserted by Samsung/Infinix/Tecno messaging stacks.
- **Bengali & English Incoming Credit Extraction:**
  - Supports English phrases (`you have received`, `money received`, `cash-in`, `received Tk/BDT/৳`).
  - Supports Bengali incoming payment phrases (`টাকা পেয়েছেন`, `৳ পেয়েছেন`, `ক্যাশ ইন হয়েছে/টাকা`, `টাকা এসেছে`, `রিসিভ করেছেন`), prefix/suffix amounts (`৳ ৫০০`, `৫০০.৫০ টাকা`), and sender attribution (`017... থেকে`, `প্রেরক: 018...`, `from 017...`).
  - Extracts `TrxID`, `TxnID`, `TransactionID`, `লেনদেন আইডি`, `ট্রানজেকশন আইডি` and normalizes `TrxID` to uppercase alphanumeric.
- **Strict Bengali & English Privacy Filtering (Fail-Closed Rejection):**
  - Rejects English & Bengali OTP, PIN (`ওটিপি`, `পিন`, `ভেরিফিকেশন কোড`, `গোপন কোড`, `লগইন অ্যালার্ট`, `শেয়ার করবেন না`), debit/outbound (`পাঠিয়েছেন`, `সেন্ড মানি`, `ক্যাশ আউট`, `পেমেন্ট করেছেন`), failed/reversed (`ব্যর্থ`, `বাতিল`, `ফেরত`, `অসফল`), and promotional/cashback messages (`ক্যাশব্যাক অফার`, `বোনাস অফার`, `ডিসকাউন্ট`, `ভাউচার`) **before** storage.

## 2. Executed Test Coverage (7/7 Passed)
- **`SmsParserLocalizationTest` (`3/3` passed):**
  1. `parsesBengaliIncomingBkashNagadRocketSmsWithBanglaDigits` — validates Bangla-digit amount (`১,৫০০.৫০` -> `1500.50`), `TrxID`, sender phone, `"CREDIT"` direction, and confirms `PaymentPayload.buildProjectScoped` outputs neutral JSON containing zero raw Bengali SMS text.
  2. `parsesEnglishIncomingPaymentSmsWithInvisibleChars` — validates NBSP & zero-width stripping.
  3. `rejectsBengaliOtpPinDebitFailedAndPromoMessages` — confirms 6 Bengali OTP/PIN/SendMoney/CashOut/Failed/Cashback variants all return `null`.
- **`SmsParserAndPayloadTest` (`4/4` passed):** Validates English OTP/PIN/debit rejection and strict `PaymentPayload` forbidden-key enforcement (`SecurityException` on `sms_body`, `otp`, etc.).
