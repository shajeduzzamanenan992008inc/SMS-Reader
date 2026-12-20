package com.omega.nexora;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.widget.ImageViewCompat;

/**
 * Futuristic HUD placeholder & input effect controller for NexOra dialogs.
 *
 * Effects (all scaleX/scaleY rock-steady on the box itself — zero jarring box bounce):
 * - Floating HUD placeholder label that smoothly lifts & scales toward the START edge (RTL-safe)
 * - Live holographic gradient shimmer gliding across idle placeholders
 * - Fast staggered HUD decode reveal on open for pure Latin placeholders (script-safe for all 30 locales)
 * - Custom glass frame with 4-corner cyber HUD L-brackets that expand and lock in on focus
 * - Center-out bottom laser scanline + traveling perimeter photon trace on focus
 * - Subtle idle diagonal light sweep across glass surface (staggered per row)
 * - Leading icon kinetic lock-in pulse on focus
 * - Respects reduced motion and cancels all animators cleanly on detach/dismiss
 */
public final class FuturisticFieldEffect {

    private static final String DECODE_CHARS = "01XZ#@/*+";
    private static final long FOCUS_ANIM_MS = 260L;
    private static final long SHIMMER_CYCLE_MS = 3200L;
    private static final long ORBIT_CYCLE_MS = 2800L;
    private static final long REVEAL_MS = 420L;

    private FuturisticFieldEffect() {}

    public static Controller attach(
            View container,
            EditText input,
            TextView floatingHint,
            int rowIndex,
            boolean monoWhenFilled) {
        if (container == null || input == null) return Controller.NOOP;
        Controller controller = new Controller(container, input, floatingHint, rowIndex, monoWhenFilled);
        controller.start();
        return controller;
    }

    public static final class Controller {
        public static final Controller NOOP = new Controller();

        private final boolean noop;
        private final View container;
        private final EditText input;
        private final TextView hintLabel;
        private final ImageView leadingIcon;
        private final int rowIndex;
        private final boolean monoWhenFilled;
        private final CharSequence originalHint;
        private final Typeface uiHintTypeface;
        private final ArgbEvaluator argbEvaluator = new ArgbEvaluator();
        private final Matrix shimmerMatrix = new Matrix();

        private FuturisticFrameDrawable frameDrawable;
        private ValueAnimator focusAnimator;
        private ValueAnimator shimmerAnimator;
        private ValueAnimator orbitAnimator;
        private ValueAnimator revealAnimator;
        private TextWatcher textWatcher;
        private View.OnAttachStateChangeListener detachListener;
        private View.OnLayoutChangeListener hintLayoutListener;

        private LinearGradient shimmerShader;
        private int shimmerShaderWidth = -1;
        private boolean shimmerShaderDark = false;

        private float focusProgress = 0f;
        private float floatProgress = 0f;
        private float shimmerPhase = 0f;
        private int currentHintColor;
        private boolean showingMono = false;
        private boolean cancelled = false;
        private boolean decodeDone = false;

        private Controller() {
            this.noop = true;
            this.container = null;
            this.input = null;
            this.hintLabel = null;
            this.leadingIcon = null;
            this.rowIndex = 0;
            this.monoWhenFilled = false;
            this.originalHint = "";
            this.uiHintTypeface = null;
            this.currentHintColor = Color.TRANSPARENT;
        }

        private Controller(
                View container,
                EditText input,
                TextView hintLabel,
                int rowIndex,
                boolean monoWhenFilled) {
            this.noop = false;
            this.container = container;
            this.input = input;
            this.hintLabel = hintLabel;
            this.rowIndex = Math.max(0, rowIndex);
            this.monoWhenFilled = monoWhenFilled;
            this.originalHint = input.getHint() != null ? input.getHint() : "";
            Context ctx = container.getContext();
            this.uiHintTypeface = NexoraTypography.resolveUiTypeface(ctx, originalHint, false);

            ImageView foundIcon = null;
            if (container instanceof ViewGroup) {
                View iconView = container.findViewWithTag("nx_input_icon");
                if (iconView instanceof ImageView) {
                    foundIcon = (ImageView) iconView;
                }
            }
            this.leadingIcon = foundIcon;
            this.currentHintColor = ContextCompat.getColor(ctx, R.color.nx_text_hint);
        }

        private void start() {
            if (noop) return;
            Context ctx = container.getContext();
            boolean reduced = MotionHelper.isReducedMotion(ctx);
            boolean focused = input.hasFocus();
            boolean filled = input.length() > 0;
            boolean shouldFloat = focused || filled;

            frameDrawable = new FuturisticFrameDrawable(ctx, rowIndex);
            container.setBackground(frameDrawable);
            container.setElevation(0f);

            // Tap anywhere on the glass container (padding / icon) to focus the input smoothly.
            container.setOnClickListener(v -> {
                if (input.isEnabled() && !input.hasFocus()) {
                    input.requestFocus();
                }
            });

            if (monoWhenFilled) {
                showingMono = filled;
                input.setTypeface(filled ? Typeface.MONOSPACE : uiHintTypeface);
            }

            if (hintLabel != null) {
                // Keep real hint on EditText for TalkBack & tests; suppress duplicate rendering.
                input.setHintTextColor(Color.TRANSPARENT);
                hintLabel.setText(originalHint);
                hintLabel.setTypeface(uiHintTypeface);
                hintLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

                hintLayoutListener = (v, l, t, r, b, ol, ot, or, ob) -> {
                    updateHintPivot();
                    if (!shouldShowStaticLabel()) {
                        applyHintVisuals();
                    }
                };
                hintLabel.addOnLayoutChangeListener(hintLayoutListener);
            }

            focusProgress = focused ? 1f : 0f;
            floatProgress = shouldFloat ? 1f : 0f;
            frameDrawable.setFocusProgress(focusProgress);
            frameDrawable.setFilled(filled);
            updateIconColor(focused, filled);
            updateHintPivot();
            applyHintVisuals();

            input.setOnFocusChangeListener((v, hasFocus) -> {
                if (cancelled) return;
                onStateChanged(hasFocus, input.length() > 0, true);
            });

            textWatcher = new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    if (cancelled) return;
                    boolean hasText = s != null && s.length() > 0;
                    if (monoWhenFilled) {
                        if (hasText != showingMono) {
                            showingMono = hasText;
                            int selStart = input.getSelectionStart();
                            int selEnd = input.getSelectionEnd();
                            input.setTypeface(hasText ? Typeface.MONOSPACE : uiHintTypeface);
                            input.setLetterSpacing(0f);
                            input.setTextScaleX(1f);
                            if (selStart >= 0 && selEnd >= 0) {
                                int max = input.length();
                                input.setSelection(Math.min(selStart, max), Math.min(selEnd, max));
                            }
                        }
                    } else {
                        Typeface target = NexoraTypography.resolveEditTextTypeface(
                                container.getContext(), s, originalHint, false);
                        if (input.getTypeface() != target) {
                            int selStart = input.getSelectionStart();
                            int selEnd = input.getSelectionEnd();
                            input.setTypeface(target);
                            if (selStart >= 0 && selEnd >= 0) {
                                int max = input.length();
                                input.setSelection(Math.min(selStart, max), Math.min(selEnd, max));
                            }
                        }
                        input.setLetterSpacing(0f);
                        input.setTextScaleX(1f);
                    }
                    frameDrawable.setFilled(hasText);
                    onStateChanged(input.hasFocus(), hasText, false);
                }
            };
            input.addTextChangedListener(textWatcher);

            detachListener = new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(@NonNull View v) {}
                @Override public void onViewDetachedFromWindow(@NonNull View v) {
                    cancel();
                }
            };
            container.addOnAttachStateChangeListener(detachListener);

            if (!reduced) {
                startIdleShimmerLoop();
                if (focused) {
                    startOrbitLoop();
                }
                if (!shouldFloat && hintLabel != null && originalHint.length() > 0) {
                    playPlaceholderReveal();
                } else {
                    decodeDone = true;
                }
            } else {
                decodeDone = true;
            }
        }

        private void onStateChanged(boolean focused, boolean filled, boolean focusChanged) {
            Context ctx = container.getContext();
            boolean reduced = MotionHelper.isReducedMotion(ctx);
            boolean shouldFloat = focused || filled;

            if (focusChanged && focused && !reduced) {
                playIconKineticPulse();
                startOrbitLoop();
            } else if (focusChanged && !focused) {
                stopOrbitLoop();
            }

            if (focusChanged && !focused && !filled && !reduced && hintLabel != null && originalHint.length() > 0) {
                playPlaceholderReveal();
            } else if (shouldFloat) {
                cancelReveal();
            }

            updateIconColor(focused, filled);

            if (reduced) {
                focusProgress = focused ? 1f : 0f;
                floatProgress = shouldFloat ? 1f : 0f;
                frameDrawable.setFocusProgress(focusProgress);
                applyHintVisuals();
                return;
            }

            if (focusAnimator != null) {
                focusAnimator.cancel();
            }
            final float startFocus = focusProgress;
            final float endFocus = focused ? 1f : 0f;
            final float startFloat = floatProgress;
            final float endFloat = shouldFloat ? 1f : 0f;
            if (Math.abs(startFocus - endFocus) < 0.001f && Math.abs(startFloat - endFloat) < 0.001f) {
                applyHintVisuals();
                return;
            }
            focusAnimator = ValueAnimator.ofFloat(0f, 1f);
            focusAnimator.setDuration(FOCUS_ANIM_MS);
            focusAnimator.setInterpolator(MotionHelper.easeOutExpo());
            focusAnimator.addUpdateListener(a -> {
                if (cancelled) return;
                float t = (float) a.getAnimatedValue();
                focusProgress = startFocus + (endFocus - startFocus) * t;
                floatProgress = startFloat + (endFloat - startFloat) * t;
                frameDrawable.setFocusProgress(focusProgress);
                applyHintVisuals();
            });
            focusAnimator.start();
        }

        private void startIdleShimmerLoop() {
            if (shimmerAnimator != null || cancelled) return;
            shimmerAnimator = ValueAnimator.ofFloat(0f, 1f);
            shimmerAnimator.setDuration(SHIMMER_CYCLE_MS);
            shimmerAnimator.setRepeatCount(ValueAnimator.INFINITE);
            shimmerAnimator.setInterpolator(new LinearInterpolator());
            shimmerAnimator.setStartDelay(rowIndex * 420L);
            shimmerAnimator.addUpdateListener(a -> {
                if (cancelled) return;
                shimmerPhase = (float) a.getAnimatedValue();
                if (frameDrawable != null) {
                    frameDrawable.setSweepPhase(shimmerPhase);
                }
                if (hintLabel != null && floatProgress < 0.15f) {
                    applyShimmerShader();
                }
            });
            shimmerAnimator.start();
        }

        private void startOrbitLoop() {
            if (orbitAnimator != null || cancelled) return;
            orbitAnimator = ValueAnimator.ofFloat(0f, 1f);
            orbitAnimator.setDuration(ORBIT_CYCLE_MS);
            orbitAnimator.setRepeatCount(ValueAnimator.INFINITE);
            orbitAnimator.setInterpolator(new LinearInterpolator());
            orbitAnimator.addUpdateListener(a -> {
                if (cancelled || frameDrawable == null) return;
                frameDrawable.setOrbitPhase((float) a.getAnimatedValue());
            });
            orbitAnimator.start();
        }

        private void stopOrbitLoop() {
            if (orbitAnimator != null) {
                orbitAnimator.cancel();
                orbitAnimator = null;
            }
            if (frameDrawable != null) {
                frameDrawable.setOrbitPhase(-1f);
            }
        }

        private void playPlaceholderReveal() {
            if (hintLabel == null || cancelled) return;
            cancelReveal();
            final Context ctx = container.getContext();
            final String full = originalHint.toString();
            final boolean isLatin = NexoraTypography.isLatinLocale(ctx)
                    && NexoraTypography.canRenderCleanly(uiHintTypeface, full);
            final boolean isRtl = ViewCompat.getLayoutDirection(container) == ViewCompat.LAYOUT_DIRECTION_RTL;
            final float startDx = Ui.dp(ctx, 8) * (isRtl ? -1f : 1f);

            hintLabel.setAlpha(0f);
            hintLabel.setTranslationX(startDx);
            decodeDone = false;

            revealAnimator = ValueAnimator.ofFloat(0f, 1f);
            revealAnimator.setDuration(REVEAL_MS);
            revealAnimator.setStartDelay(rowIndex * 85L);
            revealAnimator.setInterpolator(MotionHelper.easeOutExpo());
            revealAnimator.addUpdateListener(a -> {
                if (cancelled || hintLabel == null || floatProgress > 0.15f) return;
                float t = (float) a.getAnimatedValue();
                hintLabel.setAlpha(Math.min(1f, t * 1.2f));
                hintLabel.setTranslationX(startDx * (1f - t));
                if (isLatin && t < 0.99f) {
                    hintLabel.setText(buildDecodeFrame(full, t));
                } else {
                    hintLabel.setText(originalHint);
                }
            });
            revealAnimator.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    decodeDone = true;
                    if (!cancelled && hintLabel != null) {
                        hintLabel.setText(originalHint);
                        hintLabel.setAlpha(1f);
                        hintLabel.setTranslationX(0f);
                    }
                }
            });
            revealAnimator.start();
        }

        private void cancelReveal() {
            if (revealAnimator != null) {
                revealAnimator.cancel();
                revealAnimator = null;
            }
            decodeDone = true;
            if (hintLabel != null) {
                hintLabel.setText(originalHint);
                hintLabel.setAlpha(1f);
                hintLabel.setTranslationX(0f);
            }
        }

        private static String buildDecodeFrame(String target, float progress) {
            int len = target.length();
            if (len == 0) return "";
            int settled = Math.max(0, Math.min(len, Math.round(len * progress)));
            int tailEnd = Math.min(len, settled + 2);
            StringBuilder sb = new StringBuilder(tailEnd);
            sb.append(target, 0, settled);
            int seed = Math.round(progress * 37f);
            for (int i = settled; i < tailEnd; i++) {
                char c = target.charAt(i);
                if (Character.isLetterOrDigit(c)) {
                    sb.append(DECODE_CHARS.charAt((i * 7 + seed) % DECODE_CHARS.length()));
                } else {
                    sb.append(c);
                }
            }
            return sb.toString();
        }

        private void playIconKineticPulse() {
            if (leadingIcon == null) return;
            leadingIcon.animate().cancel();
            leadingIcon.setScaleX(0.86f);
            leadingIcon.setScaleY(0.86f);
            leadingIcon.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(MotionHelper.easeOutExpo())
                    .start();
        }

        private void updateIconColor(boolean focused, boolean filled) {
            if (leadingIcon == null) return;
            Context ctx = container.getContext();
            boolean dark = ThemeManager.isDarkActive(ctx);
            int colorRes = focused
                    ? (dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan)
                    : (filled ? R.color.nx_primary_cyan : R.color.nx_text_muted);
            int tint = ContextCompat.getColor(ctx, colorRes);
            ImageViewCompat.setImageTintList(leadingIcon, ColorStateList.valueOf(tint));
        }

        private void updateHintPivot() {
            if (hintLabel == null) return;
            boolean isRtl = ViewCompat.getLayoutDirection(container) == ViewCompat.LAYOUT_DIRECTION_RTL;
            hintLabel.setPivotX(isRtl ? hintLabel.getWidth() : 0f);
            hintLabel.setPivotY(hintLabel.getHeight() * 0.5f);
        }

        private boolean shouldShowStaticLabel() {
            return hintLabel == null || floatProgress >= 0.15f
                    || MotionHelper.isReducedMotion(container.getContext());
        }

        private void applyHintVisuals() {
            if (hintLabel == null) return;
            Context ctx = container.getContext();
            boolean dark = ThemeManager.isDarkActive(ctx);
            float liftPx = 14.5f * ctx.getResources().getDisplayMetrics().density;
            float scale = 1f - 0.22f * floatProgress;

            hintLabel.setTranslationY(-liftPx * floatProgress);
            hintLabel.setScaleX(scale);
            hintLabel.setScaleY(scale);

            int restColor = ContextCompat.getColor(ctx, R.color.nx_text_hint);
            int filledBlurColor = ContextCompat.getColor(ctx, R.color.nx_text_muted);
            int activeColor = ContextCompat.getColor(ctx,
                    dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan);
            int targetBase = floatProgress > 0.5f
                    ? (int) argbEvaluator.evaluate(focusProgress, filledBlurColor, activeColor)
                    : (int) argbEvaluator.evaluate(focusProgress, restColor, activeColor);
            currentHintColor = targetBase;
            hintLabel.setTextColor(targetBase);

            // Subtle tracking expansion on floating Latin HUD labels only (keeps non-Latin shaping intact).
            if (NexoraTypography.isLatinLocale(ctx) && NexoraTypography.canRenderCleanly(uiHintTypeface, originalHint)) {
                hintLabel.setLetterSpacing(0.035f * floatProgress);
            } else {
                hintLabel.setLetterSpacing(0f);
            }

            if (floatProgress < 0.15f && !MotionHelper.isReducedMotion(ctx)) {
                applyShimmerShader();
            } else {
                if (hintLabel.getPaint().getShader() != null) {
                    hintLabel.getPaint().setShader(null);
                    hintLabel.invalidate();
                }
            }

            if (floatProgress > 0.15f && !decodeDone) {
                cancelReveal();
            }
        }

        private void applyShimmerShader() {
            if (hintLabel == null) return;
            int w = hintLabel.getWidth();
            if (w <= 0) return;
            Context ctx = container.getContext();
            boolean dark = ThemeManager.isDarkActive(ctx);
            if (shimmerShader == null || shimmerShaderWidth != w || shimmerShaderDark != dark) {
                shimmerShaderWidth = w;
                shimmerShaderDark = dark;
                int base = ContextCompat.getColor(ctx, R.color.nx_text_hint);
                int peak = ContextCompat.getColor(ctx,
                        dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan);
                int core = ContextCompat.getColor(ctx,
                        dark ? R.color.nx_aqua_glow : R.color.nx_neon_blue);
                float span = Math.max(w * 0.65f, Ui.dp(ctx, 90));
                shimmerShader = new LinearGradient(
                        0f, 0f, span, 0f,
                        new int[]{base, base, peak, core, peak, base, base},
                        new float[]{0f, 0.25f, 0.44f, 0.50f, 0.56f, 0.75f, 1f},
                        Shader.TileMode.CLAMP);
            }
            // Sweep cleanly across [-span .. w + span*0.2] during the first 62% of each cycle, then rest.
            float span = Math.max(w * 0.65f, Ui.dp(ctx, 90));
            float tx;
            if (shimmerPhase <= 0.62f) {
                float p = shimmerPhase / 0.62f;
                tx = -span + p * (w + span * 1.15f);
            } else {
                tx = w + span;
            }
            shimmerMatrix.setTranslate(tx, 0f);
            shimmerShader.setLocalMatrix(shimmerMatrix);
            hintLabel.getPaint().setShader(shimmerShader);
            hintLabel.invalidate();
        }

        public void cancel() {
            if (noop || cancelled) return;
            cancelled = true;
            if (focusAnimator != null) { focusAnimator.cancel(); focusAnimator = null; }
            if (shimmerAnimator != null) { shimmerAnimator.cancel(); shimmerAnimator = null; }
            if (orbitAnimator != null) { orbitAnimator.cancel(); orbitAnimator = null; }
            if (revealAnimator != null) { revealAnimator.cancel(); revealAnimator = null; }
            if (hintLabel != null && hintLayoutListener != null) {
                hintLabel.removeOnLayoutChangeListener(hintLayoutListener);
            }
            if (hintLabel != null) {
                hintLabel.getPaint().setShader(null);
                hintLabel.setText(originalHint);
            }
            if (input != null && textWatcher != null) {
                input.removeTextChangedListener(textWatcher);
            }
            if (container != null && detachListener != null) {
                container.removeOnAttachStateChangeListener(detachListener);
            }
            if (leadingIcon != null) {
                leadingIcon.animate().cancel();
            }
        }
    }

    /**
     * Custom glass container drawable featuring:
     * - Clean rounded dark/light surface with soft top-edge inner sheen
     * - Base border blending smoothly on focus
     * - 4-corner cyber HUD L-brackets expanding smoothly on focus
     * - Idle diagonal holographic glass sweep
     * - Focus center-out bottom laser scanline
     * - Focus perimeter photon trace traveling around the border
     */
    static final class FuturisticFrameDrawable extends Drawable {
        private final Context ctx;
        private final int rowIndex;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sweepPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bracketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint laserPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint laserGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint orbitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final ArgbEvaluator argb = new ArgbEvaluator();
        private final RectF rect = new RectF();
        private final Path borderPath = new Path();
        private final Path orbitSegment = new Path();
        private final PathMeasure pathMeasure = new PathMeasure();
        private final Matrix sweepMatrix = new Matrix();

        private LinearGradient sweepShader;
        private LinearGradient sheenShader;
        private int lastW = -1;
        private int lastH = -1;
        private boolean lastDark = false;

        private float focusProgress = 0f;
        private float sweepPhase = 0f;
        private float orbitPhase = -1f;
        private boolean filled = false;

        FuturisticFrameDrawable(Context ctx, int rowIndex) {
            this.ctx = ctx;
            this.rowIndex = rowIndex;
            strokePaint.setStyle(Paint.Style.STROKE);
            bracketPaint.setStyle(Paint.Style.STROKE);
            bracketPaint.setStrokeCap(Paint.Cap.ROUND);
            bracketPaint.setStrokeJoin(Paint.Join.ROUND);
            laserPaint.setStyle(Paint.Style.STROKE);
            laserPaint.setStrokeCap(Paint.Cap.ROUND);
            laserGlowPaint.setStyle(Paint.Style.STROKE);
            laserGlowPaint.setStrokeCap(Paint.Cap.ROUND);
            orbitPaint.setStyle(Paint.Style.STROKE);
            orbitPaint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setFocusProgress(float p) {
            this.focusProgress = Math.max(0f, Math.min(1f, p));
            invalidateSelf();
        }

        void setSweepPhase(float p) {
            this.sweepPhase = p;
            invalidateSelf();
        }

        void setOrbitPhase(float p) {
            this.orbitPhase = p;
            invalidateSelf();
        }

        void setFilled(boolean filled) {
            if (this.filled != filled) {
                this.filled = filled;
                invalidateSelf();
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;

            boolean dark = ThemeManager.isDarkActive(ctx);
            float dp = ctx.getResources().getDisplayMetrics().density;
            float inset = 1.2f * dp;
            float radius = 14f * dp;
            rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);

            if (w != lastW || h != lastH || dark != lastDark) {
                lastW = w;
                lastH = h;
                lastDark = dark;
                borderPath.reset();
                borderPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
                pathMeasure.setPath(borderPath, true);

                int sheenTop = withAlpha(
                        ContextCompat.getColor(ctx, dark ? R.color.nx_electric_cyan : R.color.nx_soft_white),
                        dark ? 22 : 120);
                sheenShader = new LinearGradient(
                        0f, rect.top, 0f, rect.top + rect.height() * 0.45f,
                        sheenTop, Color.TRANSPARENT, Shader.TileMode.CLAMP);
                sheenPaint.setShader(sheenShader);

                int sweepColor = withAlpha(
                        ContextCompat.getColor(ctx, dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan),
                        dark ? 24 : 18);
                float bandW = Math.max(w * 0.36f, 68f * dp);
                sweepShader = new LinearGradient(
                        0f, 0f, bandW, bandW * 0.35f,
                        new int[]{Color.TRANSPARENT, sweepColor, Color.TRANSPARENT},
                        new float[]{0f, 0.5f, 1f},
                        Shader.TileMode.CLAMP);
                sweepPaint.setShader(sweepShader);
            }

            // 1. Glass base fill + subtle inner top sheen
            fillPaint.setColor(ContextCompat.getColor(ctx, R.color.nx_input_bg));
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
            canvas.drawRoundRect(rect, radius, radius, sheenPaint);

            // 2. Idle diagonal holographic surface sweep (clipped cleanly inside the glass box)
            if (sweepPhase >= 0f && sweepPhase <= 0.65f && !MotionHelper.isReducedMotion(ctx)) {
                float p = sweepPhase / 0.65f;
                float travel = w + 120f * dp;
                float tx = b.left - 90f * dp + p * travel;
                sweepMatrix.setTranslate(tx, b.top);
                sweepShader.setLocalMatrix(sweepMatrix);
                canvas.save();
                canvas.clipPath(borderPath);
                canvas.drawRect(rect, sweepPaint);
                canvas.restore();
            }

            // 3. Base border stroke
            int baseStroke = ContextCompat.getColor(ctx, R.color.nx_input_stroke);
            int activeStroke = ContextCompat.getColor(ctx,
                    dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan);
            int idleTint = filled
                    ? (int) argb.evaluate(0.32f, baseStroke, activeStroke)
                    : baseStroke;
            int blendedStroke = (int) argb.evaluate(focusProgress, idleTint, withAlpha(activeStroke, dark ? 195 : 210));
            strokePaint.setColor(blendedStroke);
            strokePaint.setStrokeWidth((1f + 0.35f * focusProgress) * dp);
            canvas.drawRoundRect(rect, radius, radius, strokePaint);

            // 4. Traveling perimeter photon trace while focused
            if (focusProgress > 0.25f && orbitPhase >= 0f && !MotionHelper.isReducedMotion(ctx)) {
                float pathLen = pathMeasure.getLength();
                if (pathLen > 0f) {
                    float segLen = pathLen * 0.14f;
                    float startD = ((orbitPhase + rowIndex * 0.27f) % 1f) * pathLen;
                    float endD = startD + segLen;
                    int traceColor = withAlpha(
                            ContextCompat.getColor(ctx, dark ? R.color.nx_aqua_glow : R.color.nx_neon_blue),
                            Math.round((dark ? 210 : 175) * focusProgress));
                    orbitPaint.setColor(traceColor);
                    orbitPaint.setStrokeWidth(1.8f * dp);
                    orbitSegment.reset();
                    if (endD <= pathLen) {
                        pathMeasure.getSegment(startD, endD, orbitSegment, true);
                    } else {
                        pathMeasure.getSegment(startD, pathLen, orbitSegment, true);
                        pathMeasure.getSegment(0f, endD - pathLen, orbitSegment, true);
                    }
                    canvas.drawPath(orbitSegment, orbitPaint);
                }
            }

            // 5. Center-out bottom laser scanline on focus
            if (focusProgress > 0.02f) {
                float halfW = (rect.width() * 0.44f) * focusProgress;
                float cx = rect.centerX();
                float ly = rect.bottom - 0.6f * dp;
                int cyan = ContextCompat.getColor(ctx, dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan);
                int aqua = ContextCompat.getColor(ctx, dark ? R.color.nx_aqua_glow : R.color.nx_neon_blue);
                float leftX = cx - halfW;
                float rightX = cx + halfW;
                if (rightX > leftX + 1f) {
                    LinearGradient beam = new LinearGradient(
                            leftX, ly, rightX, ly,
                            new int[]{Color.TRANSPARENT, withAlpha(cyan, 210), withAlpha(aqua, 245), withAlpha(cyan, 210), Color.TRANSPARENT},
                            new float[]{0f, 0.22f, 0.50f, 0.78f, 1f},
                            Shader.TileMode.CLAMP);
                    laserGlowPaint.setShader(beam);
                    laserGlowPaint.setAlpha(Math.round((dark ? 85 : 55) * focusProgress));
                    laserGlowPaint.setStrokeWidth(4.5f * dp);
                    canvas.drawLine(leftX, ly, rightX, ly, laserGlowPaint);

                    laserPaint.setShader(beam);
                    laserPaint.setAlpha(Math.round(255 * focusProgress));
                    laserPaint.setStrokeWidth(1.8f * dp);
                    canvas.drawLine(leftX, ly, rightX, ly, laserPaint);
                }
            }

            // 6. Cyber HUD 4-corner L-brackets (subtle idle ticks -> locked electric brackets on focus)
            float armLen = (4.5f + 5f * focusProgress) * dp;
            float brInset = 2.6f * dp;
            float brAlpha = dark ? (0.42f + 0.54f * focusProgress) : (0.28f + 0.62f * focusProgress);
            int brColor = withAlpha(
                    ContextCompat.getColor(ctx, dark
                            ? (focusProgress > 0.5f ? R.color.nx_aqua_glow : R.color.nx_electric_cyan)
                            : R.color.nx_primary_cyan),
                    Math.round(255 * brAlpha));
            bracketPaint.setColor(brColor);
            bracketPaint.setStrokeWidth((1.15f + 0.55f * focusProgress) * dp);

            float lx = rect.left + brInset;
            float rx = rect.right - brInset;
            float ty = rect.top + brInset;
            float by = rect.bottom - brInset;
            float c = 4.5f * dp;

            // Top-left
            canvas.drawLine(lx, ty + armLen, lx, ty + c, bracketPaint);
            canvas.drawLine(lx + c, ty, lx + armLen, ty, bracketPaint);
            // Top-right
            canvas.drawLine(rx - armLen, ty, rx - c, ty, bracketPaint);
            canvas.drawLine(rx, ty + c, rx, ty + armLen, bracketPaint);
            // Bottom-left
            canvas.drawLine(lx, by - armLen, lx, by - c, bracketPaint);
            canvas.drawLine(lx + c, by, lx + armLen, by, bracketPaint);
            // Bottom-right
            canvas.drawLine(rx - armLen, by, rx - c, by, bracketPaint);
            canvas.drawLine(rx, by - c, rx, by - armLen, bracketPaint);
        }

        private static int withAlpha(int color, int alpha) {
            int clamped = Math.max(0, Math.min(255, alpha));
            return (color & 0x00FFFFFF) | (clamped << 24);
        }

        @Override public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            bracketPaint.setAlpha(alpha);
        }

        @Override public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
        }

        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
