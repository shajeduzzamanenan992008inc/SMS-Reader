package com.omega.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

import java.util.Arrays;

/**
 * 7-day transaction volume bar chart supporting Light/Dark theming, RTL bar ordering,
 * locale-formatted numerals, and reduced-motion-safe bar rise animation.
 */
public class BarChartView extends View {
    private int[] values = new int[7];
    private String[] labels = new String[]{"", "", "", "", "", "", ""};
    private float animProgress = 1f;
    private ValueAnimator animator;
    private final float d;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BarChartView(Context ctx) { this(ctx, null); }

    public BarChartView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        d = getResources().getDisplayMetrics().density;
        lab.setTextAlign(Paint.Align.CENTER);
        lab.setTextSize(12 * d);
        num.setTextAlign(Paint.Align.CENTER);
        num.setTextSize(12 * d);
        num.setFakeBoldText(true);
    }

    public void setData(int[] v, String[] l) {
        boolean changed = !Arrays.equals(values, v);
        values = v != null ? v : new int[7];
        labels = l != null ? l : new String[]{"", "", "", "", "", "", ""};
        if (!changed) {
            invalidate();
            return;
        }
        if (animator != null) animator.cancel();
        if (MotionHelper.isReducedMotion(getContext()) || !isAttachedToWindow()) {
            animProgress = 1f;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(0.25f, 1f);
        animator.setDuration(MotionHelper.DURATION_CHART_MS);
        animator.setInterpolator(MotionHelper.easeOutExpo());
        animator.addUpdateListener(a -> {
            animProgress = (Float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) animator.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        Context ctx = getContext();
        int mutedColor = ContextCompat.getColor(ctx, R.color.nx_text_muted);
        int activeColor = ContextCompat.getColor(ctx, R.color.nx_primary_cyan);
        int inactiveColor = ContextCompat.getColor(ctx, R.color.nx_bar_inactive);
        lab.setColor(mutedColor);
        num.setColor(activeColor);

        int n = values.length;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || n == 0) return;

        float labelH = 30 * d, topSpace = 20 * d, minBar = 9 * d;
        float maxBar = Math.max(minBar, h - labelH - topSpace);
        float slot = w / n;
        float bw = slot * 0.42f;
        int maxV = 1;
        for (int v : values) maxV = Math.max(maxV, v);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;

        for (int i = 0; i < n; i++) {
            int drawIndex = rtl ? (n - 1 - i) : i;
            float cx = slot * drawIndex + slot / 2;
            float targetH = minBar + (maxBar - minBar) * values[i] / maxV;
            float bh = minBar + (targetH - minBar) * animProgress;
            float bottom = h - labelH;
            float top = bottom - bh;
            bar.setColor(i == n - 1 ? activeColor : inactiveColor);
            float r = Math.min(bw / 2, bh / 2);
            c.drawRoundRect(cx - bw / 2, top, cx + bw / 2, bottom, r, r, bar);
            if (values[i] > 0) c.drawText(Ui.count(ctx, values[i]), cx, top - 6 * d, num);
            String l = i < labels.length ? labels[i] : "";
            c.drawText(l, cx, h - 6 * d, lab);
        }
    }
}
