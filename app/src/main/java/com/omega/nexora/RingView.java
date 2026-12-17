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

/**
 * Animated usage-rate ring gauge styled after the NexOra cyan-to-mint shield spectrum.
 */
public class RingView extends View {
    private int targetPercent = 0;
    private float animatedPercent = 0f;
    private ValueAnimator animator;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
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
        track.setColor(Color.parseColor("#3322D3EE"));
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(10 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Color.parseColor("#22D3EE"));
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTextSize(19 * d);
        txt.setFakeBoldText(true);
        txt.setColor(Color.parseColor("#E9FBFF"));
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
        if (animator != null) animator.cancel();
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
                    new int[]{Color.parseColor("#22D3EE"), Color.parseColor("#2DF5B0"), Color.parseColor("#FFC247"), Color.parseColor("#22D3EE")},
                    new float[]{0f, 0.45f, 0.8f, 1f}));
        }

        float pad = track.getStrokeWidth() / 2f;
        rect.set(pad, pad, w - pad, h - pad);
        c.drawArc(rect, 0f, 360f, false, track);
        if (animatedPercent > 0f) {
            c.drawArc(rect, -90f, 360f * animatedPercent / 100f, false, arc);
        }
        c.drawText(Ui.percent(getContext(), Math.round(animatedPercent)),
                w / 2f, h / 2f + txt.getTextSize() / 3f, txt);
    }
}
