package com.omega.nexora;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * Outbound sanitized payment payload builder and contract validator.
 * Never reads raw SMS body and rejects any forbidden or unvalidated fields.
 */
public final class PaymentPayload {
    private PaymentPayload() {}

    private static final Set<String> ALLOWED_PROVIDERS = new HashSet<>(Arrays.asList("bkash", "nagad", "rocket"));
    private static final Set<String> ALLOWED_DIRECTIONS = new HashSet<>(Arrays.asList("CREDIT", "DEBIT"));
    private static final Set<String> FORBIDDEN_KEYS = new HashSet<>(Arrays.asList(
            "body", "sms_body", "raw_body", "message", "otp", "pin", "auth_code", "smsBody"
    ));

    public static void validateSmsForUpload(Sms s, String targetProjectId) {
        if (s == null) throw new IllegalArgumentException("Sms must not be null");
        if (!s.isPayment()) throw new IllegalArgumentException("Non-payment SMS cannot leave device");
        if (s.ownershipState != Sms.OwnershipState.ASSIGNED) {
            throw new IllegalArgumentException("Only ASSIGNED SMS may enter upload payload: " + s.ownershipState);
        }
        if (targetProjectId == null || targetProjectId.trim().isEmpty() || !s.isAssignedTo(targetProjectId)) {
            throw new IllegalArgumentException("SMS ownership mismatch for target project");
        }
        if (!ALLOWED_PROVIDERS.contains(s.method)) {
            throw new IllegalArgumentException("Unsupported provider: " + s.method);
        }
        String dir = s.direction != null && !s.direction.trim().isEmpty() ? s.direction.trim().toUpperCase(Locale.US) : "CREDIT";
        if (!ALLOWED_DIRECTIONS.contains(dir)) {
            throw new IllegalArgumentException("Invalid transaction direction: " + dir);
        }
        if (!SmsParser.isValidTrxId(s.trx)) {
            throw new IllegalArgumentException("Invalid transaction ID");
        }
        if (!Double.isFinite(s.amount) || s.amount <= 0 || s.amount > 100_000_000.0) {
            throw new IllegalArgumentException("Invalid payment amount");
        }
        if (s.time <= 0) {
            throw new IllegalArgumentException("Invalid received timestamp");
        }
    }

    /**
     * Builds a sanitized project-scoped payload matching `firebase/database.rules.json`
     * (`/projects/$projectId/payments/$trx`). Never includes raw SMS body, OTP, or PIN.
     */
    public static JSONObject buildProjectScoped(Sms s, String projectId, String integritySeal) throws JSONException {
        return buildProjectScoped(s, projectId, projectId, integritySeal);
    }

    public static JSONObject buildProjectScoped(
            Sms s, String localOwnerProjectId, String backendProjectId, String integritySeal) throws JSONException {
        validateSmsForUpload(s, localOwnerProjectId);
        if (backendProjectId == null || backendProjectId.trim().isEmpty()) {
            throw new IllegalArgumentException("backendProjectId must not be empty");
        }
        if (integritySeal == null || integritySeal.length() < 16 || integritySeal.length() > 128) {
            throw new IllegalArgumentException("Valid integritySeal (16..128 chars) is required");
        }
        String dir = (s.direction != null && "DEBIT".equalsIgnoreCase(s.direction.trim())) ? "DEBIT" : "CREDIT";
        String txType = (s.transactionType != null && !s.transactionType.trim().isEmpty())
                ? s.transactionType.trim().toUpperCase(Locale.US)
                : ("DEBIT".equals(dir) ? SmsParser.TX_PAYMENT : SmsParser.TX_PAYMENT_RECEIVED);
        String srcType = "MANUAL".equalsIgnoreCase(s.sourceType) ? "MANUAL" : "SMS";
        String cur = (s.currency != null && s.currency.trim().length() >= 3) ? s.currency.trim().toUpperCase(Locale.US) : "BDT";

        JSONObject json = new JSONObject();
        json.put("trx", s.trx);
        json.put("method", s.method);
        json.put("amount", s.amount);
        json.put("currency", cur);
        json.put("receivedAt", s.time);
        json.put("used", false);
        json.put("projectId", backendProjectId.trim());
        json.put("integritySeal", integritySeal);
        json.put("direction", dir);
        json.put("transactionType", txType);
        json.put("sourceType", srcType);
        json.put("timeDisplay", formatDisplayTime(s.time));
        if (s.slot >= 0 && s.slot <= 2) {
            json.put("simSlot", s.slot);
        }
        if (s.from != null && !s.from.isEmpty() && s.from.length() <= 128) {
            json.put("sender", s.from);
        }
        if (s.receiverNumber != null && !s.receiverNumber.isEmpty() && s.receiverNumber.length() <= 128) {
            json.put("receiverNumber", s.receiverNumber);
        }
        if (s.accountNumber != null && !s.accountNumber.isEmpty() && s.accountNumber.length() <= 128) {
            json.put("accountNumber", s.accountNumber);
        }
        if (s.balance >= 0.0) {
            json.put("balance", s.balance);
        }
        if (s.transactionAt > 0L) {
            json.put("transactionAt", s.transactionAt);
        }
        if (s.originalTimezone != null && !s.originalTimezone.isEmpty() && s.originalTimezone.length() <= 64) {
            json.put("originalTimezone", s.originalTimezone);
        }
        assertNoForbiddenKeys(json);
        return json;
    }

    public static void assertNoForbiddenKeys(JSONObject json) {
        if (json == null) return;
        Iterator<String> it = json.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (FORBIDDEN_KEYS.contains(k)) {
                throw new SecurityException("Forbidden sensitive payload key: " + k);
            }
        }
    }

    private static String formatDisplayTime(long ms) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(new Date(ms));
    }
}
