package com.omega.nexora;

import android.content.Context;

/**
 * Enforces the strict Payment-Only product boundary.
 * Personal conversations, OTPs, PINs, passwords, login/verification codes,
 * and unknown/unclassified SMS are NEVER processed, stored, or uploaded.
 */
public final class SmsScopePolicy {
    private SmsScopePolicy() {}

    public static final String MODE_PAYMENT_ONLY = "PAYMENT_ONLY";

    public enum Scope {
        PAYMENT_ONLY(MODE_PAYMENT_ONLY);

        public final String wire;

        Scope(String wire) {
            this.wire = wire;
        }
    }

    public static Scope current(Context c) {
        return Scope.PAYMENT_ONLY;
    }

    public static boolean isAllEligibleEnabled(Context c) {
        return false;
    }

    public static void setPaymentOnly(Context c) {
        if (c == null) return;
        Prefs.setSmsSyncScope(c, MODE_PAYMENT_ONLY);
        Prefs.setSmsScopeConsentGranted(c, false);
    }
}
