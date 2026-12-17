package com.omega.nexora;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Manages Dark, Light, and System theme modes using AppCompat DayNight
 * and keeps system bar icons legible against canvas surfaces.
 */
public final class ThemeManager {

    public static final String MODE_SYSTEM = "system";
    public static final String MODE_DARK = "dark";
    public static final String MODE_LIGHT = "light";

    private ThemeManager() {}

    public static String getStoredMode(Context ctx) {
        String stored = Prefs.themeMode(ctx);
        if (MODE_DARK.equals(stored) || MODE_LIGHT.equals(stored) || MODE_SYSTEM.equals(stored)) {
            return stored;
        }
        return MODE_SYSTEM;
    }

    public static void apply(Context ctx) {
        applyMode(getStoredMode(ctx));
    }

    public static void setModeAndApply(Context ctx, String mode) {
        String normalized = MODE_DARK.equals(mode) || MODE_LIGHT.equals(mode) ? mode : MODE_SYSTEM;
        Prefs.setThemeMode(ctx, normalized);
        applyMode(normalized);
    }

    public static void applyMode(String mode) {
        int nightMode;
        if (MODE_DARK.equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_YES;
        } else if (MODE_LIGHT.equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_NO;
        } else {
            nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        if (AppCompatDelegate.getDefaultNightMode() != nightMode) {
            AppCompatDelegate.setDefaultNightMode(nightMode);
        }
    }

    public static boolean isDarkActive(Context ctx) {
        String mode = getStoredMode(ctx);
        if (MODE_DARK.equals(mode)) return true;
        if (MODE_LIGHT.equals(mode)) return false;
        int uiMode = ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return uiMode == Configuration.UI_MODE_NIGHT_YES;
    }

    public static String label(Context ctx, String mode) {
        if (MODE_DARK.equals(mode)) return ctx.getString(R.string.theme_dark);
        if (MODE_LIGHT.equals(mode)) return ctx.getString(R.string.theme_light);
        return ctx.getString(R.string.theme_system);
    }

    public static void configureSystemBars(Activity activity) {
        if (activity == null || activity.getWindow() == null) return;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(
                activity.getWindow(), activity.getWindow().getDecorView());
        if (controller != null) {
            boolean lightSurface = !isDarkActive(activity);
            controller.setAppearanceLightStatusBars(lightSurface);
            controller.setAppearanceLightNavigationBars(lightSurface);
        }
    }
}
