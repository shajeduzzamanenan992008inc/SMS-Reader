package com.omega.nexora;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads "money received" SMS from bKash / Nagad / Rocket.
 * SMS formats change sometimes - test with your own real SMS and adjust the regexes if needed.
 */
public final class SmsParser {
    private SmsParser() {}

    public static final class Payment {
        public final String trx;
        public final double amount;
        public final String from;
        Payment(String trx, double amount, String from) { this.trx = trx; this.amount = amount; this.from = from; }
    }

    private static final Pattern TRX = Pattern.compile(
            "(?:TrxID|TxnID|Trx\\s*ID|Txn\\s*ID|TransactionID)\\s*[:#]?\\s*([A-Za-z0-9]{6,20})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT = Pattern.compile(
            "(?:Tk|BDT|\\u09F3)\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM = Pattern.compile(
            "(?:from|Sender:?)\\s*(01[0-9]{9})", Pattern.CASE_INSENSITIVE);

    /** Which provider sent this SMS? null = not a supported sender (SMS is ignored completely). */
    public static String provider(String address) {
        if (address == null) return null;
        String a = address.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (a.contains("bkash")) return "bkash";
        if (a.contains("nagad")) return "nagad";
        if (a.contains("rocket") || a.contains("16216") || a.contains("dbbl")) return "rocket";
        return null;
    }

    /** Returns the payment if this is an incoming-money SMS, otherwise null. */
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
        if (!body.toLowerCase(Locale.ROOT).contains("received")) return null;
        Matcher t = TRX.matcher(body);
        if (!t.find()) return null;
        Matcher a = AMOUNT.matcher(body);
        if (!a.find()) return null;
        double amount;
        try { amount = Double.parseDouble(a.group(1).replace(",", "")); }
        catch (NumberFormatException e) { return null; }
        if (amount <= 0) return null;
        Matcher f = FROM.matcher(body);
        String from = f.find() ? f.group(1) : "";
        return new Payment(t.group(1).toUpperCase(Locale.ROOT), amount, from);
    }
}
