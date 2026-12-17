package com.omega.nexora;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.LocaleList;
import android.text.TextUtils;
import android.view.View;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Complete 30-language Locale Manager for NexOra-SMS-Reader.
 *
 * Behavior:
 * - First launch (no stored preference) detects the Android device language.
 * - Matches all 30 supported languages (including zh-CN/zh-TW script & region variants and id/in).
 * - Unsupported device languages safely fall back to English (en).
 * - Supports full RTL layout and text direction for ar, ur, fa, ps.
 */
public final class LocaleManager {
    private LocaleManager() {}

    public static final String TAG_BENGALI = "bn";
    public static final String TAG_ENGLISH = "en";
    public static final String TAG_SYSTEM = "system";

    public static final class LanguageOption {
        public final String tag;
        public final String nativeName;
        public final String englishName;
        public final boolean rtl;

        LanguageOption(String tag, String nativeName, String englishName, boolean rtl) {
            this.tag = tag;
            this.nativeName = nativeName;
            this.englishName = englishName;
            this.rtl = rtl;
        }
    }

    private static final List<LanguageOption> SUPPORTED_OPTIONS = Collections.unmodifiableList(Arrays.asList(
            new LanguageOption("bn", "বাংলা", "Bengali", false),
            new LanguageOption("en", "English", "English", false),
            new LanguageOption("hi", "हिन्दी", "Hindi", false),
            new LanguageOption("ar", "العربية", "Arabic", true),
            new LanguageOption("ur", "اردو", "Urdu", true),
            new LanguageOption("es", "Español", "Spanish", false),
            new LanguageOption("fr", "Français", "French", false),
            new LanguageOption("de", "Deutsch", "German", false),
            new LanguageOption("pt", "Português", "Portuguese", false),
            new LanguageOption("ru", "Русский", "Russian", false),
            new LanguageOption("zh-CN", "简体中文", "Chinese (Simplified)", false),
            new LanguageOption("zh-TW", "繁體中文", "Chinese (Traditional)", false),
            new LanguageOption("ja", "日本語", "Japanese", false),
            new LanguageOption("ko", "한국어", "Korean", false),
            new LanguageOption("tr", "Türkçe", "Turkish", false),
            new LanguageOption("id", "Bahasa Indonesia", "Indonesian", false),
            new LanguageOption("ms", "Bahasa Melayu", "Malay", false),
            new LanguageOption("th", "ไทย", "Thai", false),
            new LanguageOption("vi", "Tiếng Việt", "Vietnamese", false),
            new LanguageOption("it", "Italiano", "Italian", false),
            new LanguageOption("nl", "Nederlands", "Dutch", false),
            new LanguageOption("pl", "Polski", "Polish", false),
            new LanguageOption("fa", "فارسی", "Persian", true),
            new LanguageOption("ps", "پښتو", "Pashto", true),
            new LanguageOption("ne", "नेपाली", "Nepali", false),
            new LanguageOption("si", "සිංහල", "Sinhala", false),
            new LanguageOption("gu", "ગુજરાતી", "Gujarati", false),
            new LanguageOption("mr", "मराठी", "Marathi", false),
            new LanguageOption("ta", "தமிழ்", "Tamil", false),
            new LanguageOption("sw", "Kiswahili", "Swahili", false)
    ));

    private static final List<String> IMPLEMENTED_TAGS;
    private static final Map<String, LanguageOption> OPTION_BY_TAG;
    private static final Set<String> RTL_LANGUAGES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("ar", "ur", "fa", "ps", "he", "iw")));

    static {
        List<String> tags = new ArrayList<>(SUPPORTED_OPTIONS.size());
        Map<String, LanguageOption> map = new HashMap<>(SUPPORTED_OPTIONS.size() * 2);
        for (LanguageOption opt : SUPPORTED_OPTIONS) {
            tags.add(opt.tag);
            map.put(opt.tag.toLowerCase(Locale.ROOT), opt);
        }
        IMPLEMENTED_TAGS = Collections.unmodifiableList(tags);
        OPTION_BY_TAG = Collections.unmodifiableMap(map);
    }

    public static List<LanguageOption> supportedOptions() {
        return SUPPORTED_OPTIONS;
    }

    public static List<String> implementedLanguageTags() {
        return IMPLEMENTED_TAGS;
    }

    public static List<String> plannedFutureLanguageTags() {
        return Collections.emptyList();
    }

    public static boolean isLanguageImplemented(String tag) {
        return findSupportedTagOrNull(tag) != null;
    }

    public static boolean isRtlLocale(Locale locale) {
        if (locale == null) return false;
        String lang = locale.getLanguage().toLowerCase(Locale.ROOT);
        if (RTL_LANGUAGES.contains(lang)) return true;
        return TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL;
    }

    /**
     * Returns persisted selection ("system" on first launch, or one of the 30 canonical language tags).
     */
    public static String getStoredSelection(Context context) {
        String stored = Prefs.languageTag(context);
        if (stored == null || stored.trim().isEmpty() || TAG_SYSTEM.equalsIgnoreCase(stored.trim())) {
            return TAG_SYSTEM;
        }
        String matched = findSupportedTagOrNull(stored);
        return matched != null ? matched : TAG_ENGLISH;
    }

    /**
     * Resolves the effective Locale from stored user choice or device system language.
     * Unsupported device languages safely fall back to English (en).
     */
    public static Locale resolveEffectiveLocale(Context context) {
        String selection = getStoredSelection(context);
        if (TAG_SYSTEM.equals(selection)) {
            Locale sys = getSystemLocale();
            String matched = matchLocaleToSupportedTag(sys);
            return matched != null ? toLocale(matched) : Locale.ENGLISH;
        }
        return toLocale(selection);
    }

    public static String resolveEffectiveTag(Context context) {
        String selection = getStoredSelection(context);
        if (TAG_SYSTEM.equals(selection)) {
            String matched = matchLocaleToSupportedTag(getSystemLocale());
            return matched != null ? matched : TAG_ENGLISH;
        }
        return selection;
    }

    public static Locale toLocale(String rawTag) {
        String tag = findSupportedTagOrNull(rawTag);
        if (tag == null) return Locale.ENGLISH;
        switch (tag) {
            case "bn":
                return new Locale("bn", "BD");
            case "zh-CN":
                return Locale.SIMPLIFIED_CHINESE;
            case "zh-TW":
                return Locale.TRADITIONAL_CHINESE;
            case "id":
                return new Locale("id");
            case "hi":
                return new Locale("hi", "IN");
            case "th":
                return new Locale("th", "TH");
            default:
                return new Locale(tag);
        }
    }

    public static Context wrap(Context base) {
        if (base == null) return null;
        Locale target = resolveEffectiveLocale(base);
        return applyLocaleToContext(base, target);
    }

    public static Context applyLocaleToContext(Context base, Locale target) {
        if (base == null) return null;
        Locale effective = target != null ? target : Locale.ENGLISH;
        Resources res = base.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        if (Build.VERSION.SDK_INT >= 24) {
            config.setLocale(effective);
            config.setLocales(new LocaleList(effective));
        } else {
            config.locale = effective;
        }
        config.setLayoutDirection(effective);
        return base.createConfigurationContext(config);
    }

    public static boolean isRtl(Context context) {
        if (context == null) return false;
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
        if (selectionTag == null || selectionTag.trim().isEmpty()
                || TAG_SYSTEM.equalsIgnoreCase(selectionTag.trim())) {
            sanitized = TAG_SYSTEM;
        } else {
            String matched = findSupportedTagOrNull(selectionTag);
            sanitized = matched != null ? matched : TAG_ENGLISH;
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
        if (selectionTag == null || selectionTag.trim().isEmpty()
                || TAG_SYSTEM.equalsIgnoreCase(selectionTag.trim())) {
            String effective = resolveEffectiveTag(context);
            LanguageOption effOpt = OPTION_BY_TAG.get(effective.toLowerCase(Locale.ROOT));
            String sysTitle = context.getString(R.string.lang_system_default);
            return effOpt != null ? sysTitle + " (" + effOpt.nativeName + ")" : sysTitle;
        }
        String matched = findSupportedTagOrNull(selectionTag);
        if (matched != null) {
            LanguageOption opt = OPTION_BY_TAG.get(matched.toLowerCase(Locale.ROOT));
            if (opt != null) return opt.nativeName;
        }
        return "English";
    }

    static String matchLocaleToSupportedTag(Locale locale) {
        if (locale == null) return null;
        String lang = locale.getLanguage().toLowerCase(Locale.ROOT);
        if ("in".equals(lang) || "id".equals(lang)) {
            return "id";
        }
        if ("zh".equals(lang)) {
            String script = locale.getScript();
            String country = locale.getCountry().toUpperCase(Locale.ROOT);
            if ("Hant".equalsIgnoreCase(script) || "TW".equals(country) || "HK".equals(country) || "MO".equals(country)) {
                return "zh-TW";
            }
            return "zh-CN";
        }
        LanguageOption direct = OPTION_BY_TAG.get(lang);
        return direct != null ? direct.tag : null;
    }

    static String findSupportedTagOrNull(String rawTag) {
        if (rawTag == null) return null;
        String clean = rawTag.trim().replace('_', '-');
        if (clean.isEmpty()) return null;
        String lower = clean.toLowerCase(Locale.ROOT);

        LanguageOption exact = OPTION_BY_TAG.get(lower);
        if (exact != null) return exact.tag;

        if (lower.startsWith("zh")) {
            if (lower.contains("-tw") || lower.contains("-hk") || lower.contains("-mo")
                    || lower.contains("-hant") || lower.contains("-rtw")) {
                return "zh-TW";
            }
            return "zh-CN";
        }
        if ("in".equals(lower) || lower.startsWith("in-") || "id".equals(lower) || lower.startsWith("id-")) {
            return "id";
        }

        int sep = lower.indexOf('-');
        String base = sep > 0 ? lower.substring(0, sep) : lower;
        LanguageOption baseOpt = OPTION_BY_TAG.get(base);
        return baseOpt != null ? baseOpt.tag : null;
    }

    private static Locale getSystemLocale() {
        LocaleList list = Resources.getSystem().getConfiguration().getLocales();
        if (!list.isEmpty()) {
            return list.get(0);
        }
        return Locale.getDefault();
    }
}
