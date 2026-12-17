package com.omega.nexora;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;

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

    public static String money(double v) {
        return v % 1.0 == 0.0 ? String.valueOf((long) v) : String.format(Locale.US, "%.2f", v);
    }

    public static String time(long ms) {
        return new SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US).format(new Date(ms));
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
        return "#8AA0C0";
    }
}
