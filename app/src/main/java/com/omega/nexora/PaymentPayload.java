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
        JSONObject json = new JSONObject();
        json.put("trx", s.trx);
        json.put("method", s.method);
        json.put("amount", s.amount);
        json.put("receivedAt", s.time);
        json.put("used", false);
        json.put("projectId", backendProjectId.trim());
        json.put("integritySeal", integritySeal);
        json.put("direction", "CREDIT");
        json.put("timeDisplay", formatDisplayTime(s.time));
        if (s.from != null && !s.from.isEmpty() && s.from.length() <= 128) {
            json.put("sender", s.from);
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
