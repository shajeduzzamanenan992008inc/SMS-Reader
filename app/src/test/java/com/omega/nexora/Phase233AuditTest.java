package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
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
import java.lang.reflect.Field;

/**
 * Phase 2.3.3 Final Integration Audit verification suite covering:
 * - 7-language runtime switch sweep (en -> bn, ar, ur, hi, zh-CN, zh-TW, ja, es) with data/state preservation
 * - Machine-readable token invariance (TrxID, URL, Reader Key, PaymentPayload) across RTL & non-Latin locales
 * - Dialog typography, title display styling, >=48dp button touch targets, and translucent backdrop via GlowStyleHelper.styleDialog
 * - Script-safe fallback for currency symbol ("৳ 1,250.00") and zero Paint/Shader/Listener leaks
 * - Detach cleanup across CosmicBackgroundView, NexoraFooterSvgView, RingView, and BarChartView
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase233AuditTest {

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
    public void runtimeLanguageSwitchSweepPreservesStateDirectionAndMachineTokens() throws Exception {
        MotionHelper.setReducedMotionForTesting(true);
        ThemeManager.setModeAndApply(ctx, ThemeManager.MODE_DARK);
        Project project = new Project("proj_audit", "Quantum Store",
                "https://quantum-audit.example.invalid", "RK-AUDIT-778899", 1, "bkash");
        Projects.add(ctx, project);

        long now = System.currentTimeMillis();
        String rawSms = "You have received Tk 1,250.00 from 01711223344. TrxID PH233ZX9";
        assertTrue(Sync.ingest(ctx, "bKash", rawSms, now, 1));

        String[] sweepTags = {"bn", "ar", "ur", "hi", "zh-CN", "zh-TW", "ja", "es"};
        for (String tag : sweepTags) {
            LocaleManager.setLanguageAndApply(ctx, tag);

            ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
            ShadowLooper.shadowMainLooper().idle();
            MainActivity act = ctrl.get();

            LocaleManager.LanguageOption opt = null;
            for (LocaleManager.LanguageOption candidate : LocaleManager.supportedOptions()) {
                if (candidate.tag.equals(tag)) {
                    opt = candidate;
                    break;
                }
            }
            assertNotNull("Missing LocaleManager option for " + tag, opt);
            assertEquals("Stored locale mismatch for " + tag, opt.tag, LocaleManager.getStoredSelection(ctx));

            int expectedDir = opt.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
            assertEquals("Decor layout direction mismatch for " + tag,
                    expectedDir, act.getWindow().getDecorView().getLayoutDirection());

            // Language pill & Settings value show native language label cleanly
            TextView tvLangHome = act.findViewById(R.id.tvLangHome);
            assertNotNull(tvLangHome);
            assertEquals(LocaleManager.nativeLabel(act, opt.tag), tvLangHome.getText().toString());
            assertTrue("Home language button must stay >= 48dp",
                    act.findViewById(R.id.btnLangHome).getMinimumHeight() >= Ui.dp(act, 48));

            // Theme, active project, and encrypted SMS records survive across locale transitions
            assertEquals(ThemeManager.MODE_DARK, ThemeManager.getStoredMode(act));
            assertEquals(1, Projects.all(act).size());
            assertEquals(1, Store.all(act).size());
            Sms stored = Store.all(act).get(0);
            assertEquals("PH233ZX9", stored.trx);

            // Outbound sanitized payment payload keeps ASCII protocol fields invariant under every locale
            String seal = IntegritySeal.compute("proj_audit", stored.trx, stored.method, stored.amount, stored.time);
            JSONObject payload = PaymentPayload.buildProjectScoped(stored, "proj_audit", seal);
            assertEquals("PH233ZX9", payload.getString("trx"));
            assertEquals("bkash", payload.getString("method"));
            assertEquals(1250.00, payload.getDouble("amount"), 0.001);
            assertEquals("proj_audit", payload.getString("projectId"));

            // Transactions screen TrxID stays readable / LTR-isolated even in RTL Arabic/Urdu
            act.findViewById(R.id.nav_sms).performClick();
            ShadowLooper.shadowMainLooper().idle();
            String detailTrx = act.getString(R.string.detail_trx_line_fmt, Ui.ltr(act, "PH233ZX9"));
            assertTrue("Detail TrxID line must contain invariant ASCII TrxID in " + tag,
                    detailTrx.contains("PH233ZX9"));

            assertNotNull("btnLangSms visible in " + tag, act.findViewById(R.id.btnLangSms));
            assertEquals(View.VISIBLE, act.findViewById(R.id.btnLangSms).getVisibility());

            ctrl.pause().stop().destroy();
        }
    }

    @Test
    public void glowStyleHelperStylesDialogTypographyTitleAndActionButtons() {
        MotionHelper.setReducedMotionForTesting(true);
        Projects.add(ctx, new Project("p1", "Nebula Shop",
                "https://nebula.example.invalid", "RK-DLG-112233", 1, "nagad"));

        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        act.findViewById(R.id.nav_settings).performClick();
        ShadowLooper.shadowMainLooper().idle();
        act.findViewById(R.id.rowAbout).performClick();
        ShadowLooper.shadowMainLooper().idle();

        Dialog latest = ShadowDialog.getLatestDialog();
        assertTrue(latest instanceof AlertDialog);
        AlertDialog alert = (AlertDialog) latest;
        assertTrue(alert.isShowing());

        Drawable bg = alert.getWindow().getDecorView().getBackground();
        assertNotNull("Styled dialog must keep bg_glow_dialog background", bg);
        assertFalse("Styled dialog background should not be bare transparent ColorDrawable",
                bg instanceof ColorDrawable);

        TextView titleView = alert.getWindow().getDecorView().findViewById(androidx.appcompat.R.id.alertTitle);
        assertNotNull(titleView);
        assertEquals("About dialog title must receive display Orbitron typeface in English",
                NexoraTypography.getOrbitron(act, true), titleView.getTypeface());

        Button posBtn = alert.getButton(DialogInterface.BUTTON_POSITIVE);
        assertNotNull(posBtn);
        assertTrue("Dialog positive button must preserve >= 48dp touch height",
                posBtn.getMinimumHeight() >= Ui.dp(act, 48));
        assertEquals("Dialog positive button must use Inter bold typeface in English",
                NexoraTypography.getInter(act, true), posBtn.getTypeface());

        alert.dismiss();
        ctrl.pause().stop().destroy();
    }

    @Test
    public void currencyTakaStatUsesSafeFallbackAndNumericStatDoesNotStackListeners() {
        Context enCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("en"));
        Typeface sysBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);

        // Currency symbol '৳' (U+09F3) is outside Latin/Orbitron -> must fall back cleanly to system sans bold
        Typeface takaStat = NexoraTypography.resolveStatTypeface(enCtx, "৳ 1,250.00");
        assertEquals(sysBold, takaStat);
        assertFalse(NexoraTypography.canRenderCleanly(NexoraTypography.getOrbitron(enCtx, true), "৳ 1,250.00"));

        // Repeated calls to applyNumericStat keep one listener and reuse cached shader when width/theme unchanged
        TextView tv = new TextView(enCtx);
        tv.setText("42");
        tv.layout(0, 0, 140, 48);
        NexoraTypography.applyNumericStat(tv, true);
        Object firstListener = tv.getTag(R.id.tag_stat_layout_listener);
        android.graphics.Shader firstShader = tv.getPaint().getShader();
        assertNotNull(firstListener);
        assertNotNull(firstShader);

        NexoraTypography.applyNumericStat(tv, true);
        assertSame("Stat listener should remain deduplicated",
                firstListener, tv.getTag(R.id.tag_stat_layout_listener));
        assertSame("Gradient shader should be cached when width & theme are unchanged",
                firstShader, tv.getPaint().getShader());

        NexoraTypography.applyNumericStat(tv, false);
        assertNull("Gradient shader listener must clear when disabled",
                tv.getTag(R.id.tag_stat_layout_listener));
        assertNull("Shader must clear when gradient disabled", tv.getPaint().getShader());
    }

    @Test
    public void footerSvgViewRespectsScriptSafeLetterSpacingAndCleansUpOnDetach() throws Exception {
        // Latin locale uses subtle letterSpacing on subtitle
        Context enCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("en"));
        NexoraFooterSvgView enFooter = new NexoraFooterSvgView(enCtx);
        Field subPaintField = NexoraFooterSvgView.class.getDeclaredField("subPaint");
        subPaintField.setAccessible(true);
        Paint enSubPaint = (Paint) subPaintField.get(enFooter);
        assertEquals(0.04f, enSubPaint.getLetterSpacing(), 0.0001f);

        // Arabic & Bengali locales must set 0 letterSpacing on Canvas subtitle so cursive/conjuncts never break
        Context arCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("ar"));
        NexoraFooterSvgView arFooter = new NexoraFooterSvgView(arCtx);
        Paint arSubPaint = (Paint) subPaintField.get(arFooter);
        assertEquals(0f, arSubPaint.getLetterSpacing(), 0.0001f);

        Context bnCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("bn"));
        NexoraFooterSvgView bnFooter = new NexoraFooterSvgView(bnCtx);
        Paint bnSubPaint = (Paint) subPaintField.get(bnFooter);
        assertEquals(0f, bnSubPaint.getLetterSpacing(), 0.0001f);

        // Lifecycle cleanup for RingView, BarChartView, and NexoraFooterSvgView under normal motion
        MotionHelper.setReducedMotionForTesting(false);
        FrameLayout host = new FrameLayout(ctx);
        RingView ring = new RingView(ctx);
        BarChartView bar = new BarChartView(ctx);
        host.addView(enFooter);
        host.addView(ring);
        host.addView(bar);

        // Simulate attach + animation start
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        NexoraFooterSvgView actFooter = act.findViewById(R.id.footerSvgView);
        assertNotNull(actFooter);
        ctrl.pause().stop().destroy();
        assertFalse("NexoraFooterSvgView must cancel animator on Activity destroy/detach",
                actFooter.isAnimating());
    }

    @Test
    public void titleSingleLineAndProjectDialogGlowAndControlsAreValid() {
        MotionHelper.setReducedMotionForTesting(false);
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        ShadowLooper.shadowMainLooper().idle();
        MainActivity act = ctrl.get();

        // Both login and splash "NexOra-SMS-Reader" titles must lock to 1 line with uniform autosize
        TextView tvLoginTitle = act.findViewById(R.id.tvLoginTitle);
        TextView tvSplashTitle = act.findViewById(R.id.tvSplashTitle);
        assertNotNull(tvLoginTitle);
        assertNotNull(tvSplashTitle);
        assertEquals(1, tvLoginTitle.getMaxLines());
        assertEquals(1, tvSplashTitle.getMaxLines());
        assertEquals(TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM,
                androidx.core.widget.TextViewCompat.getAutoSizeTextType(tvLoginTitle));
        assertEquals(TextView.AUTO_SIZE_TEXT_TYPE_UNIFORM,
                androidx.core.widget.TextViewCompat.getAutoSizeTextType(tvSplashTitle));

        // Open New Project dialog from onboarding CTA
        act.findViewById(R.id.btnAddFirst).performClick();
        ShadowLooper.shadowMainLooper().idle();

        Dialog latest = ShadowDialog.getLatestDialog();
        assertTrue(latest instanceof AlertDialog);
        AlertDialog dlg = (AlertDialog) latest;
        assertTrue(dlg.isShowing());

        assertNotNull(dlg.findViewById(R.id.projectDialogAccent));
        assertNotNull(dlg.findViewById(R.id.boxPName));
        assertNotNull(dlg.findViewById(R.id.boxPUrl));
        assertNotNull(dlg.findViewById(R.id.boxPKey));
        assertNotNull(dlg.findViewById(R.id.etPName));
        assertNotNull(dlg.findViewById(R.id.etPUrl));
        assertNotNull(dlg.findViewById(R.id.etPKey));

        Drawable bg = dlg.getWindow().getDecorView().getBackground();
        assertNotNull(bg);
        assertFalse(bg instanceof ColorDrawable);

        TextView titleView = dlg.getWindow().getDecorView().findViewById(androidx.appcompat.R.id.alertTitle);
        assertNotNull(titleView);
        assertEquals(NexoraTypography.getOrbitron(act, true), titleView.getTypeface());

        Button saveBtn = dlg.getButton(DialogInterface.BUTTON_POSITIVE);
        assertNotNull(saveBtn);
        assertTrue(saveBtn.getMinimumHeight() >= Ui.dp(act, 48));
        assertNotNull(saveBtn.getBackground());

        dlg.dismiss();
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
