package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;

/**
 * Phase 2.3.2 verification suite covering:
 * - Visible Language buttons on Onboarding, Dashboard, Transactions, and Settings
 * - Persistent 30-language switching without resetting Theme, Projects, or encrypted SMS
 * - CosmicBackgroundView lifecycle, touch pass-through, and Reduced Motion toggle
 * - Script-safe typography (Orbitron / Inter on Latin/ASCII; native system sans-serif for non-Latin)
 * - Dashboard KPI counter accuracy and cosmic Light/Dark palette tokens
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase232UiAndAnimationTest {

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
        LocaleManager.setLanguageAndApply(ctx, LocaleManager.TAG_ENGLISH);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
    }

    @Test
    public void visibleLanguageButtonExistsOnOnboardingAndSwitchesLanguage() {
        MotionHelper.setReducedMotionForTesting(true);
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        assertEquals(View.VISIBLE, act.findViewById(R.id.loginRoot).getVisibility());
        View btnLangLogin = act.findViewById(R.id.btnLangLogin);
        TextView tvLangLogin = act.findViewById(R.id.tvLangLogin);
        assertNotNull("Onboarding Language button must exist", btnLangLogin);
        assertEquals(View.VISIBLE, btnLangLogin.getVisibility());
        assertTrue(btnLangLogin.isClickable());
        assertTrue("Onboarding Language button must preserve >= 48dp touch height",
                btnLangLogin.getMinimumHeight() >= Ui.dp(act, 48));
        assertNotNull(tvLangLogin);
        assertEquals("English", tvLangLogin.getText().toString());

        btnLangLogin.performClick();
        ShadowLooper.shadowMainLooper().idle();

        Dialog dlg = ShadowDialog.getLatestDialog();
        assertNotNull("Clicking Onboarding Language button must open 30-language picker", dlg);
        assertTrue(dlg.isShowing());

        EditText search = findFirstViewOfType(dlg.getWindow().getDecorView(), EditText.class);
        ListView listView = findFirstViewOfType(dlg.getWindow().getDecorView(), ListView.class);
        assertNotNull(search);
        assertNotNull(listView);
        assertEquals(31, listView.getAdapter().getCount());

        search.setText("Spanish");
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(1, listView.getAdapter().getCount());
        View row = listView.getAdapter().getView(0, null, listView);
        listView.performItemClick(row, 0, listView.getAdapter().getItemId(0));
        ShadowLooper.shadowMainLooper().idle();

        assertEquals("es", LocaleManager.getStoredSelection(ctx));
        ctrl.pause().stop().destroy();

        // Relaunch reflects Spanish on Onboarding immediately
        ActivityController<MainActivity> ctrl2 = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act2 = ctrl2.get();
        TextView tvLang2 = act2.findViewById(R.id.tvLangLogin);
        TextView btnAddFirst = act2.findViewById(R.id.btnAddFirst);
        assertEquals("Español", tvLang2.getText().toString());
        assertEquals(act2.getString(R.string.btn_add_project_first), btnAddFirst.getText().toString());
        ctrl2.pause().stop().destroy();
    }

    @Test
    public void visibleLanguageButtonsWorkOnDashboardAndTransactionsWithoutDataLoss() {
        MotionHelper.setReducedMotionForTesting(true);
        ThemeManager.setModeAndApply(ctx, ThemeManager.MODE_DARK);
        Projects.add(ctx, new Project("p1", "Quantum Shop",
                "https://quantum.example.invalid", "RK-PHASE232", 1, "bkash"));
        long now = System.currentTimeMillis();
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 1,250.00 from 01711223344. TrxID PH232AA1", now, 1));

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        // Dashboard header Language button exists, visible, >= 48dp
        View btnLangHome = act.findViewById(R.id.btnLangHome);
        TextView tvLangHome = act.findViewById(R.id.tvLangHome);
        assertNotNull(btnLangHome);
        assertEquals(View.VISIBLE, btnLangHome.getVisibility());
        assertTrue(btnLangHome.getMinimumHeight() >= Ui.dp(act, 48));
        assertEquals("English", tvLangHome.getText().toString());

        // Real SMS KPI metrics reflected cleanly
        assertEquals("1", ((TextView) act.findViewById(R.id.tvToday)).getText().toString());
        assertEquals("1", ((TextView) act.findViewById(R.id.tvUnused)).getText().toString());
        assertEquals("0", ((TextView) act.findViewById(R.id.tvUsed)).getText().toString());

        // Transactions header Language button exists, visible, >= 48dp
        act.findViewById(R.id.nav_sms).performClick();
        ShadowLooper.shadowMainLooper().idle();
        View btnLangSms = act.findViewById(R.id.btnLangSms);
        assertNotNull(btnLangSms);
        assertEquals(View.VISIBLE, btnLangSms.getVisibility());
        assertTrue(btnLangSms.getMinimumHeight() >= Ui.dp(act, 48));

        // Open Language picker directly from Dashboard Language button and switch to Bengali
        act.findViewById(R.id.nav_home).performClick();
        ShadowLooper.shadowMainLooper().idle();
        btnLangHome.performClick();
        ShadowLooper.shadowMainLooper().idle();

        Dialog dlg = ShadowDialog.getLatestDialog();
        assertNotNull(dlg);
        EditText search = findFirstViewOfType(dlg.getWindow().getDecorView(), EditText.class);
        ListView lv = findFirstViewOfType(dlg.getWindow().getDecorView(), ListView.class);
        search.setText("Bengali");
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(1, lv.getAdapter().getCount());
        View row = lv.getAdapter().getView(0, null, lv);
        lv.performItemClick(row, 0, lv.getAdapter().getItemId(0));
        ShadowLooper.shadowMainLooper().idle();

        assertEquals("bn", LocaleManager.getStoredSelection(ctx));
        // Theme, Project, and encrypted SMS remain intact
        assertEquals(ThemeManager.MODE_DARK, ThemeManager.getStoredMode(ctx));
        assertEquals(1, Projects.all(ctx).size());
        assertEquals(1, Store.all(ctx).size());
        ctrl.pause().stop().destroy();

        ActivityController<MainActivity> bnCtrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity bnAct = bnCtrl.get();
        assertEquals("বাংলা", ((TextView) bnAct.findViewById(R.id.tvLangHome)).getText().toString());
        assertEquals("১", ((TextView) bnAct.findViewById(R.id.tvToday)).getText().toString());
        assertEquals(1, Store.all(bnAct).size());
        bnCtrl.pause().stop().destroy();
    }

    @Test
    public void cosmicBackgroundRespectsTouchPassThroughAndReducedMotionToggle() {
        MotionHelper.setReducedMotionForTesting(false);
        boolean prevChoreographerPaused = org.robolectric.shadows.ShadowChoreographer.isPaused();
        try {
            Projects.add(ctx, new Project("p1", "Cosmic Shop",
                    "https://cosmic.example.invalid", "RK-COSMIC-1", 1, "bkash"));

            ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
            ShadowLooper.shadowMainLooper().idle();
            MainActivity act = ctrl.get();

            CosmicBackgroundView bg = act.findViewById(R.id.cosmicBackground);
            assertNotNull("CosmicBackgroundView must be present behind root UI", bg);
            assertFalse("CosmicBackgroundView must never intercept clicks", bg.isClickable());
            assertFalse("CosmicBackgroundView must never steal focus", bg.isFocusable());

            MotionEvent down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 10f, 10f, 0);
            assertFalse("CosmicBackgroundView onTouchEvent must pass touches through", bg.onTouchEvent(down));
            down.recycle();

            org.robolectric.shadows.ShadowChoreographer.setPaused(true);
            bg.onWindowVisibilityChanged(View.VISIBLE);
            assertTrue("CosmicBackgroundView animates when attached and window visible in normal motion mode (scale="
                    + android.animation.ValueAnimator.getDurationScale() + ", attached=" + bg.isAttachedToWindow() + ")",
                    bg.isAnimating());

            // Backgrounding window pauses background animator cleanly
            bg.onWindowVisibilityChanged(View.GONE);
            assertFalse("CosmicBackgroundView pauses when window goes hidden", bg.isAnimating());
            bg.onWindowVisibilityChanged(View.VISIBLE);
            assertTrue("CosmicBackgroundView resumes when window becomes visible", bg.isAnimating());

            // Toggle Reduced Motion in Settings -> stops CosmicBackgroundView animation & persists preference
            act.findViewById(R.id.nav_settings).performClick();
            ShadowLooper.shadowMainLooper().idle();
            SwitchCompat swReduced = act.findViewById(R.id.swReducedMotion);
            assertNotNull(swReduced);
            assertFalse(swReduced.isChecked());

            swReduced.performClick();
            ShadowLooper.shadowMainLooper().idle();
            assertTrue(Prefs.reducedMotion(ctx));
            assertTrue(MotionHelper.isReducedMotion(act));
            assertFalse("CosmicBackgroundView must stop animating under Reduced Motion", bg.isAnimating());

            ctrl.pause().stop().destroy();
            assertFalse("CosmicBackgroundView must clean up animators on detach", bg.isAnimating());
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(prevChoreographerPaused);
        }
    }

    @Test
    public void typographyFallsBackSafelyForNonLatinScriptsAndUsesBundledFontsForLatin() {
        Context enCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("en"));
        Context bnCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("bn"));
        Context arCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("ar"));

        Typeface sysBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
        Typeface sysNormal = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL);

        // Bundled Orbitron & Inter load properly for Latin & ASCII stats
        Typeface enDisplay = NexoraTypography.resolveDisplayTypeface(enCtx, "Good Morning");
        assertNotEquals("Orbitron should load for Latin display titles", sysBold, enDisplay);

        Typeface enUi = NexoraTypography.resolveUiTypeface(enCtx, "Search TrxID or amount", false);
        assertNotEquals("Inter should load for Latin body copy", sysNormal, enUi);

        // Pure ASCII stat stays crisp in Orbitron even inside non-Latin dashboard numbers if ASCII,
        // while Bengali / Arabic script text strictly stays on native system font to prevent tofu/shaping bugs
        Typeface bnDisplay = NexoraTypography.resolveDisplayTypeface(bnCtx, "শুভ সকাল");
        assertEquals(sysBold, bnDisplay);

        Typeface arUi = NexoraTypography.resolveUiTypeface(arCtx, "الإعدادات", false);
        assertEquals(sysNormal, arUi);

        Typeface bnStat = NexoraTypography.resolveStatTypeface(bnCtx, "১২৩");
        assertEquals(sysBold, bnStat);

        assertFalse(NexoraTypography.canRenderCleanly(NexoraTypography.getOrbitron(enCtx, true), "বাংলা"));
        assertFalse(NexoraTypography.canRenderCleanly(NexoraTypography.getInter(enCtx, false), "العربية"));
        assertTrue(NexoraTypography.canRenderCleanly(NexoraTypography.getOrbitron(enCtx, true), "42"));
    }

    @Test
    public void darkAndLightCosmicGlowTokensRemainDistinct() {
        Configuration lightCfg = new Configuration(ctx.getResources().getConfiguration());
        lightCfg.uiMode = (lightCfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_NO;
        Context lightCtx = ctx.createConfigurationContext(lightCfg);

        Configuration darkCfg = new Configuration(ctx.getResources().getConfiguration());
        darkCfg.uiMode = (darkCfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
        Context darkCtx = ctx.createConfigurationContext(darkCfg);

        assertNotEquals(lightCtx.getColor(R.color.nx_cosmic_deep), darkCtx.getColor(R.color.nx_cosmic_deep));
        assertNotEquals(lightCtx.getColor(R.color.nx_electric_cyan), darkCtx.getColor(R.color.nx_electric_cyan));
        assertNotEquals(lightCtx.getColor(R.color.nx_glow_stroke), darkCtx.getColor(R.color.nx_glow_stroke));
        assertNotEquals(lightCtx.getColor(R.color.nx_dialog_glow_stroke), darkCtx.getColor(R.color.nx_dialog_glow_stroke));
    }

    @Test
    public void rtlLanguageButtonAndAnimatedCountersPreserveAccuracy() {
        MotionHelper.setReducedMotionForTesting(true);
        LocaleManager.setLanguageAndApply(ctx, "ar");
        Projects.add(ctx, new Project("p1", "Nebula Pay",
                "https://nebula.example.invalid", "RK-NEBULA", 1, "bkash"));
        long now = System.currentTimeMillis();
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 2,500.00 from 01700001122. TrxID NEBULA77", now, 1));

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        assertEquals(View.LAYOUT_DIRECTION_RTL,
                act.getWindow().getDecorView().getLayoutDirection());
        View btnLangHome = act.findViewById(R.id.btnLangHome);
        assertNotNull(btnLangHome);
        assertEquals(View.VISIBLE, btnLangHome.getVisibility());
        assertEquals("العربية", ((TextView) act.findViewById(R.id.tvLangHome)).getText().toString());

        TextView tvToday = act.findViewById(R.id.tvToday);
        MotionHelper.animateIntCounter(tvToday, 5, act);
        assertEquals(Ui.count(act, 5), tvToday.getText().toString());

        ctrl.pause().stop().destroy();
    }

    private static <T extends View> T findFirstViewOfType(View root, Class<T> clazz) {
        if (clazz.isInstance(root)) return clazz.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                T found = findFirstViewOfType(vg.getChildAt(i), clazz);
                if (found != null) return found;
            }
        }
        return null;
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
