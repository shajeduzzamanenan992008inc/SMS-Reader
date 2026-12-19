package com.omega.nexora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;

import com.google.android.material.card.MaterialCardView;

/**
 * Reusable NexOra Glow Component System:
 * - Animated glow cards (border illumination, gradient depth, press feedback)
 * - Glow buttons (neon outline + tactile press scale)
 * - Glow focus inputs
 * - Glow translucent dialogs with animated cosmic border pulse
 * - Theme-aware semantic glow status badges
 */
public final class GlowStyleHelper {

    private GlowStyleHelper() {}

    /** Attaches tactile press micro-feedback (scale 0.98f) to clickable cards and buttons. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    public static void attachPressFeedback(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            if (MotionHelper.isReducedMotion(v.getContext()) || !v.isEnabled()) {
                return false;
            }
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.98f).scaleY(0.98f)
                        .setDuration(90L)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(160L)
                        .setInterpolator(MotionHelper.easeOutExpo())
                        .start();
            }
            return false;
        });
    }

    /** Applies controlled cyan/blue neon border illumination and subtle gradient elevation to a MaterialCardView. */
    public static void applyGlowCard(MaterialCardView card, boolean strongAccent) {
        if (card == null) return;
        Context ctx = card.getContext();
        boolean dark = ThemeManager.isDarkActive(ctx);
        int strokeColor = ContextCompat.getColor(ctx,
                strongAccent ? R.color.nx_glow_stroke_strong : R.color.nx_glow_stroke);
        card.setStrokeColor(strokeColor);
        card.setStrokeWidth(Ui.dp(ctx, 1));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            int glowColor = ContextCompat.getColor(ctx,
                    dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan);
            card.setOutlineAmbientShadowColor(glowColor);
            card.setOutlineSpotShadowColor(glowColor);
            card.setCardElevation(Ui.dp(ctx, dark ? (strongAccent ? 6 : 3) : (strongAccent ? 4 : 2)));
        }
    }

    /** Gently pulses the stroke illumination of a MaterialCardView without replacing its surface background. */
    public static ValueAnimator startMaterialCardStrokePulse(MaterialCardView card) {
        if (card == null || MotionHelper.isReducedMotion(card.getContext())) {
            return null;
        }
        Context ctx = card.getContext();
        boolean dark = ThemeManager.isDarkActive(ctx);
        int cyan = ContextCompat.getColor(ctx, R.color.nx_electric_cyan);
        int aqua = ContextCompat.getColor(ctx, R.color.nx_aqua_glow);
        int blue = ContextCompat.getColor(ctx, R.color.nx_neon_blue);
        card.setStrokeWidth(Math.max(2, Math.round(Ui.dp(ctx, 1) * 1.4f)));

        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(3200L);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setInterpolator(MotionHelper.easeOutExpo());
        anim.addUpdateListener(a -> {
            if (!card.isAttachedToWindow()) return;
            float t = (float) a.getAnimatedValue();
            int blended = t < 0.5f
                    ? blendColors(cyan, aqua, t * 2f)
                    : blendColors(aqua, blue, (t - 0.5f) * 2f);
            int alpha = dark ? Math.round(115 + 115 * t) : Math.round(85 + 85 * t);
            card.setStrokeColor(withAlpha(blended, alpha));
        });
        anim.start();
        return anim;
    }

    /** Gently pulses the stroke illumination of a highlighted gradient card (e.g., Hero card). */
    public static ValueAnimator startCardBorderGlowPulse(View target) {
        if (target == null || MotionHelper.isReducedMotion(target.getContext())) {
            return null;
        }
        Context ctx = target.getContext();
        int baseColor = ContextCompat.getColor(ctx, R.color.nx_electric_cyan);
        int secondaryColor = ContextCompat.getColor(ctx, R.color.nx_aqua_glow);
        float strokePx = Math.max(2f, Ui.dp(ctx, 1) * 1.3f);
        float radiusPx = Ui.dp(ctx, 24);
        boolean dark = ThemeManager.isDarkActive(ctx);

        int heroStart = ContextCompat.getColor(ctx, R.color.nx_hero_start);
        int heroCenter = ContextCompat.getColor(ctx, R.color.nx_hero_center);
        int heroEnd = ContextCompat.getColor(ctx, R.color.nx_hero_end);

        final GradientDrawable gd = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{heroStart, heroCenter, heroEnd});
        gd.setCornerRadius(radiusPx);
        gd.setStroke(Math.round(strokePx), withAlpha(baseColor, dark ? 110 : 90));
        target.setBackground(gd);

        ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(3400L);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setInterpolator(MotionHelper.easeOutExpo());
        anim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            int blended = blendColors(baseColor, secondaryColor, t);
            int alpha = dark ? Math.round(95 + 115 * t) : Math.round(80 + 80 * t);
            gd.setStroke(Math.round(strokePx), withAlpha(blended, alpha));
        });
        anim.start();
        return anim;
    }

    /** Attaches an animated focus glow halo to EditText containers or direct EditTexts. */
    public static void attachInputFocusGlow(EditText input, View containerOverride) {
        if (input == null) return;
        final View target = containerOverride != null ? containerOverride : input;
        applyInputDrawableState(target, input.hasFocus());
        tintInputIcon(target, input.hasFocus());

        input.setOnFocusChangeListener((v, hasFocus) -> {
            Context ctx = v.getContext();
            if (!MotionHelper.isReducedMotion(ctx)) {
                target.animate()
                        .scaleX(hasFocus ? 1.015f : 1f)
                        .scaleY(hasFocus ? 1.015f : 1f)
                        .setDuration(180L)
                        .setInterpolator(MotionHelper.easeOutExpo())
                        .start();
            }
            applyInputDrawableState(target, hasFocus);
            tintInputIcon(target, hasFocus);
        });
    }

    private static void applyInputDrawableState(View target, boolean focused) {
        Context ctx = target.getContext();
        boolean dark = ThemeManager.isDarkActive(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(Ui.dp(ctx, 14));
        gd.setColor(ContextCompat.getColor(ctx, R.color.nx_input_bg));
        int strokeColor = ContextCompat.getColor(ctx,
                focused ? R.color.nx_electric_cyan : R.color.nx_glow_stroke);
        gd.setStroke(Math.max(1, Math.round(Ui.dp(ctx, 1) * (focused ? 2f : 1.2f))), strokeColor);
        target.setBackground(gd);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            int glow = ContextCompat.getColor(ctx,
                    dark ? R.color.nx_electric_cyan : R.color.nx_primary_cyan);
            target.setOutlineAmbientShadowColor(glow);
            target.setOutlineSpotShadowColor(glow);
            target.setElevation(Ui.dp(ctx, focused ? (dark ? 6 : 4) : 1));
        }
    }

    private static void tintInputIcon(View container, boolean focused) {
        if (!(container instanceof ViewGroup)) return;
        View iconView = container.findViewWithTag("nx_input_icon");
        if (iconView instanceof ImageView) {
            Context ctx = container.getContext();
            int tint = ContextCompat.getColor(ctx,
                    focused ? R.color.nx_aqua_glow : R.color.nx_electric_cyan);
            ImageViewCompat.setImageTintList((ImageView) iconView, ColorStateList.valueOf(tint));
        }
    }

    /**
     * Applies translucent cosmic surface, animated neon cyan border glow, script-safe typography pass,
     * glowing display title styling, primary CTA pill treatment, and >=48dp tactile press feedback.
     */
    public static void styleDialog(AlertDialog dialog) {
        if (dialog == null) return;
        Context ctx = dialog.getContext();
        Window window = dialog.getWindow();
        if (window != null) {
            int surfaceStart = ContextCompat.getColor(ctx, R.color.nx_dialog_surface);
            int surfaceEnd = ContextCompat.getColor(ctx, R.color.nx_cosmic_navy);
            int cyan = ContextCompat.getColor(ctx, R.color.nx_electric_cyan);
            int aqua = ContextCompat.getColor(ctx, R.color.nx_aqua_glow);
            int blue = ContextCompat.getColor(ctx, R.color.nx_neon_blue);
            boolean dark = ThemeManager.isDarkActive(ctx);
            int strokePx = Math.max(2, Math.round(Ui.dp(ctx, 1) * 1.6f));

            final GradientDrawable gd = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{surfaceStart, surfaceEnd});
            gd.setCornerRadius(Ui.dp(ctx, 22));
            gd.setStroke(strokePx, ContextCompat.getColor(ctx, R.color.nx_dialog_glow_stroke));

            int inset = Ui.dp(ctx, 12);
            Drawable bg = new InsetDrawable(gd, inset, inset, inset, inset);
            window.setBackgroundDrawable(bg);

            View decor = window.getDecorView();
            if (decor != null) {
                NexoraTypography.applyToTree(decor);
                TextView title = decor.findViewById(androidx.appcompat.R.id.alertTitle);
                if (title == null) {
                    View fallback = decor.findViewById(android.R.id.title);
                    if (fallback instanceof TextView) title = (TextView) fallback;
                }
                if (title != null) {
                    NexoraTypography.applyDisplayTitle(title, true);
                }

                View customPanel = decor.findViewById(androidx.appcompat.R.id.customPanel);
                if (customPanel != null && customPanel.getVisibility() == View.VISIBLE) {
                    MotionHelper.animatePageReveal(customPanel);
                }

                if (!MotionHelper.isReducedMotion(ctx)) {
                    final ValueAnimator borderPulse = ValueAnimator.ofFloat(0f, 1f);
                    borderPulse.setDuration(2800L);
                    borderPulse.setRepeatCount(ValueAnimator.INFINITE);
                    borderPulse.setRepeatMode(ValueAnimator.REVERSE);
                    borderPulse.setInterpolator(MotionHelper.easeOutExpo());
                    borderPulse.addUpdateListener(a -> {
                        if (!dialog.isShowing()) {
                            a.cancel();
                            return;
                        }
                        float t = (float) a.getAnimatedValue();
                        int blended = t < 0.5f
                                ? blendColors(cyan, aqua, t * 2f)
                                : blendColors(aqua, blue, (t - 0.5f) * 2f);
                        int alpha = dark ? Math.round(125 + 110 * t) : Math.round(95 + 85 * t);
                        gd.setStroke(strokePx, withAlpha(blended, alpha));
                    });
                    decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(View v) { }

                        @Override
                        public void onViewDetachedFromWindow(View v) {
                            borderPulse.cancel();
                            v.removeOnAttachStateChangeListener(this);
                        }
                    });
                    borderPulse.start();
                }
            }
        }
        int[] btnIds = {
                DialogInterface.BUTTON_POSITIVE,
                DialogInterface.BUTTON_NEGATIVE,
                DialogInterface.BUTTON_NEUTRAL
        };
        for (int which : btnIds) {
            Button btn = dialog.getButton(which);
            if (btn != null) {
                btn.setTypeface(NexoraTypography.resolveUiTypeface(ctx, btn.getText(), true));
                btn.setMinHeight(Math.max(btn.getMinHeight(), Ui.dp(ctx, 48)));
                if (which == DialogInterface.BUTTON_POSITIVE) {
                    styleDialogPrimaryButton(btn);
                }
                attachPressFeedback(btn);
            }
        }
    }

    private static void styleDialogPrimaryButton(Button btn) {
        Context ctx = btn.getContext();
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(Ui.dp(ctx, 14));
        pill.setColor(ContextCompat.getColor(ctx, R.color.nx_cyan_surface));
        pill.setStroke(Math.max(2, Math.round(Ui.dp(ctx, 1) * 1.2f)),
                ContextCompat.getColor(ctx, R.color.nx_glow_stroke_strong));
        btn.setBackground(pill);
        btn.setTextColor(ContextCompat.getColor(ctx, R.color.nx_primary_cyan));
        btn.setPadding(Ui.dp(ctx, 16), Ui.dp(ctx, 8), Ui.dp(ctx, 16), Ui.dp(ctx, 8));
    }

    /** Applies theme-aware neon pill styling with subtle border glow. */
    public static void styleGlowPill(TextView tv, @ColorRes int fgRes, @ColorRes int bgRes) {
        if (tv == null) return;
        Context ctx = tv.getContext();
        int fg = ContextCompat.getColor(ctx, fgRes);
        int bg = ContextCompat.getColor(ctx, bgRes);
        tv.setTextColor(fg);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(Ui.dp(ctx, 50));
        d.setColor(bg);
        d.setStroke(Math.max(1, Ui.dp(ctx, 1)), withAlpha(fg, 105));
        tv.setBackground(d);
        tv.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 4), Ui.dp(ctx, 10), Ui.dp(ctx, 4));
    }

    private static int blendColors(int c1, int c2, float ratio) {
        float inv = 1f - ratio;
        int a = Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * ratio);
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio);
        return Color.argb(a, r, g, b);
    }

    private static int withAlpha(int color, int alpha) {
        int clamped = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (clamped << 24);
    }
}
