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
}
