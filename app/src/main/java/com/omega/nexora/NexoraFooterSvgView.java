package com.omega.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

/**
 * Native hardware-accelerated Canvas renderer faithfully reproducing `assets/footer.svg`
 * (layered Cyan/Mint/Gold sine waves with gradient area fills, rising micro-particles,
 * centered shield emblem with orbiting gold beacon, and gradient wordmark).
 *
 * Automatically adapts to Light/Dark color tokens and pauses animations under
 * reduced motion or when detached/hidden.
 */
public class NexoraFooterSvgView extends View {

    private static final int WAVE_STEPS = 48;

    private final Paint waveFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waveStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shieldFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shieldStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shieldLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path waveAreaPath = new Path();
    private final Path waveLinePath = new Path();
    private final Path shieldPath = new Path();

    private final float[][] particles = {
            {0.12f, 0.72f, 1.8f, 0.00f, 0},
            {0.23f, 0.85f, 1.5f, 0.31f, 1},
            {0.34f, 0.68f, 1.9f, 0.64f, 2},
            {0.44f, 0.78f, 1.4f, 0.19f, 0},
            {0.58f, 0.74f, 1.7f, 0.52f, 1},
            {0.69f, 0.82f, 1.6f, 0.83f, 2},
            {0.79f, 0.69f, 1.8f, 0.41f, 0},
            {0.88f, 0.80f, 1.5f, 0.12f, 1},
            {0.94f, 0.71f, 1.3f, 0.73f, 2}
    };

    private ValueAnimator animator;
    private float phase = 0f;
    private String subtitleText = "";

    private int colorCyan;
    private int colorMint;
    private int colorGold;
    private int colorShieldBg;
    private int colorShieldLines;
    private int colorSubText;
    private int colorDivider;

    private int cachedW = -1;
    private int cachedH = -1;
    private int cachedCyan = 0;
    private int cachedMint = 0;
    private int cachedGold = 0;
    private LinearGradient shieldStrokeShader;
    private LinearGradient titleShader;
    private LinearGradient waveShaderCyan;
    private LinearGradient waveShaderMint;
    private LinearGradient waveShaderGold;

    public NexoraFooterSvgView(Context context) {
        this(context, null);
    }

    public NexoraFooterSvgView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NexoraFooterSvgView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        waveFillPaint.setStyle(Paint.Style.FILL);
        waveStrokePaint.setStyle(Paint.Style.STROKE);
        waveStrokePaint.setStrokeCap(Paint.Cap.ROUND);
        waveStrokePaint.setStrokeJoin(Paint.Join.ROUND);

        particlePaint.setStyle(Paint.Style.FILL);
        orbitPaint.setStyle(Paint.Style.FILL);

        shieldFillPaint.setStyle(Paint.Style.FILL);
        shieldStrokePaint.setStyle(Paint.Style.STROKE);
        shieldStrokePaint.setStrokeJoin(Paint.Join.ROUND);

        shieldLinePaint.setStyle(Paint.Style.STROKE);
        shieldLinePaint.setStrokeCap(Paint.Cap.ROUND);

        titlePaint.setTypeface(NexoraTypography.getOrbitron(getContext(), true));
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setLetterSpacing(0.20f);

        updateSubtitleTypography();
        resolveColors();
    }

    private void updateSubtitleTypography() {
        Context ctx = getContext();
        subtitleText = ctx.getString(R.string.footer_svg_subtitle);
        Typeface subTf = NexoraTypography.resolveUiTypeface(ctx, subtitleText, false);
        subPaint.setTypeface(subTf);
        subPaint.setTextAlign(Paint.Align.CENTER);
        // Never add positive letterSpacing on Arabic cursive ligatures or Indic conjuncts
        boolean safeSpacing = NexoraTypography.isLatinLocale(ctx)
                && NexoraTypography.canRenderCleanly(subTf, subtitleText);
        subPaint.setLetterSpacing(safeSpacing ? 0.04f : 0f);
    }

    public void resolveColors() {
        Context ctx = getContext();
        colorCyan = ContextCompat.getColor(ctx, R.color.nx_primary_cyan);
        colorMint = ContextCompat.getColor(ctx, R.color.nx_mint);
        colorGold = ContextCompat.getColor(ctx, R.color.nx_gold);
        colorShieldBg = ContextCompat.getColor(ctx, R.color.nx_surface_card);
        colorShieldLines = ContextCompat.getColor(ctx, R.color.nx_text_primary);
        colorSubText = ContextCompat.getColor(ctx, R.color.nx_text_secondary);
        colorDivider = ContextCompat.getColor(ctx, R.color.nx_surface_stroke);
    }

    public boolean isAnimating() {
        return animator != null && (animator.isRunning() || animator.isStarted());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        resolveColors();
        updateSubtitleTypography();
        syncAnimationState();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopMotion();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        syncAnimationState();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        syncAnimationState();
    }

    public void syncAnimationState() {
        boolean visible = isAttachedToWindow()
                && getWindowVisibility() == VISIBLE
                && getVisibility() == VISIBLE;
        if (!visible || MotionHelper.isReducedMotion(getContext())) {
            stopMotion();
            invalidate();
            return;
        }
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(15000L);
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.RESTART);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        } else if (!animator.isRunning()) {
            animator.start();
        }
    }

    private void stopMotion() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private void rebuildShadersIfNeeded(int w, int h, float d) {
        if (w == cachedW && h == cachedH
                && cachedCyan == colorCyan && cachedMint == colorMint && cachedGold == colorGold
                && shieldStrokeShader != null) {
            return;
        }
        cachedW = w;
        cachedH = h;
        cachedCyan = colorCyan;
        cachedMint = colorMint;
        cachedGold = colorGold;

        float cx = w * 0.5f;
        float shieldCy = h * 0.31f;
        float shieldHalfW = Math.min(h * 0.19f, 14f * d);
        float shieldHalfH = shieldHalfW * 1.15f;
        shieldStrokeShader = new LinearGradient(
                cx - shieldHalfW, shieldCy - shieldHalfH,
                cx + shieldHalfW, shieldCy + shieldHalfH,
                new int[]{colorCyan, colorMint, colorGold},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);

        float titleSize = Math.min(12.5f * d, h * 0.18f);
        titlePaint.setTextSize(titleSize);
        float titleHalfSpan = Math.max(80f * d, titlePaint.measureText("NEX-ORA SMS READER") * 0.55f);
        titleShader = new LinearGradient(
                cx - titleHalfSpan, 0f,
                cx + titleHalfSpan, 0f,
                new int[]{colorCyan, colorMint, colorGold},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);

        waveShaderCyan = new LinearGradient(
                0f, h * 0.48f - h * 0.085f,
                0f, h,
                withAlpha(colorCyan, 72),
                withAlpha(colorCyan, 0),
                Shader.TileMode.CLAMP);
        waveShaderMint = new LinearGradient(
                0f, h * 0.56f - h * 0.075f,
                0f, h,
                withAlpha(colorMint, 72),
                withAlpha(colorMint, 0),
                Shader.TileMode.CLAMP);
        waveShaderGold = new LinearGradient(
                0f, h * 0.65f - h * 0.060f,
                0f, h,
                withAlpha(colorGold, 72),
                withAlpha(colorGold, 0),
                Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = getResources().getDisplayMetrics().density;
        rebuildShadersIfNeeded(w, h, d);

        // Top hairline separator matching design system borders
        dividerPaint.setColor(colorDivider);
        dividerPaint.setStrokeWidth(Math.max(1f, d * 0.75f));
        canvas.drawLine(0f, 0f, w, 0f, dividerPaint);

        // Draw the 3 flowing waves from assets/footer.svg using cached gradients
        drawWave(canvas, w, h, d, colorCyan, waveShaderCyan, 0.48f, h * 0.085f, 2.0f, phase * 1.0f);
        drawWave(canvas, w, h, d, colorMint, waveShaderMint, 0.56f, h * 0.075f, 2.5f, phase * 1.36f + 0.35f);
        drawWave(canvas, w, h, d, colorGold, waveShaderGold, 0.65f, h * 0.060f, 3.0f, phase * 1.88f + 0.7f);

        // Rising floating particles (matching assets/footer.svg accents)
        for (float[] p : particles) {
            float t = (phase * 1.7f + p[3]) % 1f;
            float px = p[0] * w + (float) Math.sin(t * Math.PI * 2f) * (6f * d);
            float py = p[1] * h - t * (h * 0.52f);
            float alpha = t < 0.2f ? (t / 0.2f) : (t > 0.75f ? ((1f - t) / 0.25f) : 1f);
            int c = p[4] == 0f ? colorCyan : (p[4] == 1f ? colorMint : colorGold);
            particlePaint.setColor(withAlpha(c, Math.round(alpha * 145f)));
            canvas.drawCircle(px, py, p[2] * d, particlePaint);
        }

        // Centered Shield Emblem + Orbiting Gold Dot
        float cx = w * 0.5f;
        float shieldCy = h * 0.31f;
        float shieldHalfW = Math.min(h * 0.19f, 14f * d);
        float shieldHalfH = shieldHalfW * 1.15f;

        shieldPath.reset();
        shieldPath.moveTo(cx, shieldCy - shieldHalfH);
        shieldPath.lineTo(cx + shieldHalfW, shieldCy - shieldHalfH * 0.62f);
        shieldPath.lineTo(cx + shieldHalfW, shieldCy + shieldHalfH * 0.12f);
        shieldPath.cubicTo(
                cx + shieldHalfW, shieldCy + shieldHalfH * 0.64f,
                cx + shieldHalfW * 0.45f, shieldCy + shieldHalfH * 0.90f,
                cx, shieldCy + shieldHalfH * 1.04f);
        shieldPath.cubicTo(
                cx - shieldHalfW * 0.45f, shieldCy + shieldHalfH * 0.90f,
                cx - shieldHalfW, shieldCy + shieldHalfH * 0.64f,
                cx - shieldHalfW, shieldCy + shieldHalfH * 0.12f);
        shieldPath.lineTo(cx - shieldHalfW, shieldCy - shieldHalfH * 0.62f);
        shieldPath.close();

        shieldFillPaint.setColor(colorShieldBg);
        canvas.drawPath(shieldPath, shieldFillPaint);

        shieldStrokePaint.setStrokeWidth(Math.max(1.5f, 1.8f * d));
        shieldStrokePaint.setShader(shieldStrokeShader);
        canvas.drawPath(shieldPath, shieldStrokePaint);

        // 3 SMS bars inside shield
        shieldLinePaint.setColor(withAlpha(colorShieldLines, 215));
        shieldLinePaint.setStrokeWidth(Math.max(1.2f, 1.4f * d));
        float lineLeft = cx - shieldHalfW * 0.44f;
        canvas.drawLine(lineLeft, shieldCy - shieldHalfH * 0.25f,
                cx + shieldHalfW * 0.36f, shieldCy - shieldHalfH * 0.25f, shieldLinePaint);
        canvas.drawLine(lineLeft, shieldCy - shieldHalfH * 0.02f,
                cx + shieldHalfW * 0.44f, shieldCy - shieldHalfH * 0.02f, shieldLinePaint);
        canvas.drawLine(lineLeft, shieldCy + shieldHalfH * 0.21f,
                cx + shieldHalfW * 0.18f, shieldCy + shieldHalfH * 0.21f, shieldLinePaint);

        // Orbiting gold particle around the shield mark
        double orbitAngle = (phase * 2.5 * Math.PI * 2.0) - Math.PI / 2.0;
        float orbitR = shieldHalfH * 1.45f;
        float ox = cx + (float) Math.cos(orbitAngle) * orbitR;
        float oy = shieldCy + (float) Math.sin(orbitAngle) * orbitR * 0.72f;
        orbitPaint.setColor(colorGold);
        canvas.drawCircle(ox, oy, Math.max(2f, 2.2f * d), orbitPaint);

        // Gradient Wordmark ("NEX-ORA SMS READER") + subtitle
        float titleSize = Math.min(12.5f * d, h * 0.18f);
        titlePaint.setTextSize(titleSize);
        float maxTitleW = w * 0.90f;
        float measuredTitleW = titlePaint.measureText("NEX-ORA SMS READER");
        if (measuredTitleW > maxTitleW && measuredTitleW > 0f) {
            titlePaint.setTextSize(titleSize * (maxTitleW / measuredTitleW));
        }
        titlePaint.setShader(titleShader);
        float titleY = h * 0.74f;
        canvas.drawText("NEX-ORA SMS READER", cx, titleY, titlePaint);

        subPaint.setTextSize(Math.min(9.5f * d, h * 0.135f));
        subPaint.setColor(colorSubText);
        String sub = subtitleText != null && !subtitleText.isEmpty()
                ? subtitleText
                : getContext().getString(R.string.footer_svg_subtitle);
        canvas.drawText(sub, cx, h * 0.92f, subPaint);
    }

    private void drawWave(Canvas canvas, int w, int h, float d,
                          int baseColor, LinearGradient fillShader,
                          float centerYRatio, float amp, float cycles, float offsetPhase) {
        waveAreaPath.reset();
        waveLinePath.reset();

        float centerY = h * centerYRatio;
        float stepW = (float) w / WAVE_STEPS;
        float firstY = centerY + (float) Math.sin(offsetPhase * Math.PI * 2.0) * amp;

        waveAreaPath.moveTo(0f, h);
        waveAreaPath.lineTo(0f, firstY);
        waveLinePath.moveTo(0f, firstY);

        for (int i = 1; i <= WAVE_STEPS; i++) {
            float x = i * stepW;
            float angle = (float) ((i / (double) WAVE_STEPS) * cycles * Math.PI * 2.0 + offsetPhase * Math.PI * 2.0);
            float y = centerY + (float) Math.sin(angle) * amp;
            waveAreaPath.lineTo(x, y);
            waveLinePath.lineTo(x, y);
        }

        waveAreaPath.lineTo(w, h);
        waveAreaPath.close();

        waveFillPaint.setShader(fillShader);
        canvas.drawPath(waveAreaPath, waveFillPaint);

        waveStrokePaint.setColor(withAlpha(baseColor, 200));
        waveStrokePaint.setStrokeWidth(Math.max(1.2f, 1.4f * d));
        canvas.drawPath(waveLinePath, waveStrokePaint);
    }

    private static int withAlpha(int color, int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (clamped << 24);
    }
}
