package com.omega.nexora;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.core.content.ContextCompat;

import java.text.DateFormat;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Ui {
    private Ui() {}

    public static int dp(Context c, int v) { return (int) (v * c.getResources().getDisplayMetrics().density); }

    public static void pill(TextView tv, String fg, String bg) {
        Context c = tv.getContext();
        tv.setTextColor(Color.parseColor(fg));
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(c, 50));
        d.setColor(Color.parseColor(bg));
        tv.setBackground(d);
        tv.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
    }

    /** Theme-aware pill badge using Light/Dark resource color tokens with optional hairline outline. */
    public static void pillRes(TextView tv, @ColorRes int fgRes, @ColorRes int bgRes) {
        Context c = tv.getContext();
        int fgColor = ContextCompat.getColor(c, fgRes);
        int bgColor = ContextCompat.getColor(c, bgRes);
        tv.setTextColor(fgColor);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(c, 50));
        d.setColor(bgColor);
        d.setStroke(Math.max(1, dp(c, 1) / 2), (fgColor & 0x00FFFFFF) | 0x44000000);
        tv.setBackground(d);
        tv.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
    }

    /** Neutral ASCII amount string (used for search matching and internal non-UI logic). */
    public static String money(double v) {
        return v % 1.0 == 0.0 ? String.valueOf((long) v) : String.format(Locale.US, "%.2f", v);
    }

    /** Locale-aware currency/amount number formatting for UI display. */
    public static String money(Context ctx, double v) {
        Locale loc = activeLocale(ctx);
        NumberFormat nf = NumberFormat.getNumberInstance(loc);
        if (v % 1.0 == 0.0) {
            nf.setMaximumFractionDigits(0);
            nf.setMinimumFractionDigits(0);
        } else {
            nf.setMinimumFractionDigits(2);
            nf.setMaximumFractionDigits(2);
        }
        return nf.format(v);
    }

    /** Locale-aware integer counter formatting for KPIs and charts. */
    public static String count(Context ctx, int value) {
        return NumberFormat.getIntegerInstance(activeLocale(ctx)).format(value);
    }

    /** Locale-aware percentage display (handles RTL/Turkish percent sign placement). */
    public static String percent(Context ctx, int percent) {
        return NumberFormat.getPercentInstance(activeLocale(ctx)).format(percent / 100.0);
    }

    /** Neutral timestamp formatting. */
    public static String time(long ms) {
        return new SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US).format(new Date(ms));
    }

    /** Locale-aware date & time formatting for UI display. */
    public static String time(Context ctx, long ms) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, activeLocale(ctx))
                .format(new Date(ms));
    }

    /**
     * Isolates inherently LTR technical tokens (TrxID, URLs, numeric strings) inside RTL sentences
     * using Unicode First-Strong / LRI-PDI isolates so mixed-script punctuation never reorders.
     */
    public static String ltr(Context ctx, String token) {
        if (token == null) return "";
        if (ctx != null && LocaleManager.isRtl(ctx)) {
            return "\u2066" + token + "\u2069";
        }
        return token;
    }

    public static Locale activeLocale(Context ctx) {
        if (ctx == null) return Locale.ENGLISH;
        android.os.LocaleList locales = ctx.getResources().getConfiguration().getLocales();
        if (!locales.isEmpty()) {
            Locale cfgLoc = locales.get(0);
            if (cfgLoc != null) return cfgLoc;
        }
        return LocaleManager.resolveEffectiveLocale(ctx);
    }

    public static String methodName(String m) {
        if ("bkash".equals(m)) return "bKash";
        if ("nagad".equals(m)) return "Nagad";
        if ("rocket".equals(m)) return "Rocket";
        return m;
    }

    public static String methodColor(String m) {
        if ("bkash".equals(m)) return "#E2136E";
        if ("nagad".equals(m)) return "#F6921E";
        if ("rocket".equals(m)) return "#8C3494";
        return "#0284A8";
    }
}
