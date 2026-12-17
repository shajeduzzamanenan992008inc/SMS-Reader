package com.omega.nexora;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import androidx.core.os.HandlerCompat;
import android.widget.ProgressBar;

/**
 * Lightweight, lifecycle-safe animation helper following the NexOra motion curve
 * (cubic-bezier 0.16, 1.0, 0.3, 1.0), enforcing 4-second startup and shutdown delays,
 * and respecting Android reduced-motion settings.
 */
public final class MotionHelper {

    public static final long DURATION_TAB_MS = 200L;
    public static final long DURATION_STARTUP_DELAY_MS = 4000L;
    public static final long DURATION_SHUTDOWN_DELAY_MS = 4000L;
    public static final long DURATION_SPLASH_HOLD_MS = DURATION_STARTUP_DELAY_MS;
    public static final long DURATION_SPLASH_FADE_MS = 280L;
    public static final long DURATION_FOOTER_TRANSITION_MS = 220L;
    public static final long DURATION_CHART_MS = 420L;
    public static final long DURATION_PULSE_MS = 1400L;

    private static final Handler MAIN_HANDLER = HandlerCompat.createAsync(Looper.getMainLooper());
    private static Boolean reducedMotionOverrideForTesting = null;

    private MotionHelper() {}

    public static void setReducedMotionForTesting(Boolean override) {
        reducedMotionOverrideForTesting = override;
    }

    public static boolean isReducedMotion(Context ctx) {
        if (ctx != null && Prefs.reducedMotion(ctx)) return true;
        if (reducedMotionOverrideForTesting != null) {
            return reducedMotionOverrideForTesting;
        }
        if (ctx == null) return false;
        try {
            float scale = Settings.Global.getFloat(
                    ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale <= 0f;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static Interpolator easeOutExpo() {
        return new PathInterpolator(0.16f, 1.0f, 0.3f, 1.0f);
    }

    public static void animatePageReveal(View v) {
        if (v == null) return;
        v.animate().cancel();
        if (isReducedMotion(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        float offset = 8f * v.getResources().getDisplayMetrics().density;
        v.setAlpha(0.05f);
        v.setTranslationY(offset);
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(DURATION_TAB_MS)
                .setInterpolator(easeOutExpo())
                .start();
    }

    public static void animateRowEntrance(View v, int index) {
        if (v == null) return;
        v.animate().cancel();
        if (isReducedMotion(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        float offset = 6f * v.getResources().getDisplayMetrics().density;
        v.setAlpha(0f);
        v.setTranslationY(offset);
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(Math.min(index, 6) * 28L)
                .setDuration(220L)
                .setInterpolator(easeOutExpo())
                .start();
    }

    public static void animateEmblemPop(View v) {
        if (v == null) return;
        v.animate().cancel();
        if (isReducedMotion(v.getContext())) {
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        v.setAlpha(0f);
        v.setScaleX(0.9f);
        v.setScaleY(0.9f);
        v.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(300L)
                .setInterpolator(easeOutExpo())
                .start();
    }

    /** Animates an integer KPI TextView smoothly from its previous real value to {@code target}. */
    public static void animateIntCounter(android.widget.TextView tv, int target, Context ctx) {
        if (tv == null || ctx == null) return;
        Object prevAnim = tv.getTag(R.id.tag_counter_anim);
        if (prevAnim instanceof ValueAnimator) {
            ((ValueAnimator) prevAnim).cancel();
        }
        Object prevValObj = tv.getTag(R.id.tag_last_int_val);
        int from = prevValObj instanceof Integer ? (Integer) prevValObj : target;
        tv.setTag(R.id.tag_last_int_val, target);

        if (from == target || isReducedMotion(ctx) || !tv.isAttachedToWindow()) {
            tv.setText(Ui.count(ctx, target));
            tv.setTypeface(NexoraTypography.resolveStatTypeface(ctx, tv.getText()));
            return;
        }
        ValueAnimator anim = ValueAnimator.ofInt(from, target);
        anim.setDuration(DURATION_CHART_MS);
        anim.setInterpolator(easeOutExpo());
        anim.addUpdateListener(a -> {
            int val = (Integer) a.getAnimatedValue();
            tv.setText(Ui.count(ctx, val));
        });
        tv.setTag(R.id.tag_counter_anim, anim);
        tv.setTypeface(NexoraTypography.resolveStatTypeface(ctx, Ui.count(ctx, target)));
        anim.start();
    }

    /** Animates a currency amount KPI TextView smoothly from its previous real value to {@code target}. */
    public static void animateAmountCounter(android.widget.TextView tv, double target, Context ctx) {
        if (tv == null || ctx == null) return;
        Object prevAnim = tv.getTag(R.id.tag_counter_anim);
        if (prevAnim instanceof ValueAnimator) {
            ((ValueAnimator) prevAnim).cancel();
        }
        Object prevValObj = tv.getTag(R.id.tag_last_double_val);
        double from = prevValObj instanceof Double ? (Double) prevValObj : target;
        tv.setTag(R.id.tag_last_double_val, target);

        String finalFormatted = Ui.ltr(ctx, ctx.getString(R.string.currency_amount_fmt, Ui.money(ctx, target)));
        if (Math.abs(from - target) < 0.005 || isReducedMotion(ctx) || !tv.isAttachedToWindow()) {
            tv.setText(finalFormatted);
            tv.setTypeface(NexoraTypography.resolveStatTypeface(ctx, finalFormatted));
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat((float) from, (float) target);
        anim.setDuration(DURATION_CHART_MS);
        anim.setInterpolator(easeOutExpo());
        anim.addUpdateListener(a -> {
            double val = (Float) a.getAnimatedValue();
            tv.setText(Ui.ltr(ctx, ctx.getString(R.string.currency_amount_fmt, Ui.money(ctx, val))));
        });
        tv.setTag(R.id.tag_counter_anim, anim);
        tv.setTypeface(NexoraTypography.resolveStatTypeface(ctx, finalFormatted));
        anim.start();
    }

    /** Starts continuous rotation on a Sync button icon while sync is running. */
    public static ObjectAnimator startSyncSpin(View icon) {
        if (icon == null || isReducedMotion(icon.getContext())) return null;
        ObjectAnimator anim = ObjectAnimator.ofFloat(icon, View.ROTATION, 0f, 360f);
        anim.setDuration(900L);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new LinearInterpolator());
        anim.start();
        return anim;
    }

    public static void stopSyncSpin(ObjectAnimator anim, View icon) {
        if (anim != null) anim.cancel();
        if (icon != null) icon.setRotation(0f);
    }

    public static ObjectAnimator startBeaconPulse(View dot) {
        if (dot == null || isReducedMotion(dot.getContext())) {
            if (dot != null) {
                dot.setAlpha(1f);
                dot.setScaleX(1f);
                dot.setScaleY(1f);
            }
            return null;
        }
        PropertyValuesHolder sx = PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.35f, 1f);
        PropertyValuesHolder sy = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.35f, 1f);
        PropertyValuesHolder a = PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.55f, 1f);
        ObjectAnimator anim = ObjectAnimator.ofPropertyValuesHolder(dot, sx, sy, a);
        anim.setDuration(DURATION_PULSE_MS);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(easeOutExpo());
        anim.start();
        return anim;
    }

    public static void stopBeaconPulse(ObjectAnimator anim, View dot) {
        if (anim != null) {
            anim.cancel();
        }
        if (dot != null) {
            dot.setAlpha(1f);
            dot.setScaleX(1f);
            dot.setScaleY(1f);
        }
    }

    public static void revealFooter(View footerContainer) {
        if (footerContainer == null) return;
        footerContainer.animate().cancel();
        footerContainer.setVisibility(View.VISIBLE);
        if (isReducedMotion(footerContainer.getContext())) {
            footerContainer.setAlpha(1f);
            footerContainer.setTranslationY(0f);
            return;
        }
        float offset = 14f * footerContainer.getResources().getDisplayMetrics().density;
        footerContainer.setAlpha(0f);
        footerContainer.setTranslationY(offset);
        footerContainer.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(DURATION_FOOTER_TRANSITION_MS)
                .setInterpolator(easeOutExpo())
                .setListener(null)
                .start();
    }

    public static void hideFooterBeforeShutdown(View footerContainer, Runnable afterHidden) {
        if (footerContainer == null || footerContainer.getVisibility() != View.VISIBLE) {
            if (footerContainer != null) {
                footerContainer.setVisibility(View.GONE);
                footerContainer.setAlpha(0f);
            }
            if (afterHidden != null) afterHidden.run();
            return;
        }
        cancelSequence(footerContainer);
        if (isReducedMotion(footerContainer.getContext())) {
            footerContainer.setVisibility(View.GONE);
            footerContainer.setAlpha(0f);
            if (afterHidden != null) afterHidden.run();
            return;
        }
        footerContainer.animate()
                .alpha(0f)
                .setDuration(140L)
                .setInterpolator(easeOutExpo())
                .setListener(null)
                .start();
        final SequenceHandle hideHandle = new SequenceHandle(null, null);
        footerContainer.setTag(hideHandle);
        hideHandle.pendingRunnable = () -> {
            if (hideHandle.cancelled) return;
            footerContainer.setVisibility(View.GONE);
            footerContainer.setAlpha(0f);
            if (afterHidden != null) afterHidden.run();
        };
        MAIN_HANDLER.postDelayed(hideHandle.pendingRunnable, 140L);
    }

    public static void cancelSequence(View overlay) {
        if (overlay == null) return;
        overlay.animate().cancel();
        Object tag = overlay.getTag();
        if (tag instanceof SequenceHandle) {
            ((SequenceHandle) tag).cancel();
            overlay.setTag(null);
        }
    }

    public static void playSplashDismiss(View splashOverlay, View emblem) {
        playStartupAnimation(splashOverlay, emblem, null, null, null);
    }

    /**
     * Plays the 4-second (4000ms) startup splash animation while keeping footer hidden,
     * then fades out and reveals footerContainer right after startup completes.
     */
    public static void playStartupAnimation(
            View splashOverlay,
            View emblem,
            ProgressBar progressBar,
            View footerContainer,
            Runnable onFinished) {
        if (footerContainer != null) {
            cancelSequence(footerContainer);
            footerContainer.setVisibility(View.GONE);
            footerContainer.setAlpha(0f);
        }
        if (splashOverlay == null) {
            revealFooter(footerContainer);
            if (onFinished != null) onFinished.run();
            return;
        }
        cancelSequence(splashOverlay);
        if (emblem != null) emblem.animate().cancel();

        if (isReducedMotion(splashOverlay.getContext())) {
            splashOverlay.setVisibility(View.GONE);
            splashOverlay.setAlpha(0f);
            if (progressBar != null) progressBar.setProgress(100);
            revealFooter(footerContainer);
            if (onFinished != null) onFinished.run();
            return;
        }

        splashOverlay.setAlpha(1f);
        splashOverlay.setVisibility(View.VISIBLE);

        final ObjectAnimator emblemPulse;
        if (emblem != null) {
            emblem.setAlpha(0.25f);
            emblem.setScaleX(0.86f);
            emblem.setScaleY(0.86f);
            emblem.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(550L)
                    .setInterpolator(easeOutExpo())
                    .start();
            PropertyValuesHolder sx = PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.06f, 1f);
            PropertyValuesHolder sy = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.06f, 1f);
            emblemPulse = ObjectAnimator.ofPropertyValuesHolder(emblem, sx, sy);
            emblemPulse.setDuration(1300L);
            emblemPulse.setStartDelay(550L);
            emblemPulse.setRepeatCount(ValueAnimator.INFINITE);
            emblemPulse.setInterpolator(easeOutExpo());
            emblemPulse.start();
        } else {
            emblemPulse = null;
        }

        final ObjectAnimator progressAnim;
        if (progressBar != null) {
            progressBar.setMax(100);
            progressBar.setProgress(0);
            progressAnim = ObjectAnimator.ofInt(progressBar, "progress", 0, 100);
            progressAnim.setDuration(DURATION_STARTUP_DELAY_MS);
            progressAnim.setInterpolator(new LinearInterpolator());
            progressAnim.start();
        } else {
            progressAnim = null;
        }

        final SequenceHandle handle = new SequenceHandle(emblemPulse, progressAnim);
        splashOverlay.setTag(handle);

        handle.pendingRunnable = () -> {
            if (handle.cancelled) return;
            if (emblemPulse != null) emblemPulse.cancel();
            if (progressAnim != null) progressAnim.cancel();
            splashOverlay.animate()
                    .alpha(0f)
                    .setDuration(DURATION_SPLASH_FADE_MS)
                    .setInterpolator(easeOutExpo())
                    .setListener(null)
                    .start();
            handle.pendingRunnable = () -> {
                if (handle.cancelled) return;
                splashOverlay.setVisibility(View.GONE);
                splashOverlay.setAlpha(0f);
                revealFooter(footerContainer);
                if (onFinished != null) onFinished.run();
            };
            MAIN_HANDLER.postDelayed(handle.pendingRunnable, DURATION_SPLASH_FADE_MS);
        };
        MAIN_HANDLER.postDelayed(handle.pendingRunnable, DURATION_STARTUP_DELAY_MS);
    }

    /**
     * Hides footer.svg BEFORE playing the 4-second (4000ms) shutdown animation,
     * then invokes {@code onFinished}.
     */
    public static void playShutdownAnimation(
            View shutdownOverlay,
            View emblem,
            ProgressBar progressBar,
            View footerContainer,
            Runnable onFinished) {
        hideFooterBeforeShutdown(footerContainer, () -> {
            if (shutdownOverlay == null) {
                if (onFinished != null) onFinished.run();
                return;
            }
            cancelSequence(shutdownOverlay);
            if (emblem != null) emblem.animate().cancel();

            if (isReducedMotion(shutdownOverlay.getContext())) {
                shutdownOverlay.setVisibility(View.GONE);
                shutdownOverlay.setAlpha(0f);
                if (onFinished != null) onFinished.run();
                return;
            }

            shutdownOverlay.setVisibility(View.VISIBLE);
            shutdownOverlay.setAlpha(0f);
            shutdownOverlay.animate()
                    .alpha(1f)
                    .setDuration(240L)
                    .setInterpolator(easeOutExpo())
                    .setListener(null)
                    .start();

            if (emblem != null) {
                emblem.setAlpha(1f);
                emblem.setScaleX(1f);
                emblem.setScaleY(1f);
                emblem.animate()
                        .alpha(0.38f)
                        .scaleX(0.84f)
                        .scaleY(0.84f)
                        .setDuration(DURATION_SHUTDOWN_DELAY_MS)
                        .setInterpolator(easeOutExpo())
                        .start();
            }

            final ObjectAnimator drainAnim;
            if (progressBar != null) {
                progressBar.setMax(100);
                progressBar.setProgress(100);
                drainAnim = ObjectAnimator.ofInt(progressBar, "progress", 100, 0);
                drainAnim.setDuration(DURATION_SHUTDOWN_DELAY_MS);
                drainAnim.setInterpolator(new LinearInterpolator());
                drainAnim.start();
            } else {
                drainAnim = null;
            }

            final SequenceHandle handle = new SequenceHandle(null, drainAnim);
            shutdownOverlay.setTag(handle);
            handle.pendingRunnable = () -> {
                if (handle.cancelled) return;
                if (drainAnim != null) drainAnim.cancel();
                if (onFinished != null) onFinished.run();
            };
            MAIN_HANDLER.postDelayed(handle.pendingRunnable, DURATION_SHUTDOWN_DELAY_MS);
        });
    }

    private static final class SequenceHandle {
        final Animator primary;
        final Animator secondary;
        Runnable pendingRunnable;
        boolean cancelled = false;

        SequenceHandle(Animator primary, Animator secondary) {
            this.primary = primary;
            this.secondary = secondary;
        }

        void cancel() {
            cancelled = true;
            if (pendingRunnable != null) MAIN_HANDLER.removeCallbacks(pendingRunnable);
            if (primary != null) primary.cancel();
            if (secondary != null) secondary.cancel();
        }
    }
}
