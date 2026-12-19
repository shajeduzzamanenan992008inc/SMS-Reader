package com.omega.nexora;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strictly parses verified payment transaction SMS messages from supported providers
 * (bKash, Nagad, Rocket) across:
 * - Payment Received (CREDIT)
 * - Cash In (CREDIT)
 * - Send Money (DEBIT)
 * - Cash Out (DEBIT)
 * - Payment (DEBIT)
 * - Transaction Confirmation (CREDIT / DEBIT)
 *
 * Explicitly rejects OTP, PIN, passwords, login/verification codes, failed/reversed/cancelled
 * transactions, promotional/marketing offers, mobile recharge, and unknown/personal messages.
 * Insufficient classification confidence fails closed (returns null).
 */
public final class SmsParser {
    private SmsParser() {}

    public static final String TX_PAYMENT_RECEIVED = "PAYMENT_RECEIVED";
    public static final String TX_CASH_IN = "CASH_IN";
    public static final String TX_SEND_MONEY = "SEND_MONEY";
    public static final String TX_CASH_OUT = "CASH_OUT";
    public static final String TX_PAYMENT = "PAYMENT";
    public static final String TX_CONFIRMATION = "TRANSACTION_CONFIRMATION";

    public static final class Payment {
        public final String trx;
        public final double amount;
        public final String currency;
        public final String from;
        public final String receiverNumber;
        public final String accountNumber;
        public final double balance;
        public final long transactionAt;
        public final String originalTimezone;
        public final String direction;
        public final String transactionType;

        Payment(String trx, double amount, String from) {
            this(trx, amount, "BDT", from, "", "", -1.0, 0L, "", "CREDIT", TX_PAYMENT_RECEIVED);
        }

        Payment(
                String trx,
                double amount,
                String currency,
                String from,
                String receiverNumber,
                String accountNumber,
                double balance,
                long transactionAt,
                String originalTimezone,
                String direction,
                String transactionType) {
            this.trx = trx;
            this.amount = amount;
            this.currency = currency != null && !currency.isEmpty() ? currency : "BDT";
            this.from = from != null ? from : "";
            this.receiverNumber = receiverNumber != null ? receiverNumber : "";
            this.accountNumber = accountNumber != null ? accountNumber : "";
            this.balance = balance;
            this.transactionAt = transactionAt;
            this.originalTimezone = originalTimezone != null ? originalTimezone : "";
            this.direction = direction != null ? direction : "CREDIT";
            this.transactionType = transactionType != null ? transactionType : TX_PAYMENT_RECEIVED;
        }
    }

    private static final Set<String> VALID_PROVIDERS = new HashSet<>(Arrays.asList("bkash", "nagad", "rocket"));
    private static final Pattern VALID_TRX_PATTERN = Pattern.compile("^[A-Za-z0-9]{6,64}$");

    private static final Pattern SENSITIVE_OR_AUTH = Pattern.compile(
            "\\b(otp|pin|one[-\\s]?time\\s+password|verification\\s+code|auth(?:entication)?\\s+code|security\\s+code|secret\\s+code|login\\s+alert|unauthorized\\s+login|new\\s+device\\s+login|password\\s+reset|do\\s+not\\s+share)\\b"
                    + "|(?:ওটিপি|পিন(?:\\s*কোড)?|ভেরিফিকেশন\\s*কোড|গোপন\\s*কোড|সিকিউরিটি\\s*কোড|লগইন\\s*অ্যালার্ট|শেয়ার\\s*করবেন\\s*না|পাসওয়ার্ড)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern REJECTED_OR_PROMO = Pattern.compile(
            "\\b(failed|unsuccessful|declined|cancelled|canceled|reversed|rejected|could\\s+not\\s+be\\s+received|mobile\\s+recharge|cashback\\s+offer|discount|promo\\s+code|voucher|campaign)\\b"
                    + "|(?:রিচার্জ|ব্যর্থ|বাতিল|ফেরত|অসফল|পাওয়া\\s*যায়নি|ক্যাশব্যাক\\s*অফার|ডিসকাউন্ট|ভাউচার|প্রোমো\\s*কোড|বোনাস\\s*অফার)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TYPE_CASH_IN = Pattern.compile(
            "(?:cash[-\\s]?in\\s+(?:tk|bdt|\\u09F3|from|of)|ক্যাশ\\s*ইন\\s*(?:হয়েছে|টাকা|৳|\\d))",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TYPE_PAYMENT_RECEIVED = Pattern.compile(
            "(?:you\\s+have\\s+received|money\\s+received|payment\\s+received|received\\s+(?:tk|bdt|\\u09F3|amount|money)"
                    + "|(?:টাকা|৳)\\s*পেয়েছেন|পেয়েছেন\\s*(?:tk|bdt|\\u09F3|টাকা)|টাকা\\s*এসেছে|রিসিভ\\s*করেছেন)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TYPE_CASH_OUT = Pattern.compile(
            "(?:cash[-\\s]?out|ক্যাশ\\s*আউট)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TYPE_SEND_MONEY = Pattern.compile(
            "(?:you\\s+have\\s+sent|send\\s+money|sent\\s+(?:tk|bdt|\\u09F3)|(?:টাকা|৳)\\s*পাঠিয়েছেন|পাঠিয়েছেন|সেন্ড\\s*মানি)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TYPE_PAYMENT_DEBIT = Pattern.compile(
            "(?:payment\\s+(?:of\\s+)?(?:tk|bdt|\\u09F3)|paid\\s+(?:tk|bdt|\\u09F3)|পেমেন্ট\\s*করেছেন|পরিশোধ\\s*করেছেন)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TYPE_TX_CONFIRMATION = Pattern.compile(
            "(?:transaction\\s+confirmation|transaction\\s+confirmed|payment\\s+confirmation|ট্রানজেকশন\\s*নিশ্চিত|লেনদেন\\s*সফল)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern DEBIT_HINT = Pattern.compile(
            "(?:\\b(?:sent|debited|withdrawn|paid|to\\s+01[0-9]{9})\\b|পাঠিয়েছেন|নম্বরে\\s*\\d|পরিশোধ)",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern TRX = Pattern.compile(
            "(?:TrxID|TxnID|Trx\\s*ID|Txn\\s*ID|Transaction\\s*ID|TransactionID|লেনদেন\\s*আইডি|ট্রানজেকশন\\s*আইডি)\\s*[:#]?\\s*([A-Za-z0-9]{6,20})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_PREFIX = Pattern.compile(
            "(?:Tk|BDT|\\u09F3|টাকা)\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_SUFFIX = Pattern.compile(
            "(?<![0-9])([0-9]{1,8}(?:,[0-9]{2,3})*(?:\\.[0-9]{1,2})?)\\s*(?:Tk|BDT|\\u09F3|টাকা)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BALANCE_PATTERN = Pattern.compile(
            "(?:Balance|Bal|ব্যালেন্স)\\s*[:#]?\\s*(?:Tk|BDT|\\u09F3|টাকা)?\\s*([0-9][0-9,]*(?:\\.[0-9]+)?)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM = Pattern.compile(
            "(?:(?:from|Sender\\s*:?)\\s*(01[0-9]{9})|(01[0-9]{9})\\s*(?:থেকে|হতে|নম্বর\\s*থেকে))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TO_RECEIVER = Pattern.compile(
            "(?:(?:to|Receiver\\s*:?)\\s*(01[0-9]{9})|(01[0-9]{9})\\s*(?:নম্বরে|এ))",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ACCOUNT_NUM = Pattern.compile(
            "(?:A/C|Acc(?:ount)?\\s*(?:No\\.?)?)\\s*[:#]?\\s*([A-Za-z0-9\\-*]{4,24})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TX_DATETIME = Pattern.compile(
            "\\b(\\d{2}/\\d{2}/\\d{4})\\s+(\\d{2}:\\d{2})(?::(\\d{2}))?(?:\\s+(UTC|GMT|BST|Asia/Dhaka))?\\b",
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
        if (REJECTED_OR_PROMO.matcher(body).find()) return null;

        String txType = null;
        String direction = null;
        boolean cashIn = TYPE_CASH_IN.matcher(body).find();
        boolean paymentReceived = TYPE_PAYMENT_RECEIVED.matcher(body).find();
        boolean cashOut = TYPE_CASH_OUT.matcher(body).find();
        boolean sendMoney = TYPE_SEND_MONEY.matcher(body).find();
        boolean paymentDebit = TYPE_PAYMENT_DEBIT.matcher(body).find();
        boolean confirmation = TYPE_TX_CONFIRMATION.matcher(body).find();
        boolean creditSignal = cashIn || paymentReceived;
        boolean debitSignal = cashOut || sendMoney || paymentDebit;

        if (creditSignal && debitSignal) return null;
        if (cashIn) {
            txType = TX_CASH_IN;
            direction = "CREDIT";
        } else if (paymentReceived) {
            txType = TX_PAYMENT_RECEIVED;
            direction = "CREDIT";
        } else if (cashOut) {
            txType = TX_CASH_OUT;
            direction = "DEBIT";
        } else if (sendMoney) {
            txType = TX_SEND_MONEY;
            direction = "DEBIT";
        } else if (paymentDebit) {
            txType = TX_PAYMENT;
            direction = "DEBIT";
        } else if (confirmation && DEBIT_HINT.matcher(body).find()) {
            txType = TX_CONFIRMATION;
            direction = "DEBIT";
        }

        // A generic confirmation without an explicit direction is not enough to classify safely.
        if (txType == null) return null;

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
        try {
            amount = Double.parseDouble(a.group(1).replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
        if (!Double.isFinite(amount) || amount <= 0 || amount > 100_000_000.0) return null;

        Matcher f = FROM.matcher(body);
        String from = "";
        if (f.find()) {
            from = f.group(1) != null ? f.group(1) : (f.group(2) != null ? f.group(2) : "");
        }

        Matcher r = TO_RECEIVER.matcher(body);
        String receiver = "";
        if (r.find()) {
            receiver = r.group(1) != null ? r.group(1) : (r.group(2) != null ? r.group(2) : "");
        }

        Matcher ac = ACCOUNT_NUM.matcher(body);
        String account = ac.find() ? ac.group(1).trim() : "";

        double balance = -1.0;
        Matcher b = BALANCE_PATTERN.matcher(body);
        if (b.find()) {
            try {
                double parsedBal = Double.parseDouble(b.group(1).replace(",", ""));
                if (Double.isFinite(parsedBal) && parsedBal >= 0) {
                    balance = parsedBal;
                }
            } catch (NumberFormatException ignored) { }
        }

        long txAt = 0L;
        String tz = "";
        Matcher dt = TX_DATETIME.matcher(body);
        if (dt.find()) {
            String dateStr = dt.group(1);
            String hmStr = dt.group(2);
            String secStr = dt.group(3);
            String tzToken = dt.group(4);
            tz = (tzToken != null && !tzToken.trim().isEmpty()) ? tzToken.trim() : "Asia/Dhaka";
            String pattern = secStr != null ? "dd/MM/yyyy HH:mm:ss" : "dd/MM/yyyy HH:mm";
            String full = secStr != null ? (dateStr + " " + hmStr + ":" + secStr) : (dateStr + " " + hmStr);
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.US);
                sdf.setLenient(false);
                sdf.setTimeZone("Asia/Dhaka".equalsIgnoreCase(tz) || "BST".equalsIgnoreCase(tz)
                        ? TimeZone.getTimeZone("Asia/Dhaka")
                        : TimeZone.getTimeZone(tz));
                Date parsedDate = sdf.parse(full);
                if (parsedDate != null) {
                    txAt = parsedDate.getTime();
                }
            } catch (ParseException ignored) {
                tz = "";
            }
        }

        return new Payment(trx, amount, "BDT", from, receiver, account, balance, txAt, tz, direction, txType);
    }

    public static boolean isValidTrxId(String trx) {
        return trx != null && VALID_TRX_PATTERN.matcher(trx).matches();
    }

    public static boolean isValidForQueue(String provider, Payment pay) {
        return provider != null
                && VALID_PROVIDERS.contains(provider)
                && pay != null
                && ("CREDIT".equals(pay.direction) || "DEBIT".equals(pay.direction))
                && pay.transactionType != null && !pay.transactionType.isEmpty()
                && isValidTrxId(pay.trx)
                && Double.isFinite(pay.amount)
                && pay.amount > 0
                && pay.amount <= 100_000_000.0;
    }
}
