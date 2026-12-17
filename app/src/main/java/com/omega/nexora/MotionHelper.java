package com.omega.nexora;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * Lightweight, lifecycle-safe animation helper following the NexOra motion curve
 * (cubic-bezier 0.16, 1.0, 0.3, 1.0) and respecting Android reduced-motion settings.
 */
public final class MotionHelper {

    public static final long DURATION_TAB_MS = 200L;
    public static final long DURATION_SPLASH_HOLD_MS = 380L;
    public static final long DURATION_SPLASH_FADE_MS = 220L;
    public static final long DURATION_CHART_MS = 420L;
    public static final long DURATION_PULSE_MS = 1400L;

    private static Boolean reducedMotionOverrideForTesting = null;

    private MotionHelper() {}

    public static void setReducedMotionForTesting(Boolean override) {
        reducedMotionOverrideForTesting = override;
    }

    public static boolean isReducedMotion(Context ctx) {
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

    public static void playSplashDismiss(View splashOverlay, View emblem) {
        if (splashOverlay == null) return;
        splashOverlay.animate().cancel();
        if (emblem != null) emblem.animate().cancel();
        if (isReducedMotion(splashOverlay.getContext())) {
            splashOverlay.setVisibility(View.GONE);
            splashOverlay.setAlpha(0f);
            return;
        }
        splashOverlay.setAlpha(1f);
        splashOverlay.setVisibility(View.VISIBLE);
        if (emblem != null) {
            emblem.setScaleX(0.92f);
            emblem.setScaleY(0.92f);
            emblem.animate().scaleX(1f).scaleY(1f).setDuration(260L).setInterpolator(easeOutExpo()).start();
        }
        splashOverlay.animate()
                .alpha(0f)
                .setStartDelay(DURATION_SPLASH_HOLD_MS)
                .setDuration(DURATION_SPLASH_FADE_MS)
                .setListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        splashOverlay.setVisibility(View.GONE);
                    }
                    @Override public void onAnimationCancel(Animator animation) {
                        splashOverlay.setVisibility(View.GONE);
                    }
                })
                .start();
    }
}
