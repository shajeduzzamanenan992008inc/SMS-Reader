package com.omega.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;

import androidx.core.content.ContextCompat;

/**
 * Animated usage-rate ring gauge styled after the NexOra cyan-aqua-gold spectrum
 * with controlled outer neon glow and script-safe typography.
 */
public class RingView extends View {
    private int targetPercent = 0;
    private float animatedPercent = 0f;
    private ValueAnimator animator;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowArc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int cachedW = -1;
    private int cachedH = -1;

    public RingView(Context ctx) { this(ctx, null); }

    public RingView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        float d = getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(10 * d);
        track.setColor(ContextCompat.getColor(ctx, R.color.nx_hero_ring_track));

        glowArc.setStyle(Paint.Style.STROKE);
        glowArc.setStrokeWidth(15 * d);
        glowArc.setStrokeCap(Paint.Cap.ROUND);
        glowArc.setColor(Color.parseColor("#3800E5FF"));

        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(10 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Color.parseColor("#00E5FF"));

        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTextSize(17.5f * d);
        txt.setFakeBoldText(true);
        txt.setColor(Color.parseColor("#EAF7FF"));
    }

    public void setPercent(int v) {
        int clamped = Math.max(0, Math.min(100, v));
        if (clamped == targetPercent) return;
        float startVal = animatedPercent;
        targetPercent = clamped;
        if (animator != null) animator.cancel();

        if (MotionHelper.isReducedMotion(getContext()) || !isAttachedToWindow()) {
            animatedPercent = targetPercent;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(startVal, targetPercent);
        animator.setDuration(MotionHelper.DURATION_CHART_MS);
        animator.setInterpolator(MotionHelper.easeOutExpo());
        animator.addUpdateListener(a -> {
            animatedPercent = (Float) a.getAnimatedValue();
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
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (w != cachedW || h != cachedH) {
            cachedW = w;
            cachedH = h;
            arc.setShader(new SweepGradient(w / 2f, h / 2f,
                    new int[]{Color.parseColor("#00E5FF"), Color.parseColor("#00FFD1"),
                            Color.parseColor("#FFC247"), Color.parseColor("#4D7CFF"),
                            Color.parseColor("#00E5FF")},
                    new float[]{0f, 0.35f, 0.65f, 0.85f, 1f}));
        }

        float pad = glowArc.getStrokeWidth() / 2f;
        rect.set(pad, pad, w - pad, h - pad);
        c.drawArc(rect, 0f, 360f, false, track);
        if (animatedPercent > 0f) {
            float sweep = 360f * animatedPercent / 100f;
            c.drawArc(rect, -90f, sweep, false, glowArc);
            c.drawArc(rect, -90f, sweep, false, arc);
        }
        String label = Ui.percent(getContext(), Math.round(animatedPercent));
        txt.setTypeface(NexoraTypography.resolveStatTypeface(getContext(), label));
        c.drawText(label, w / 2f, h / 2f + txt.getTextSize() / 3f, txt);
    }
}
