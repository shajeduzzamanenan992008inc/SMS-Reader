package com.omega.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

/**
 * Shared hardware-friendly animated cosmic backdrop for all NexOra screens.
 *
 * Features:
 * - Slow-moving cosmic gradient (#060913 -> #0D1426 in Dark; luminous mist in Light)
 * - Soft radial light orbs (Electric Cyan #00E5FF, Neon Blue #4D7CFF, Purple #9B5CFF)
 * - Subtle moving perspective grid
 * - Ambient energy waves
 * - Twinkling stars and floating micro-particles
 * - Smooth screen-change parallax shift
 * - Zero per-frame allocations; pauses on detach/hide and snaps static under Reduced Motion
 */
public class CosmicBackgroundView extends View {

    private static final int WAVE_STEPS = 24;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint2 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint orbPaint3 = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();

    // {normX, normY, radiusDp, phaseOffset, speedMultiplier}
    private static final float[][] STARS = {
            {0.08f, 0.11f, 1.3f, 0.05f, 1.0f},
            {0.21f, 0.07f, 1.0f, 0.28f, 1.4f},
            {0.36f, 0.16f, 1.6f, 0.61f, 0.9f},
            {0.53f, 0.09f, 1.1f, 0.84f, 1.3f},
            {0.72f, 0.14f, 1.5f, 0.17f, 1.1f},
            {0.89f, 0.08f, 1.2f, 0.49f, 1.5f},
            {0.15f, 0.29f, 1.1f, 0.72f, 1.2f},
            {0.44f, 0.34f, 1.4f, 0.33f, 0.8f},
            {0.66f, 0.26f, 1.0f, 0.91f, 1.4f},
            {0.84f, 0.38f, 1.5f, 0.12f, 1.0f},
            {0.09f, 0.54f, 1.2f, 0.44f, 1.3f},
            {0.31f, 0.61f, 1.6f, 0.79f, 0.9f},
            {0.58f, 0.52f, 1.1f, 0.22f, 1.2f},
            {0.77f, 0.66f, 1.3f, 0.56f, 1.1f},
            {0.93f, 0.59f, 1.0f, 0.88f, 1.5f},
            {0.19f, 0.81f, 1.4f, 0.38f, 1.0f},
            {0.48f, 0.86f, 1.2f, 0.67f, 1.3f},
            {0.74f, 0.89f, 1.5f, 0.14f, 0.9f}
    };

    // {normX, normY, radiusDp, phaseOffset, colorKind(0=cyan,1=aqua,2=blue)}
    private static final float[][] PARTICLES = {
            {0.10f, 0.85f, 1.9f, 0.04f, 0f},
            {0.22f, 0.72f, 1.5f, 0.23f, 1f},
            {0.35f, 0.92f, 2.1f, 0.48f, 2f},
            {0.47f, 0.68f, 1.6f, 0.69f, 0f},
            {0.61f, 0.88f, 1.8f, 0.15f, 1f},
            {0.73f, 0.75f, 1.4f, 0.39f, 2f},
            {0.86f, 0.90f, 2.0f, 0.81f, 0f},
            {0.16f, 0.55f, 1.5f, 0.57f, 1f},
            {0.55f, 0.45f, 1.7f, 0.93f, 0f},
            {0.91f, 0.52f, 1.5f, 0.31f, 2f}
    };

    private ValueAnimator cosmicAnimator;
    private ValueAnimator parallaxAnimator;
    private float phase = 0f;
    private float screenParallax = 0f;
    private float targetParallax = 0f;
    private float density = 1f;

    private int cachedW = -1;
    private int cachedH = -1;
    private boolean cachedDark = false;
    private float orbRadius1;
    private float orbRadius2;
    private float orbRadius3;

    private int colorDeep;
    private int colorNavy;
    private int colorCyan;
    private int colorBlue;
    private int colorAqua;
    private int colorPurple;
    private int colorStar;
    private int colorGrid;
    private boolean isDark;
    private int lastWindowVisibility = VISIBLE;

    public CosmicBackgroundView(Context context) {
        this(context, null);
    }

    public CosmicBackgroundView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CosmicBackgroundView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        density = getResources().getDisplayMetrics().density;
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        gridPaint.setStyle(Paint.Style.STROKE);
        gridPaint.setStrokeWidth(Math.max(1f, density * 0.75f));

        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeWidth(Math.max(1.2f, density * 1.15f));

        resolveThemeTokens();
    }

    public void resolveThemeTokens() {
        Context ctx = getContext();
        isDark = ThemeManager.isDarkActive(ctx);
        colorDeep = ContextCompat.getColor(ctx, R.color.nx_cosmic_deep);
        colorNavy = ContextCompat.getColor(ctx, R.color.nx_cosmic_navy);
        colorCyan = ContextCompat.getColor(ctx, R.color.nx_electric_cyan);
        colorBlue = ContextCompat.getColor(ctx, R.color.nx_neon_blue);
        colorAqua = ContextCompat.getColor(ctx, R.color.nx_aqua_glow);
        colorPurple = ContextCompat.getColor(ctx, R.color.nx_purple_accent);
        colorStar = ContextCompat.getColor(ctx, R.color.nx_soft_white);
        colorGrid = ContextCompat.getColor(ctx, R.color.nx_grid_line);
        if (cachedW > 0 && cachedH > 0) {
            rebuildShaders(cachedW, cachedH);
        }
    }

    /**
     * Smoothly shifts the cosmic background parallax when navigating between screens
     * (e.g., 0.0f = Home/Login, 0.5f = Transactions, 1.0f = Settings).
     */
    public void setScreenOffset(float offset) {
        float clamped = Math.max(0f, Math.min(1f, offset));
        if (Math.abs(clamped - targetParallax) < 0.01f) return;
        targetParallax = clamped;
        if (parallaxAnimator != null) {
            parallaxAnimator.cancel();
            parallaxAnimator = null;
        }
        if (MotionHelper.isReducedMotion(getContext()) || !isAttachedToWindow()) {
            screenParallax = clamped;
            invalidate();
            return;
        }
        parallaxAnimator = ValueAnimator.ofFloat(screenParallax, clamped);
        parallaxAnimator.setDuration(380L);
        parallaxAnimator.setInterpolator(MotionHelper.easeOutExpo());
        parallaxAnimator.addUpdateListener(a -> {
            screenParallax = (float) a.getAnimatedValue();
            invalidate();
        });
        parallaxAnimator.start();
    }

    public boolean isAnimating() {
        return cosmicAnimator != null && (cosmicAnimator.isRunning() || cosmicAnimator.isStarted());
    }

    public void syncAnimationState() {
        boolean visible = isAttachedToWindow()
                && lastWindowVisibility == VISIBLE
                && getVisibility() == VISIBLE;
        if (!visible || MotionHelper.isReducedMotion(getContext())) {
            stopMotion();
            invalidate();
            return;
        }
        if (cosmicAnimator == null) {
            cosmicAnimator = ValueAnimator.ofFloat(0f, 1f);
            cosmicAnimator.setDuration(24000L);
            cosmicAnimator.setRepeatCount(ValueAnimator.INFINITE);
            cosmicAnimator.setRepeatMode(ValueAnimator.RESTART);
            cosmicAnimator.setInterpolator(new LinearInterpolator());
            cosmicAnimator.addUpdateListener(a -> {
                phase = (float) a.getAnimatedValue();
                invalidate();
            });
            cosmicAnimator.start();
        } else if (!cosmicAnimator.isRunning()) {
            cosmicAnimator.start();
        }
    }

    private void stopMotion() {
        if (cosmicAnimator != null) {
            cosmicAnimator.cancel();
            cosmicAnimator = null;
        }
        if (parallaxAnimator != null) {
            parallaxAnimator.cancel();
            parallaxAnimator = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        resolveThemeTokens();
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
        lastWindowVisibility = visibility;
        syncAnimationState();
    }

    @Override
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            rebuildShaders(w, h);
        }
    }

    private void rebuildShaders(int w, int h) {
        cachedW = w;
        cachedH = h;
        cachedDark = isDark;

        bgPaint.setShader(new LinearGradient(
                0f, 0f, w * 0.4f, h,
                new int[]{colorDeep, colorNavy, colorDeep},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP));

        float baseDim = Math.max(w, h);
        orbRadius1 = baseDim * 0.48f;
        orbRadius2 = baseDim * 0.44f;
        orbRadius3 = baseDim * 0.36f;

        int orbAlpha1 = isDark ? 48 : 30;
        int orbAlpha2 = isDark ? 42 : 24;
        int orbAlpha3 = isDark ? 34 : 20;

        orbPaint1.setShader(new RadialGradient(
                0f, 0f, orbRadius1,
                new int[]{withAlpha(colorCyan, orbAlpha1), withAlpha(colorCyan, 0)},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));

        orbPaint2.setShader(new RadialGradient(
                0f, 0f, orbRadius2,
                new int[]{withAlpha(colorBlue, orbAlpha2), withAlpha(colorBlue, 0)},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));

        orbPaint3.setShader(new RadialGradient(
                0f, 0f, orbRadius3,
                new int[]{withAlpha(colorPurple, orbAlpha3), withAlpha(colorPurple, 0)},
                new float[]{0f, 1f},
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (w != cachedW || h != cachedH || isDark != cachedDark) {
            rebuildShaders(w, h);
        }

        // 1. Slow-shifting cosmic gradient base
        canvas.drawRect(0f, 0f, w, h, bgPaint);

        double twoPi = Math.PI * 2.0;
        float parallaxShift = (screenParallax - 0.5f) * (28f * density);

        // 2. Soft moving radial light orbs (Canvas translation reuses cached RadialGradient shaders)
        float o1x = w * 0.20f + (float) Math.sin(phase * twoPi) * (w * 0.12f) - parallaxShift * 0.8f;
        float o1y = h * 0.18f + (float) Math.cos(phase * twoPi) * (h * 0.08f);
        canvas.save();
        canvas.translate(o1x, o1y);
        canvas.drawCircle(0f, 0f, orbRadius1, orbPaint1);
        canvas.restore();

        float o2x = w * 0.82f + (float) Math.cos(phase * twoPi + 1.4f) * (w * 0.11f) + parallaxShift;
        float o2y = h * 0.52f + (float) Math.sin(phase * twoPi + 0.8f) * (h * 0.10f);
        canvas.save();
        canvas.translate(o2x, o2y);
        canvas.drawCircle(0f, 0f, orbRadius2, orbPaint2);
        canvas.restore();

        float o3x = w * 0.45f + (float) Math.sin(phase * twoPi * 2.0 + 2.2f) * (w * 0.14f) - parallaxShift * 0.5f;
        float o3y = h * 0.84f + (float) Math.cos(phase * twoPi + 1.9f) * (h * 0.07f);
        canvas.save();
        canvas.translate(o3x, o3y);
        canvas.drawCircle(0f, 0f, orbRadius3, orbPaint3);
        canvas.restore();

        // 3. Subtle moving coordinate grid
        gridPaint.setColor(colorGrid);
        float step = 44f * density;
        float driftX = ((phase * step * 2f) - parallaxShift * 0.45f) % step;
        if (driftX < 0f) driftX += step;
        float driftY = (phase * step) % step;
        for (float gx = driftX - step; gx < w + step; gx += step) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint);
        }
        for (float gy = driftY - step; gy < h + step; gy += step) {
            canvas.drawLine(0f, gy, w, gy, gridPaint);
        }

        // 4. Ambient energy waves
        drawAmbientWave(canvas, w, h, 0.36f, 12f * density, 1.8f, phase, withAlpha(colorCyan, isDark ? 32 : 24));
        drawAmbientWave(canvas, w, h, 0.68f, 10f * density, 2.3f, phase * 1.4f + 0.35f, withAlpha(colorAqua, isDark ? 26 : 18));

        // 5. Small twinkling cosmic stars
        int maxStarAlpha = isDark ? 190 : 85;
        for (float[] s : STARS) {
            float sx = ((s[0] * w) - parallaxShift * 0.25f + w) % w;
            float sy = s[1] * h;
            float twinkle = 0.42f + 0.58f * (0.5f + 0.5f * (float) Math.sin((phase * s[4] + s[3]) * twoPi));
            starPaint.setColor(withAlpha(colorStar, Math.round(twinkle * maxStarAlpha)));
            canvas.drawCircle(sx, sy, s[2] * density * (0.85f + 0.25f * twinkle), starPaint);
        }

        // 6. Floating cyan/aqua/blue energy particles
        int maxParticleAlpha = isDark ? 140 : 80;
        for (float[] p : PARTICLES) {
            float t = (phase * 1.6f + p[3]) % 1f;
            float px = ((p[0] * w) + (float) Math.sin(t * twoPi) * (8f * density) - parallaxShift * 0.55f + w) % w;
            float py = p[1] * h - t * (h * 0.45f);
            if (py < 0f) py += h;
            float fade = t < 0.18f ? (t / 0.18f) : (t > 0.80f ? ((1f - t) / 0.20f) : 1f);
            int baseColor = p[4] == 0f ? colorCyan : (p[4] == 1f ? colorAqua : colorBlue);
            particlePaint.setColor(withAlpha(baseColor, Math.round(fade * maxParticleAlpha)));
            canvas.drawCircle(px, py, p[2] * density, particlePaint);
        }
    }

    private void drawAmbientWave(Canvas canvas, int w, int h, float yRatio, float amp, float cycles,
                                 float offsetPhase, int color) {
        wavePath.reset();
        float centerY = h * yRatio;
        float stepW = (float) w / WAVE_STEPS;
        float firstY = centerY + (float) Math.sin(offsetPhase * Math.PI * 2.0) * amp;
        wavePath.moveTo(0f, firstY);
        for (int i = 1; i <= WAVE_STEPS; i++) {
            float x = i * stepW;
            float angle = (float) ((i / (double) WAVE_STEPS) * cycles * Math.PI * 2.0 + offsetPhase * Math.PI * 2.0);
            wavePath.lineTo(x, centerY + (float) Math.sin(angle) * amp);
        }
        wavePaint.setColor(color);
        canvas.drawPath(wavePath, wavePaint);
    }

    private static int withAlpha(int color, int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (clamped << 24);
    }
}
