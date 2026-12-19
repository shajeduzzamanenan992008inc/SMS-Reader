package com.omega.nexora;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private Prefs() {}

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("nexora_sms", Context.MODE_PRIVATE);
    }

    public static boolean keepAlive(Context c) { return sp(c).getBoolean("keepAlive", true); }
    public static void setKeepAlive(Context c, boolean v) { sp(c).edit().putBoolean("keepAlive", v).apply(); }

    public static long lastOk(Context c) { return sp(c).getLong("lastOk", 0L); }
    public static String lastError(Context c) { return sp(c).getString("lastError", ""); }

    public static void setOk(Context c) {
        sp(c).edit().putLong("lastOk", System.currentTimeMillis()).putString("lastError", "").apply();
    }
    public static void setError(Context c, String msg) { sp(c).edit().putString("lastError", msg).apply(); }

    /** Empty/unset on first launch so LocaleManager detects the Android system language cleanly. */
    public static String languageTag(Context c) {
        return sp(c).getString("app_language", "");
    }

    public static void setLanguageTag(Context c, String tag) {
        sp(c).edit().putString("app_language", tag).commit();
    }

    /** Theme preference: "system" (default), "dark", or "light". */
    public static String themeMode(Context c) {
        return sp(c).getString("app_theme_mode", ThemeManager.MODE_SYSTEM);
    }

    public static void setThemeMode(Context c, String mode) {
        sp(c).edit().putString("app_theme_mode", mode).commit();
    }

    /** Optional in-app Reduced Motion override (in addition to Android Animator duration scale). */
    public static boolean reducedMotion(Context c) {
        return sp(c).getBoolean("app_reduced_motion", false);
    }

    public static void setReducedMotion(Context c, boolean enabled) {
        sp(c).edit().putBoolean("app_reduced_motion", enabled).commit();
    }

    /** Phase 2.4 SMS sync scope (default PAYMENT_ONLY; ALL_ELIGIBLE_SMS requires explicit user consent). */
    public static String smsSyncScope(Context c) {
        return sp(c).getString("sms_sync_scope", SmsScopePolicy.MODE_PAYMENT_ONLY);
    }

    public static void setSmsSyncScope(Context c, String mode) {
        sp(c).edit().putString("sms_sync_scope", mode).commit();
    }

    public static boolean smsScopeConsentGranted(Context c) {
        return sp(c).getBoolean("sms_scope_consent_granted", false);
    }

    public static void setSmsScopeConsentGranted(Context c, boolean granted) {
        sp(c).edit().putBoolean("sms_scope_consent_granted", granted).commit();
    }

    public static long smsScopeConsentAt(Context c) {
        return sp(c).getLong("sms_scope_consent_at", 0L);
    }

    public static void setSmsScopeConsentAt(Context c, long ts) {
        sp(c).edit().putLong("sms_scope_consent_at", ts).commit();
    }

    /** Versioned consent tracking for Play-compliant prominent disclosures. */
    public static final int DISCLOSURE_VERSION = 1;
    public static final String DISCLOSURE_SMS = "sms";
    public static final String DISCLOSURE_BACKGROUND = "background";
    public static final String DISCLOSURE_BATTERY = "battery";

    public static boolean disclosureAccepted(Context c, String key) {
        return sp(c).getInt("disclosure_ver_" + key, 0) >= DISCLOSURE_VERSION;
    }

    public static long disclosureAcceptedAt(Context c, String key) {
        return sp(c).getLong("disclosure_at_" + key, 0L);
    }

    public static void setDisclosureAccepted(Context c, String key, boolean accepted) {
        SharedPreferences.Editor ed = sp(c).edit();
        if (accepted) {
            ed.putInt("disclosure_ver_" + key, DISCLOSURE_VERSION)
              .putLong("disclosure_at_" + key, System.currentTimeMillis());
        } else {
            ed.remove("disclosure_ver_" + key)
              .remove("disclosure_at_" + key);
        }
        ed.commit();
    }

    /** Persisted device installation identifier used for one-time reader key attribution. */
    public static String installationDeviceId(Context c) {
        String id = sp(c).getString("nexora_device_install_id", "");
        if (id == null || id.trim().isEmpty()) {
            id = "nxdev-" + java.util.UUID.randomUUID().toString();
            sp(c).edit().putString("nexora_device_install_id", id).commit();
        }
        return id;
    }
}
