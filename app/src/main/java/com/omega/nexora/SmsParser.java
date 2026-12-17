package com.omega.nexora;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads incoming "money received" CREDIT SMS from bKash / Nagad / Rocket.
 * Explicitly rejects OTP, PIN, authentication codes, login alerts, debit,
 * failed/reversed, and promotional messages.
 */
public final class SmsParser {
    private SmsParser() {}

    public static final class Payment {
        public final String trx;
        public final double amount;
        public final String from;
        public final String direction;

        Payment(String trx, double amount, String from) {
            this.trx = trx;
            this.amount = amount;
            this.from = from;
            this.direction = "CREDIT";
        }
    }

    private static final Set<String> VALID_PROVIDERS = new HashSet<>(Arrays.asList("bkash", "nagad", "rocket"));
    private static final Pattern VALID_TRX_PATTERN = Pattern.compile("^[A-Za-z0-9]{6,64}$");

    private static final Pattern SENSITIVE_OR_AUTH = Pattern.compile(
            "\\b(otp|pin|one[-\\s]?time\\s+password|verification\\s+code|auth(?:entication)?\\s+code|security\\s+code|secret\\s+code|login\\s+alert|unauthorized\\s+login|new\\s+device\\s+login|password\\s+reset|do\\s+not\\s+share)\\b"
                    + "|(?:ওটিপি|পিন(?:\\s*কোড)?|ভেরিফিকেশন\\s*কোড|গোপন\\s*কোড|সিকিউরিটি\\s*কোড|লগইন\\s*অ্যালার্ট|শেয়ার\\s*করবেন\\s*না|পাসওয়ার্ড)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern DEBIT_OR_REJECTED = Pattern.compile(
            "\\b(you\\s+have\\s+sent|send\\s+money\\s+tk|cash\\s+out\\s+tk|cash-out|payment\\s+of\\s+tk|paid\\s+tk|debited|withdrawn|bill\\s+pay|mobile\\s+recharge|failed|unsuccessful|declined|cancelled|canceled|reversed|rejected|could\\s+not\\s+be\\s+received|cashback\\s+offer|discount|promo\\s+code|voucher|campaign)\\b"
                    + "|(?:পাঠিয়েছেন|সেন্ড\\s*মানি|ক্যাশ\\s*আউট|পেমেন্ট\\s*করেছেন|পরিশোধ|রিচার্জ|ব্যর্থ|বাতিল|ফেরত|অসফল|ক্যাশব্যাক\\s*অফার|ডিসকাউন্ট|ভাউচার|প্রোমো\\s*কোড|বোনাস\\s*অফার)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern INCOMING_CREDIT = Pattern.compile(
            "(?:you\\s+have\\s+received|money\\s+received|cash[-\\s]?in\\s+(?:tk|bdt|\\u09F3|from|of)|received\\s+(?:tk|bdt|\\u09F3|amount|money)"
                    + "|(?:টাকা|৳)\\s*পেয়েছেন|পেয়েছেন\\s*(?:tk|bdt|\\u09F3|টাকা)|ক্যাশ\\s*ইন\\s*(?:হয়েছে|টাকা|৳|\\d)|টাকা\\s*এসেছে|রিসিভ\\s*করেছেন)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TRX = Pattern.compile(
            "(?:TrxID|TxnID|Trx\\s*ID|Txn\\s*ID|TransactionID|লেনদেন\\s*আইডি|ট্রানজেকশন\\s*আইডি)\\s*[:#]?\\s*([A-Za-z0-9]{6,20})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_PREFIX = Pattern.compile(
            "(?:Tk|BDT|\\u09F3|টাকা)\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_SUFFIX = Pattern.compile(
            "(?<![0-9])([0-9]{1,8}(?:,[0-9]{2,3})*(?:\\.[0-9]{1,2})?)\\s*(?:Tk|BDT|\\u09F3|টাকা)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM = Pattern.compile(
            "(?:(?:from|Sender:?|প্রেরক:?)\\s*(01[0-9]{9})|(01[0-9]{9})\\s*(?:থেকে|হতে|নম্বর\\s*থেকে))",
            Pattern.CASE_INSENSITIVE);

    /** Which provider sent this SMS? null = not a supported sender (SMS is ignored completely). */
    public static String provider(String address) {
        if (address == null) return null;
        String a = address.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (a.contains("bkash")) return "bkash";
        if (a.contains("nagad")) return "nagad";
        if (a.contains("rocket") || a.contains("16216") || a.contains("dbbl")) return "rocket";
        return null;
    }

    /** Samsung / Infinix sometimes add NBSP, zero-width chars or Bangla digits - make the text plain first. */
    public static String normalize(String body) {
        if (body == null) return "";
        StringBuilder sb = new StringBuilder(body.length());
        for (int i = 0; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (ch >= '\u09E6' && ch <= '\u09EF') ch = (char) ('0' + (ch - '\u09E6'));
            else if (ch == '\u00A0' || ch == '\u2007' || ch == '\u202F') ch = ' ';
            else if (ch == '\u200B' || ch == '\u200C' || ch == '\u200D' || ch == '\uFEFF') continue;
            sb.append(ch);
        }
        return sb.toString();
    }

    public static Payment parse(String rawBody) {
        String body = normalize(rawBody);
        if (body.trim().isEmpty()) return null;
        if (SENSITIVE_OR_AUTH.matcher(body).find()) return null;
        if (DEBIT_OR_REJECTED.matcher(body).find()) return null;
        if (!INCOMING_CREDIT.matcher(body).find()) return null;

        Matcher t = TRX.matcher(body);
        if (!t.find()) return null;
        String trx = t.group(1).toUpperCase(Locale.ROOT);
        if (!isValidTrxId(trx)) return null;

        Matcher a = AMOUNT_PREFIX.matcher(body);
        if (!a.find()) {
            a = AMOUNT_SUFFIX.matcher(body);
            if (!a.find()) return null;
        }
        double amount;
        try { amount = Double.parseDouble(a.group(1).replace(",", "")); }
        catch (NumberFormatException e) { return null; }
        if (!Double.isFinite(amount) || amount <= 0 || amount > 100_000_000.0) return null;

        Matcher f = FROM.matcher(body);
        String from = "";
        if (f.find()) {
            from = f.group(1) != null ? f.group(1) : (f.group(2) != null ? f.group(2) : "");
        }
        return new Payment(trx, amount, from);
    }

    public static boolean isValidTrxId(String trx) {
        return trx != null && VALID_TRX_PATTERN.matcher(trx).matches();
    }

    public static boolean isValidForQueue(String provider, Payment pay) {
        return provider != null
                && VALID_PROVIDERS.contains(provider)
                && pay != null
                && "CREDIT".equals(pay.direction)
                && isValidTrxId(pay.trx)
                && Double.isFinite(pay.amount)
                && pay.amount > 0
                && pay.amount <= 100_000_000.0;
    }
}
