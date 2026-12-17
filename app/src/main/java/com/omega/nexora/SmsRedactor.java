package com.omega.nexora;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Classifies SMS messages and redacts sensitive authentication tokens before local
 * telemetry summaries or sync evaluation.
 * Sensitive OTP, PIN, verification codes, passwords, and login alerts are ALWAYS
 * classified SENSITIVE_BLOCKED and never allowed to leave the device.
 */
public final class SmsRedactor {
    private SmsRedactor() {}

    public static final String CAT_PAYMENT_CREDIT = "MONEY_RECEIVED";
    public static final String CAT_GENERAL_ELIGIBLE = "GENERAL_ELIGIBLE";
    public static final String CAT_SENSITIVE_BLOCKED = "SENSITIVE_BLOCKED";

    private static final Pattern SENSITIVE_AUTH_PATTERN = Pattern.compile(
            "(?i)\\b(otp|one[\\s-]?time(?:\\s+password|\\s+passcode|\\s+pin)?|pin|passcode|"
                    + "password|verification\\s+code|verify\\s+code|auth(?:entication)?\\s+code|"
                    + "login\\s+code|security\\s+code|2fa|cvv|cvc|secret\\s+code|do\\s+not\\s+share)\\b"
    );

    private static final Pattern OTP_DIGITS_PATTERN = Pattern.compile("\\b\\d{4,8}\\b");

    public static boolean isSensitiveOtpOrAuth(String body) {
        if (body == null || body.trim().isEmpty()) return false;
        return SENSITIVE_AUTH_PATTERN.matcher(body).find();
    }

    public static String classify(String provider, SmsParser.Payment parsed, String body) {
        if (isSensitiveOtpOrAuth(body)) {
            return CAT_SENSITIVE_BLOCKED;
        }
        if (SmsParser.isValidForQueue(provider, parsed)) {
            return CAT_PAYMENT_CREDIT;
        }
        return CAT_GENERAL_ELIGIBLE;
    }

    public static String redactPreview(String body) {
        if (body == null || body.trim().isEmpty()) return "";
        if (isSensitiveOtpOrAuth(body)) {
            return "[REDACTED_SENSITIVE_AUTH_MESSAGE]";
        }
        String sanitized = OTP_DIGITS_PATTERN.matcher(body.trim()).replaceAll("***");
        if (sanitized.length() > 140) {
            return sanitized.substring(0, 140) + "...";
        }
        return sanitized;
    }

    public static boolean isSensitiveCategory(String category) {
        return CAT_SENSITIVE_BLOCKED.equalsIgnoreCase(category != null ? category.trim() : "");
    }

    public static String safeScopeLabel(String rawCategory) {
        if (rawCategory == null || rawCategory.trim().isEmpty()) return CAT_PAYMENT_CREDIT;
        return rawCategory.trim().toUpperCase(Locale.US);
    }
}
