package com.omega.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

import java.util.Arrays;

/**
 * 7-day transaction volume bar chart supporting Light/Dark theming, RTL bar ordering,
 * smooth bar transitions from previous values, subtle active bar glow,
 * locale-formatted numerals, and reduced-motion-safe animation.
 */
public class BarChartView extends View {
    private int[] prevValues = new int[7];
    private int[] values = new int[7];
    private String[] labels = new String[]{"", "", "", "", "", "", ""};
    private float animProgress = 1f;
    private ValueAnimator animator;
    private final float d;
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lab = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private LinearGradient activeBarShader;
    private float cachedTopSpace = -1f;
    private float cachedBottom = -1f;
    private int cachedActiveColor = 0;
    private int cachedActiveEndColor = 0;

    public BarChartView(Context ctx) { this(ctx, null); }

    public BarChartView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        d = getResources().getDisplayMetrics().density;
        lab.setTextAlign(Paint.Align.CENTER);
        lab.setTextSize(11.5f * d);
        num.setTextAlign(Paint.Align.CENTER);
        num.setTextSize(11.5f * d);
        num.setFakeBoldText(true);
        gridLine.setStrokeWidth(Math.max(1f, d * 0.65f));
    }

    public void setData(int[] v, String[] l) {
        int[] next = v != null ? v : new int[7];
        boolean changed = !Arrays.equals(values, next);
        labels = l != null ? l : new String[]{"", "", "", "", "", "", ""};
        if (!changed) {
            invalidate();
            return;
        }
        prevValues = Arrays.copyOf(values, values.length);
        values = Arrays.copyOf(next, next.length);
        if (animator != null) animator.cancel();
        if (MotionHelper.isReducedMotion(getContext()) || !isAttachedToWindow()) {
            animProgress = 1f;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f);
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
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        Context ctx = getContext();
        int mutedColor = ContextCompat.getColor(ctx, R.color.nx_text_muted);
        int activeColor = ContextCompat.getColor(ctx, R.color.nx_electric_cyan);
        int activeEndColor = ContextCompat.getColor(ctx, R.color.nx_neon_blue);
        int inactiveColor = ContextCompat.getColor(ctx, R.color.nx_bar_inactive);
        int glowColor = (activeColor & 0x00FFFFFF) | 0x38000000;
        lab.setColor(mutedColor);
        num.setColor(activeColor);
        gridLine.setColor(ContextCompat.getColor(ctx, R.color.nx_grid_line));

        int n = values.length;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || n == 0) return;

        float labelH = 30 * d, topSpace = 20 * d, minBar = 9 * d;
        float maxBar = Math.max(minBar, h - labelH - topSpace);
        float bottom = h - labelH;

        if (activeBarShader == null
                || Float.compare(cachedTopSpace, topSpace) != 0
                || Float.compare(cachedBottom, bottom) != 0
                || cachedActiveColor != activeColor
                || cachedActiveEndColor != activeEndColor) {
            cachedTopSpace = topSpace;
            cachedBottom = bottom;
            cachedActiveColor = activeColor;
            cachedActiveEndColor = activeEndColor;
            activeBarShader = new LinearGradient(
                    0f, topSpace, 0f, bottom, activeColor, activeEndColor, Shader.TileMode.CLAMP);
        }

        // Subtle horizontal baseline & mid guide
        c.drawLine(0f, bottom, w, bottom, gridLine);
        c.drawLine(0f, topSpace + maxBar * 0.5f, w, topSpace + maxBar * 0.5f, gridLine);

        float slot = w / n;
        float bw = slot * 0.42f;
        int maxV = 1;
        for (int v : values) maxV = Math.max(maxV, v);
        for (int pv : prevValues) maxV = Math.max(maxV, pv);
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;

        for (int i = 0; i < n; i++) {
            int drawIndex = rtl ? (n - 1 - i) : i;
            float cx = slot * drawIndex + slot / 2;
            int pv = i < prevValues.length ? prevValues[i] : 0;
            float startH = minBar + (maxBar - minBar) * pv / maxV;
            float targetH = minBar + (maxBar - minBar) * values[i] / maxV;
            float bh = startH + (targetH - startH) * animProgress;
            float top = bottom - bh;
            float r = Math.min(bw / 2, bh / 2);

            if (i == n - 1) {
                barGlow.setColor(glowColor);
                float pad = 3f * d;
                c.drawRoundRect(cx - bw / 2 - pad, top - pad * 0.5f, cx + bw / 2 + pad, bottom, r + pad, r + pad, barGlow);
            } else if (values[i] > 0) {
                barGlow.setColor((inactiveColor & 0x00FFFFFF) | 0x26000000);
                float pad = 1.5f * d;
                c.drawRoundRect(cx - bw / 2 - pad, top - pad * 0.5f, cx + bw / 2 + pad, bottom, r + pad, r + pad, barGlow);
            }

            if (i == n - 1) {
                bar.setShader(activeBarShader);
            } else {
                bar.setShader(null);
                bar.setColor(inactiveColor);
            }
            c.drawRoundRect(cx - bw / 2, top, cx + bw / 2, bottom, r, r, bar);

            if (values[i] > 0) {
                String countText = Ui.count(ctx, values[i]);
                num.setTypeface(NexoraTypography.resolveStatTypeface(ctx, countText));
                c.drawText(countText, cx, top - 6 * d, num);
            }
            String l = i < labels.length ? labels[i] : "";
            lab.setTypeface(NexoraTypography.resolveUiTypeface(ctx, l, false));
            c.drawText(l, cx, h - 6 * d, lab);
        }
    }
}
