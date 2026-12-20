package com.omega.nexora;

import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Centralized multilingual-safe typography engine for NexOra-SMS-Reader.
 *
 * Uses bundled local fonts:
 * - Orbitron (R.font.orbitron): futuristic sci-fi display font for Latin headers & ASCII KPI stats
 * - Inter (R.font.inter): crisp UI sans-serif for Latin body copy, buttons, settings, and dialogs
 *
 * Script-Safety Rule:
 * Non-Latin scripts (bn, ar, ur, fa, ps, hi, ne, si, gu, mr, ta, th, zh-CN, zh-TW, ja, ko, ru)
 * and any text containing glyphs unsupported by Orbitron/Inter fall back cleanly to native system
 * sans-serif so Bengali conjuncts, Arabic shaping, Devanagari, and CJK glyphs never render tofu boxes.
 */
public final class NexoraTypography {

    private static final Set<String> LATIN_LOCALES = new HashSet<>(Arrays.asList(
            "en", "es", "fr", "de", "pt", "tr", "id", "in", "ms", "vi", "it", "nl", "pl", "sw"
    ));

    private static volatile Typeface cachedOrbitron;
    private static volatile Typeface cachedOrbitronBold;
    private static volatile Typeface cachedInter;
    private static volatile Typeface cachedInterBold;
    private static volatile boolean fontsLoadedAttempted = false;
    private static final ThreadLocal<Paint> PROBE_PAINT = new ThreadLocal<Paint>() {
        @Override
        protected Paint initialValue() {
            return new Paint();
        }
    };

    private NexoraTypography() {}

    public static boolean isLatinLocale(Context ctx) {
        if (ctx == null) return true;
        String tag = LocaleManager.resolveEffectiveTag(ctx);
        return LATIN_LOCALES.contains(tag);
    }

    public static Typeface getOrbitron(Context ctx, boolean bold) {
        ensureLoaded(ctx);
        Typeface tf = bold ? cachedOrbitronBold : cachedOrbitron;
        return tf != null ? tf : Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    public static Typeface getInter(Context ctx, boolean bold) {
        ensureLoaded(ctx);
        Typeface tf = bold ? cachedInterBold : cachedInter;
        return tf != null ? tf : Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    private static void ensureLoaded(Context ctx) {
        if (fontsLoadedAttempted || ctx == null) return;
        fontsLoadedAttempted = true;
        try {
            Typeface orb = ResourcesCompat.getFont(ctx, R.font.orbitron);
            if (orb != null) {
                cachedOrbitron = orb;
                cachedOrbitronBold = Typeface.create(orb, Typeface.BOLD);
            }
        } catch (Exception ignored) {
            cachedOrbitron = null;
            cachedOrbitronBold = null;
        }
        try {
            Typeface inter = ResourcesCompat.getFont(ctx, R.font.inter);
            if (inter != null) {
                cachedInter = inter;
                cachedInterBold = Typeface.create(inter, Typeface.BOLD);
            }
        } catch (Exception ignored) {
            cachedInter = null;
            cachedInterBold = null;
        }
    }

    /**
     * Verifies every visible character in {@code text} belongs to Latin/ASCII scripts supported by
     * Orbitron/Inter and, on runtimes with native glyph tables, passes {@link Paint#hasGlyph(String)}.
     * Non-Latin scripts stay on native system fonts so Bengali conjuncts, Arabic shaping, Devanagari,
     * and CJK glyphs never render tofu boxes.
     */
    public static boolean canRenderCleanly(Typeface tf, CharSequence text) {
        if (tf == null) return false;
        if (text == null || text.length() == 0) return true;
        Paint p = PROBE_PAINT.get();
        if (p == null) {
            p = new Paint();
        }
        p.setTypeface(tf);
        boolean supportsHasGlyphProbe = p.hasGlyph("A");
        int len = text.length();
        for (int i = 0; i < len; ) {
            int cp = Character.codePointAt(text, i);
            int charCount = Character.charCount(cp);
            if (!Character.isWhitespace(cp)) {
                boolean isLatinOrAscii = cp <= 0x024F
                        || (cp >= 0x1E00 && cp <= 0x1EFF)
                        || cp == 0x2022 || cp == 0x2026 || cp == 0x2013 || cp == 0x2014;
                if (!isLatinOrAscii) {
                    return false;
                }
                if (supportsHasGlyphProbe && !p.hasGlyph(text.subSequence(i, i + charCount).toString())) {
                    return false;
                }
            }
            i += charCount;
        }
        return true;
    }

    /**
     * Picks the safest display typeface: Orbitron for Latin-script titles / pure ASCII counters,
     * otherwise native bold SANS_SERIF.
     */
    public static Typeface resolveDisplayTypeface(Context ctx, CharSequence text) {
        ensureLoaded(ctx);
        if (cachedOrbitronBold != null && isLatinLocale(ctx) && canRenderCleanly(cachedOrbitronBold, text)) {
            return cachedOrbitronBold;
        }
        return Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    }

    /**
     * Picks the safest numeric stat typeface: Orbitron when glyphs are ASCII/Latin-safe (e.g. "42", "85%"),
     * Inter when currency symbol or extended Latin is present, or native SANS_SERIF for Bengali/Arabic digits.
     */
    public static Typeface resolveStatTypeface(Context ctx, CharSequence text) {
        ensureLoaded(ctx);
        if (cachedOrbitronBold != null && canRenderCleanly(cachedOrbitronBold, text)) {
            return cachedOrbitronBold;
        }
        if (cachedInterBold != null && isLatinLocale(ctx) && canRenderCleanly(cachedInterBold, text)) {
            return cachedInterBold;
        }
        return Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    }

    /** Picks Inter for Latin UI copy, or native SANS_SERIF for non-Latin scripts. */
    public static Typeface resolveUiTypeface(Context ctx, CharSequence text, boolean bold) {
        ensureLoaded(ctx);
        Typeface inter = bold ? cachedInterBold : cachedInter;
        if (inter != null && isLatinLocale(ctx) && canRenderCleanly(inter, text)) {
            return inter;
        }
        return Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** Picks Inter for Latin EditText content & hint, or native SANS_SERIF if either uses non-Latin glyphs. */
    public static Typeface resolveEditTextTypeface(Context ctx, CharSequence text, CharSequence hint, boolean bold) {
        ensureLoaded(ctx);
        Typeface inter = bold ? cachedInterBold : cachedInter;
        boolean hasText = text != null && text.length() > 0;
        boolean hasHint = hint != null && hint.length() > 0;
        boolean textOk = !hasText || canRenderCleanly(inter, text);
        boolean hintOk = !hasHint || canRenderCleanly(inter, hint);
        if (inter != null && isLatinLocale(ctx) && textOk && hintOk) {
            return inter;
        }
        return Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    /** Applies display typeface and subtle controlled cyan text glow to major headings. */
    public static void applyDisplayTitle(TextView tv, boolean glow) {
        if (tv == null) return;
        Context ctx = tv.getContext();
        Typeface tf = resolveDisplayTypeface(ctx, tv.getText());
        tv.setTypeface(tf);
        tv.setTextScaleX(1f);
        if (!isLatinLocale(ctx) || tf != cachedOrbitronBold) {
            tv.setLetterSpacing(0f);
            tv.setAllCaps(false);
        }
        applyHeadingGlow(tv, glow);
    }

    /** Applies subtle cyan glow shadow on selected headings, adapted cleanly to Dark/Light contrast. */
    public static void applyHeadingGlow(TextView tv, boolean enabled) {
        if (tv == null) return;
        Context ctx = tv.getContext();
        if (!enabled) {
            tv.setShadowLayer(0f, 0f, 0f, 0);
            return;
        }
        boolean dark = ThemeManager.isDarkActive(ctx);
        int glowColor = ContextCompat.getColor(ctx, R.color.nx_electric_cyan);
        float d = ctx.getResources().getDisplayMetrics().density;
        int alpha = dark ? 115 : 40;
        int shadow = (glowColor & 0x00FFFFFF) | (alpha << 24);
        tv.setShadowLayer((dark ? 7f : 3f) * d, 0f, 0f, shadow);
    }

    private static final View.OnLayoutChangeListener STAT_LAYOUT_LISTENER = (v, l, t, r, b, ol, ot, or, ob) -> {
        int width = r - l;
        if (width > 0 && v instanceof TextView) {
            applyStatGradientShader((TextView) v, width);
        }
    };

    /** Applies numeric stat font + optional horizontal gradient shader (Cyan -> Aqua -> Soft White). */
    public static void applyNumericStat(TextView tv, boolean gradientShader) {
        if (tv == null) return;
        Context ctx = tv.getContext();
        tv.setTypeface(resolveStatTypeface(ctx, tv.getText()));
        Object existing = tv.getTag(R.id.tag_stat_layout_listener);
        if (!gradientShader) {
            if (existing instanceof View.OnLayoutChangeListener) {
                tv.removeOnLayoutChangeListener((View.OnLayoutChangeListener) existing);
                tv.setTag(R.id.tag_stat_layout_listener, null);
            }
            if (tv.getPaint().getShader() != null) {
                tv.getPaint().setShader(null);
                tv.setTag(R.id.tag_stat_shader_key, null);
                tv.invalidate();
            }
            return;
        }
        if (existing != STAT_LAYOUT_LISTENER) {
            if (existing instanceof View.OnLayoutChangeListener) {
                tv.removeOnLayoutChangeListener((View.OnLayoutChangeListener) existing);
            }
            tv.setTag(R.id.tag_stat_layout_listener, STAT_LAYOUT_LISTENER);
            tv.addOnLayoutChangeListener(STAT_LAYOUT_LISTENER);
        }
        if (tv.getWidth() > 0) {
            applyStatGradientShader(tv, tv.getWidth());
        }
    }

    private static void applyStatGradientShader(TextView tv, int width) {
        Context ctx = tv.getContext();
        boolean dark = ThemeManager.isDarkActive(ctx);
        long key = (((long) width) << 1) | (dark ? 1L : 0L);
        Object prevKey = tv.getTag(R.id.tag_stat_shader_key);
        if (prevKey instanceof Long && (Long) prevKey == key && tv.getPaint().getShader() != null) {
            return;
        }
        int start = dark ? ContextCompat.getColor(ctx, R.color.nx_soft_white)
                : ContextCompat.getColor(ctx, R.color.nx_gold);
        int mid = dark ? ContextCompat.getColor(ctx, R.color.nx_electric_cyan)
                : ContextCompat.getColor(ctx, R.color.nx_primary_cyan);
        int end = dark ? ContextCompat.getColor(ctx, R.color.nx_aqua_glow)
                : ContextCompat.getColor(ctx, R.color.nx_neon_blue);
        tv.setTag(R.id.tag_stat_shader_key, key);
        tv.getPaint().setShader(new LinearGradient(
                0f, 0f, width, 0f,
                new int[]{start, mid, end},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));
        tv.invalidate();
    }

    /** Walks a layout subtree and applies NexOra typography safely according to view tags and script rules. */
    public static void applyToTree(View root) {
        if (root == null) return;
        Context ctx = root.getContext();
        if (root instanceof TextView && !(root instanceof EditText)) {
            TextView tv = (TextView) root;
            Object tagObj = tv.getTag();
            String tag = tagObj instanceof String ? (String) tagObj : "";
            boolean bold = tv.getTypeface() != null && tv.getTypeface().isBold();
            if ("nx_display_glow".equals(tag)) {
                applyDisplayTitle(tv, true);
            } else if ("nx_display".equals(tag)) {
                applyDisplayTitle(tv, false);
            } else if ("nx_title_glow".equals(tag)) {
                Typeface tf = resolveUiTypeface(ctx, tv.getText(), true);
                tv.setTypeface(tf);
                tv.setLetterSpacing(0f);
                tv.setTextScaleX(1f);
                tv.setAllCaps(false);
                applyHeadingGlow(tv, true);
            } else if ("nx_stat_gradient".equals(tag)) {
                applyNumericStat(tv, true);
            } else if ("nx_stat".equals(tag)) {
                applyNumericStat(tv, false);
            } else if (!"nx_mono".equals(tag)) {
                Typeface tf = resolveUiTypeface(ctx, tv.getText(), bold);
                tv.setTypeface(tf);
                tv.setTextScaleX(1f);
                if (!isLatinLocale(ctx) || !canRenderCleanly(tf, tv.getText())) {
                    tv.setLetterSpacing(0f);
                    tv.setAllCaps(false);
                }
            }
        } else if (root instanceof EditText) {
            EditText et = (EditText) root;
            Object tagObj = et.getTag();
            String tag = tagObj instanceof String ? (String) tagObj : "";
            if (!"nx_mono".equals(tag)) {
                Typeface tf = resolveEditTextTypeface(ctx, et.getText(), et.getHint(), false);
                et.setTypeface(tf);
                et.setTextScaleX(1f);
                if (!isLatinLocale(ctx)
                        || !canRenderCleanly(tf, et.getText())
                        || !canRenderCleanly(tf, et.getHint())) {
                    et.setLetterSpacing(0f);
                }
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyToTree(vg.getChildAt(i));
            }
        }
    }
}
