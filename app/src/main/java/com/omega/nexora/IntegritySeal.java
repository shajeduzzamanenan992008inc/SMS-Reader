package com.omega.nexora;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Deterministic SHA-256 integrity seal helper for project-scoped payment payloads. */
public final class IntegritySeal {
    private IntegritySeal() {}

    public static String compute(String projectId, String trx, String method, double amount, long receivedAt) {
        try {
            String canonical = projectId + "|" + trx + "|" + method + "|"
                    + String.format(Locale.US, "%.2f", amount) + "|" + receivedAt;
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
