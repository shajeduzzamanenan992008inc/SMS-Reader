package com.omega.nexora;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.LocaleList;
import android.view.View;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Persistent, future-ready Locale Manager for NexOra-SMS-Reader.
 *
 * Currently implemented languages:
 * - bn-BD (Bengali - default on first launch)
 * - en (English - fallback for missing/unimplemented translations)
 *
 * Future-ready language slots (not enabled until full translations exist):
 * hi, ar, ur, zh, fr, es.
 */
public final class LocaleManager {
    private LocaleManager() {}

    public static final String TAG_BENGALI = "bn-BD";
    public static final String TAG_ENGLISH = "en";
    public static final String TAG_SYSTEM = "system";

    private static final List<String> IMPLEMENTED_TAGS = Collections.unmodifiableList(
            Arrays.asList(TAG_BENGALI, TAG_ENGLISH));
    private static final List<String> PLANNED_FUTURE_TAGS = Collections.unmodifiableList(
            Arrays.asList("hi", "ar", "ur", "zh", "fr", "es"));
    private static final List<String> RTL_LANGUAGES = Collections.unmodifiableList(
            Arrays.asList("ar", "ur", "fa", "he", "iw"));

    public static List<String> implementedLanguageTags() {
        return IMPLEMENTED_TAGS;
    }

    public static List<String> plannedFutureLanguageTags() {
        return PLANNED_FUTURE_TAGS;
    }

    public static boolean isLanguageImplemented(String tag) {
        if (tag == null) return false;
        String norm = normalizeTag(tag);
        return "bn".equals(norm) || "en".equals(norm);
    }

    public static boolean isRtlLocale(Locale locale) {
        if (locale == null) return false;
        return RTL_LANGUAGES.contains(locale.getLanguage().toLowerCase(Locale.ROOT));
    }

    /** Returns persisted user selection ("bn-BD", "en", or "system"). Defaults to "bn-BD" on first launch. */
    public static String getStoredSelection(Context context) {
        String stored = Prefs.languageTag(context);
        if (stored == null || stored.trim().isEmpty()) {
            return TAG_BENGALI;
        }
        if (TAG_SYSTEM.equalsIgnoreCase(stored.trim())) {
            return TAG_SYSTEM;
        }
        String norm = normalizeTag(stored);
        return "bn".equals(norm) ? TAG_BENGALI : TAG_ENGLISH;
    }

    /**
     * Resolves the effective Locale object from user preference or Android system locale.
     * Any unimplemented language safely falls back to English.
     */
    public static Locale resolveEffectiveLocale(Context context) {
        String selection = getStoredSelection(context);
        if (TAG_SYSTEM.equals(selection)) {
            Locale sys = getSystemLocale();
            String lang = sys.getLanguage().toLowerCase(Locale.ROOT);
            if ("bn".equals(lang)) {
                return new Locale("bn", "BD");
            }
            // Support RTL direction check cleanly when a system RTL language is active,
            // while keeping UI strings falling back to English (res/values/strings.xml).
            if (RTL_LANGUAGES.contains(lang)) {
                return sys;
            }
            return Locale.ENGLISH;
        }
        if (TAG_BENGALI.equals(selection)) {
            return new Locale("bn", "BD");
        }
        return Locale.ENGLISH;
    }

    public static Context wrap(Context base) {
        if (base == null) return null;
        Locale target = resolveEffectiveLocale(base);
        return applyLocaleToContext(base, target);
    }

    public static Context applyLocaleToContext(Context base, Locale target) {
        Locale.setDefault(target);
        Resources res = base.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        if (Build.VERSION.SDK_INT >= 24) {
            config.setLocale(target);
            config.setLocales(new LocaleList(target));
        } else {
            config.locale = target;
        }
        config.setLayoutDirection(target);
        return base.createConfigurationContext(config);
    }

    public static boolean isRtl(Context context) {
        return isRtlLocale(resolveEffectiveLocale(context))
                || context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    public static void applyAppCompatLocale(Context context) {
        String selection = getStoredSelection(context);
        if (TAG_SYSTEM.equals(selection)) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList());
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(selection));
        }
    }

    /** Persists selection without resetting projects, SMS, or keys, and applies locale immediately. */
    public static void setLanguageAndApply(Context context, String selectionTag) {
        String sanitized;
        if (TAG_SYSTEM.equalsIgnoreCase(selectionTag)) {
            sanitized = TAG_SYSTEM;
        } else if ("bn".equals(normalizeTag(selectionTag))) {
            sanitized = TAG_BENGALI;
        } else {
            sanitized = TAG_ENGLISH;
        }
        Prefs.setLanguageTag(context, sanitized);
        applyAppCompatLocale(context);
    }

    /** Convenience helper to persist and recreate the active Activity cleanly. */
    public static void switchLanguage(Activity activity, String selectionTag) {
        setLanguageAndApply(activity, selectionTag);
        activity.recreate();
    }

    public static String nativeLabel(Context context, String selectionTag) {
        if (TAG_BENGALI.equals(selectionTag) || "bn".equals(normalizeTag(selectionTag))) {
            return context.getString(R.string.lang_bn_native);
        }
        if (TAG_SYSTEM.equalsIgnoreCase(selectionTag)) {
            return context.getString(R.string.lang_system_default);
        }
        return context.getString(R.string.lang_en_native);
    }

    private static Locale getSystemLocale() {
        LocaleList list = Resources.getSystem().getConfiguration().getLocales();
        return list.isEmpty() ? Locale.getDefault() : list.get(0);
    }

    private static String normalizeTag(String tag) {
        if (tag == null) return "";
        String lower = tag.trim().toLowerCase(Locale.ROOT);
        int sep = lower.indexOf('-');
        if (sep < 0) sep = lower.indexOf('_');
        return sep > 0 ? lower.substring(0, sep) : lower;
    }
}
