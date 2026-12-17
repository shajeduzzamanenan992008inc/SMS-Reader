package com.omega.nexora;

import android.content.Context;

/**
 * Controls which SMS categories the user has explicitly consented to capture and sync.
 * Default is strictly PAYMENT_ONLY.
 * ALL_ELIGIBLE_SMS requires explicit user toggle + confirmation consent and STILL
 * blocks sensitive OTPs, PINs, passwords, and login verification messages.
 */
public final class SmsScopePolicy {
    private SmsScopePolicy() {}

    public static final String MODE_PAYMENT_ONLY = "PAYMENT_ONLY";
    public static final String MODE_ALL_ELIGIBLE_SMS = "ALL_ELIGIBLE_SMS";

    public enum Scope {
        PAYMENT_ONLY(MODE_PAYMENT_ONLY),
        ALL_ELIGIBLE_SMS(MODE_ALL_ELIGIBLE_SMS);

        public final String wire;

        Scope(String wire) {
            this.wire = wire;
        }
    }

    public static Scope current(Context c) {
        if (c == null) return Scope.PAYMENT_ONLY;
        if (Prefs.smsScopeConsentGranted(c) && MODE_ALL_ELIGIBLE_SMS.equals(Prefs.smsSyncScope(c))) {
            return Scope.ALL_ELIGIBLE_SMS;
        }
        return Scope.PAYMENT_ONLY;
    }

    public static boolean isAllEligibleEnabled(Context c) {
        return current(c) == Scope.ALL_ELIGIBLE_SMS;
    }

    public static void setPaymentOnly(Context c) {
        if (c == null) return;
        Prefs.setSmsSyncScope(c, MODE_PAYMENT_ONLY);
        Prefs.setSmsScopeConsentGranted(c, false);
    }

    public static void grantAllEligibleConsent(Context c) {
        if (c == null) return;
        Prefs.setSmsScopeConsentGranted(c, true);
        Prefs.setSmsScopeConsentAt(c, System.currentTimeMillis());
        Prefs.setSmsSyncScope(c, MODE_ALL_ELIGIBLE_SMS);
    }
}
