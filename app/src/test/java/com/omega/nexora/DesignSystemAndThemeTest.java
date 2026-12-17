package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.io.File;

/**
 * Verifies Phase 2.3 NexOra Design System, Dark/Light/System theming,
 * reduced-motion guards, non-blocking splash, About dialog, and empty-state visibility.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class DesignSystemAndThemeTest {

    private Context ctx;

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
        ThemeManager.setModeAndApply(ctx, ThemeManager.MODE_SYSTEM);
        LocaleManager.setLanguageAndApply(ctx, LocaleManager.TAG_ENGLISH);
        MotionHelper.setReducedMotionForTesting(null);
    }

    @After
    public void tearDown() {
        MotionHelper.setReducedMotionForTesting(null);
        ThemeManager.setModeAndApply(ctx, ThemeManager.MODE_SYSTEM);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
    }

    @Test
    public void themeManagerSwitchesAndPersistsSystemDarkLight() {
        assertEquals(ThemeManager.MODE_SYSTEM, ThemeManager.getStoredMode(ctx));
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.getDefaultNightMode());

        ThemeManager.setModeAndApply(ctx, ThemeManager.MODE_DARK);
        assertEquals(ThemeManager.MODE_DARK, ThemeManager.getStoredMode(ctx));
        assertEquals(ThemeManager.MODE_DARK, Prefs.themeMode(ctx));
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode());
        assertTrue(ThemeManager.isDarkActive(ctx));

        ThemeManager.setModeAndApply(ctx, ThemeManager.MODE_LIGHT);
        assertEquals(ThemeManager.MODE_LIGHT, ThemeManager.getStoredMode(ctx));
        assertEquals(ThemeManager.MODE_LIGHT, Prefs.themeMode(ctx));
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.getDefaultNightMode());
        assertFalse(ThemeManager.isDarkActive(ctx));

        // Unknown modes normalize to System Default
        ThemeManager.setModeAndApply(ctx, "invalid-mode");
        assertEquals(ThemeManager.MODE_SYSTEM, ThemeManager.getStoredMode(ctx));
    }

    @Test
    public void dayAndNightResourcesDefineDistinctPaletteTokens() {
        Configuration lightCfg = new Configuration(ctx.getResources().getConfiguration());
        lightCfg.uiMode = (lightCfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_NO;
        Context lightCtx = ctx.createConfigurationContext(lightCfg);

        Configuration darkCfg = new Configuration(ctx.getResources().getConfiguration());
        darkCfg.uiMode = (darkCfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
        Context darkCtx = ctx.createConfigurationContext(darkCfg);

        int lightBg = lightCtx.getColor(R.color.nx_canvas_bg);
        int darkBg = darkCtx.getColor(R.color.nx_canvas_bg);
        int lightText = lightCtx.getColor(R.color.nx_text_primary);
        int darkText = darkCtx.getColor(R.color.nx_text_primary);

        assertNotEquals(lightBg, darkBg);
        assertEquals(Color.parseColor("#F2F8FA"), lightBg);
        assertEquals(Color.parseColor("#030A0D"), darkBg);
        assertEquals(Color.parseColor("#06202A"), lightText);
        assertEquals(Color.parseColor("#E9FBFF"), darkText);
    }

    @Test
    public void reducedMotionSkipsAnimationsToFinalRestingState() {
        MotionHelper.setReducedMotionForTesting(true);
        assertTrue(MotionHelper.isReducedMotion(ctx));

        View splash = new View(ctx);
        View emblem = new View(ctx);
        splash.setVisibility(View.VISIBLE);
        MotionHelper.playSplashDismiss(splash, emblem);
        assertEquals(View.GONE, splash.getVisibility());
        assertEquals(0f, splash.getAlpha(), 0.001f);

        View panel = new View(ctx);
        panel.setAlpha(0f);
        panel.setTranslationY(40f);
        MotionHelper.animatePageReveal(panel);
        assertEquals(1f, panel.getAlpha(), 0.001f);
        assertEquals(0f, panel.getTranslationY(), 0.001f);

        View row = new View(ctx);
        row.setAlpha(0f);
        row.setTranslationY(20f);
        MotionHelper.animateRowEntrance(row, 2);
        assertEquals(1f, row.getAlpha(), 0.001f);
        assertEquals(0f, row.getTranslationY(), 0.001f);

        View logo = new View(ctx);
        logo.setScaleX(0.5f);
        logo.setScaleY(0.5f);
        MotionHelper.animateEmblemPop(logo);
        assertEquals(1f, logo.getScaleX(), 0.001f);
        assertEquals(1f, logo.getScaleY(), 0.001f);

        View dot = new View(ctx);
        ObjectAnimator beacon = MotionHelper.startBeaconPulse(dot);
        assertNull(beacon);
        assertEquals(1f, dot.getAlpha(), 0.001f);
    }

    @Test
    public void splashIsNonBlockingAndSettingsThemeAndAboutDialogsWork() {
        Projects.add(ctx, new Project("p1", "Demo Shop",
                "https://demo-theme.example.invalid", "RK-THEME-1", 1, "bkash"));

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        View splashOverlay = act.findViewById(R.id.splashOverlay);
        assertNotNull(splashOverlay);
        assertFalse("Splash must never block touch events", splashOverlay.isClickable());
        assertFalse("Splash must never steal focus", splashOverlay.isFocusable());

        // Navigate directly to Settings tab while animations settle
        act.findViewById(R.id.nav_settings).performClick();
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(View.VISIBLE, act.findViewById(R.id.pageSettings).getVisibility());

        TextView tvThemeValue = act.findViewById(R.id.tvThemeValue);
        assertEquals(act.getString(R.string.theme_system), tvThemeValue.getText().toString());

        // Open Theme chooser dialog and select Dark mode (index 1)
        act.findViewById(R.id.rowTheme).performClick();
        ShadowLooper.shadowMainLooper().idle();
        AlertDialog themeDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(themeDlg);
        ListView lv = themeDlg.getListView();
        assertEquals(3, lv.getCount());
        lv.performItemClick(lv.getChildAt(1), 1, lv.getItemIdAtPosition(1));
        ShadowLooper.shadowMainLooper().idle();

        assertEquals(ThemeManager.MODE_DARK, ThemeManager.getStoredMode(ctx));
        assertEquals(act.getString(R.string.toast_theme_updated),
                ShadowToast.getTextOfLatestToast());

        ctrl.pause().stop().destroy();
    }

    @Test
    public void aboutDialogAndEmptyTransactionsStateBehaveCorrectly() {
        MotionHelper.setReducedMotionForTesting(true);
        Projects.add(ctx, new Project("p1", "Empty Inbox Shop",
                "https://empty-shop.example.invalid", "RK-EMPTY-1", 1, "bkash"));

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        // 1. Transactions page starts empty -> emptyStateContainer + tvEmpty visible
        act.findViewById(R.id.nav_sms).performClick();
        ShadowLooper.shadowMainLooper().idle();
        View emptyContainer = act.findViewById(R.id.emptyStateContainer);
        TextView tvEmpty = act.findViewById(R.id.tvEmpty);
        assertEquals(View.VISIBLE, emptyContainer.getVisibility());
        assertEquals(View.VISIBLE, tvEmpty.getVisibility());

        // 2. Open About card dialog in Settings
        act.findViewById(R.id.nav_settings).performClick();
        ShadowLooper.shadowMainLooper().idle();
        act.findViewById(R.id.rowAbout).performClick();
        ShadowLooper.shadowMainLooper().idle();
        AlertDialog aboutDlg = (AlertDialog) ShadowAlertDialog.getLatestDialog();
        assertNotNull(aboutDlg);
        assertTrue(aboutDlg.isShowing());
        aboutDlg.dismiss();
        ctrl.pause().stop().destroy();

        // 3. Ingest a payment SMS -> emptyStateContainer hides
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 500.00 from 01712345678. TrxID DS9988AA", 1700000090000L, 1));
        ActivityController<MainActivity> ctrl2 = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act2 = ctrl2.get();
        act2.findViewById(R.id.nav_sms).performClick();
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(View.GONE, act2.findViewById(R.id.emptyStateContainer).getVisibility());
        assertEquals(View.GONE, act2.findViewById(R.id.tvEmpty).getVisibility());
        ctrl2.pause().stop().destroy();
    }

    @Test
    public void startupAnimationLasts4SecondsThenShowsFooterAndShutdownHidesFooterBefore4sExit() {
        assertEquals(4000L, MotionHelper.DURATION_STARTUP_DELAY_MS);
        assertEquals(4000L, MotionHelper.DURATION_SHUTDOWN_DELAY_MS);
        MotionHelper.setReducedMotionForTesting(false);
        boolean prevChoreographerPaused = org.robolectric.shadows.ShadowChoreographer.isPaused();
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);

        try {
            Projects.add(ctx, new Project("p1", "Wave Shop",
                    "https://wave-shop.example.invalid", "RK-WAVE-1", 1, "bkash"));

            ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).create().start().resume();
            MainActivity act = ctrl.get();

            View splashOverlay = act.findViewById(R.id.splashOverlay);
            View footerContainer = act.findViewById(R.id.footerContainer);
            View footerSvgView = act.findViewById(R.id.footerSvgView);
            View shutdownOverlay = act.findViewById(R.id.shutdownOverlay);
            assertNotNull(footerSvgView);

            // During the 4-second startup animation: splash is visible, footer.svg is hidden
            long t0 = android.os.SystemClock.uptimeMillis();
            assertEquals("t0=" + t0 + " splash initial", View.VISIBLE, splashOverlay.getVisibility());
            assertEquals("t0=" + t0 + " footer initial", View.GONE, footerContainer.getVisibility());
            assertEquals("t0=" + t0 + " shutdown initial", View.GONE, shutdownOverlay.getVisibility());

            // Mid-startup (at +2000ms, before 4s completes): splash still active, footer still hidden
            ShadowLooper.idleMainLooper(2000L, java.util.concurrent.TimeUnit.MILLISECONDS);
            long t1 = android.os.SystemClock.uptimeMillis();
            assertEquals("t0=" + t0 + " t1=" + t1 + " splash mid-startup", View.VISIBLE, splashOverlay.getVisibility());
            assertEquals("t0=" + t0 + " t1=" + t1 + " footer mid-startup", View.GONE, footerContainer.getVisibility());

            // Advance past full 4s startup delay + fade: splash hides and footer.svg is shown
            ShadowLooper.idleMainLooper(2500L, java.util.concurrent.TimeUnit.MILLISECONDS);
            long t2 = android.os.SystemClock.uptimeMillis();
            assertEquals("t0=" + t0 + " t1=" + t1 + " t2=" + t2
                    + " alpha=" + splashOverlay.getAlpha()
                    + " footer=" + footerContainer.getVisibility(),
                    View.GONE, splashOverlay.getVisibility());
            assertEquals("t2=" + t2 + " footer post-startup", View.VISIBLE, footerContainer.getVisibility());

            // Persistent footer stays visible across Home, Transactions, and Settings tabs
            act.findViewById(R.id.nav_sms).performClick();
            ShadowLooper.shadowMainLooper().idle();
            assertEquals(View.VISIBLE, footerContainer.getVisibility());

            act.findViewById(R.id.nav_settings).performClick();
            ShadowLooper.shadowMainLooper().idle();
            assertEquals(View.VISIBLE, footerContainer.getVisibility());

            // Trigger shutdown from Settings Exit button -> footer hides BEFORE 4s shutdown animation plays
            act.findViewById(R.id.btnShutdown).performClick();
            ShadowLooper.idleMainLooper(220L, java.util.concurrent.TimeUnit.MILLISECONDS);
            long t3 = android.os.SystemClock.uptimeMillis();
            assertEquals("t3=" + t3 + " footer pre-shutdown", View.GONE, footerContainer.getVisibility());
            assertEquals("t3=" + t3 + " shutdown overlay", View.VISIBLE, shutdownOverlay.getVisibility());
            assertFalse("Activity should remain open during 4-second shutdown animation", act.isFinishing());

            // Mid-shutdown (at +2000ms into 4s shutdown animation): still animating, not finished yet
            ShadowLooper.idleMainLooper(2000L, java.util.concurrent.TimeUnit.MILLISECONDS);
            assertFalse("t=" + android.os.SystemClock.uptimeMillis() + " mid-shutdown", act.isFinishing());

            // After full 4-second shutdown animation completes: activity finishes cleanly
            ShadowLooper.idleMainLooper(2200L, java.util.concurrent.TimeUnit.MILLISECONDS);
            assertTrue("t=" + android.os.SystemClock.uptimeMillis() + " post-shutdown", act.isFinishing());

            ctrl.pause().stop().destroy();
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(prevChoreographerPaused);
        }
    }

    @Test
    public void loginScreenShowsFooterSvgRightAfterStartupAndBackTriggersShutdown() {
        MotionHelper.setReducedMotionForTesting(true);
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        // Reduced motion skips straight past 4s startup and shows footer.svg on Login screen
        assertEquals(View.VISIBLE, act.findViewById(R.id.loginRoot).getVisibility());
        assertEquals(View.GONE, act.findViewById(R.id.splashOverlay).getVisibility());
        assertEquals(View.VISIBLE, act.findViewById(R.id.footerContainer).getVisibility());

        // Hardware back on Login initiates shutdown -> hides footer & finishes cleanly
        act.getOnBackPressedDispatcher().onBackPressed();
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(View.GONE, act.findViewById(R.id.footerContainer).getVisibility());
        assertTrue(act.isFinishing());

        ctrl.pause().stop().destroy();
    }

    private static void deleteAllFiles(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) deleteAllFiles(f);
                f.delete();
            }
        }
    }
}
