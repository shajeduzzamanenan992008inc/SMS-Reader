package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Phase 16 regression tests:
 * - Official NexOra-SMS-Reader brand identity & Founder attribution across all 30 locales
 * - Zero obsolete legacy brand tokens or misleading placeholder examples in string resources
 * - Canonical Project Add copy with strictly 3 EditText inputs + labels & helpers
 * - Script-safe typography across Latin, Bengali conjuncts, Arabic RTL, mixed script,
 *   EditText dynamic input, RecyclerView row recycling, and BrandFooterView
 * - Fail-closed BackendAuthorization contract remains untouched
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class Phase16BrandTypographyTest {

    private Context ctx;

    @Before
    public void setUp() {
        ctx = ApplicationProvider.getApplicationContext();
        ctx.setTheme(R.style.Theme_NexOra);
        Prefs.setLanguageTag(ctx, LocaleManager.TAG_ENGLISH);
        Prefs.setReducedMotion(ctx, false);
        ThemeManager.setModeAndApply(ctx, ThemeManager.MODE_DARK);
    }

    @Test
    public void officialIdentityAndVersionConsistentAcrossAll30Locales() {
        assertEquals("com.omega.nexora", ctx.getPackageName());
        assertEquals("NexOra-SMS-Reader", ctx.getString(R.string.app_name));
        String credit = Brand.text(ctx);
        assertNotNull(credit);
        assertTrue(credit.contains("Shajeduzzaman Enan"));

        for (String tag : LocaleManager.implementedLanguageTags()) {
            Context locCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale(tag));
            assertEquals("NexOra-SMS-Reader", locCtx.getString(R.string.app_name));
            String about = locCtx.getString(R.string.about_text);
            assertTrue("Missing v1.2 in about_text for " + tag, about.contains("v1.2"));
            assertTrue("Missing founder attribution in about_text for " + tag,
                    about.contains("Shajeduzzaman Enan"));
            assertFalse("Stale v1.1 in about_text for " + tag, about.contains("v1.1"));
        }
    }

    @Test
    public void noLegacyTokensOrOldExamplesAcrossAll30Locales() {
        // Construct forbidden legacy checks dynamically so the test file itself contains zero legacy literals.
        String legacyPrefix = new String(new char[]{'r', 'h'});
        String legacyDev = new String(new char[]{'i', 'a', 's', 'a', 'n'});
        Pattern legacyPrefixToken = Pattern.compile("\\b" + legacyPrefix + "\\b|" + legacyPrefix + "-", Pattern.CASE_INSENSITIVE);
        Pattern legacyDevToken = Pattern.compile(legacyDev, Pattern.CASE_INSENSITIVE);

        int[] checkedKeys = {
                R.string.label_project_name,
                R.string.hint_project_name,
                R.string.helper_project_name,
                R.string.label_db_url,
                R.string.hint_db_url,
                R.string.helper_db_url,
                R.string.label_reader_key,
                R.string.hint_reader_key,
                R.string.helper_reader_key,
                R.string.about_text,
                R.string.login_subtitle,
                R.string.splash_tagline,
                R.string.footer_svg_subtitle,
        };

        for (String tag : LocaleManager.implementedLanguageTags()) {
            Context locCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale(tag));
            for (int key : checkedKeys) {
                String value = locCtx.getString(key);
                assertFalse("Legacy prefix leaked in locale " + tag + ": " + value,
                        legacyPrefixToken.matcher(value).find());
                assertFalse("Legacy alias leaked in locale " + tag + ": " + value,
                        legacyDevToken.matcher(value).find());
                assertFalse("Old sample shop leaked in locale " + tag + ": " + value,
                        value.contains("My Shop"));
                assertFalse("Old sample URL leaked in locale " + tag + ": " + value,
                        value.contains("xxxx.firebaseio.com"));
            }
        }
    }

    @Test
    public void projectAddDialogHasCanonicalEnglishCopyAndStrictlyThreeInputs() {
        Context enCtx = LocaleManager.applyLocaleToContext(ctx, Locale.ENGLISH);
        enCtx.setTheme(R.style.Theme_NexOra);
        assertEquals("Project Name", enCtx.getString(R.string.label_project_name));
        assertEquals("Enter your project name", enCtx.getString(R.string.hint_project_name));
        assertEquals("Use a name to identify this project.", enCtx.getString(R.string.helper_project_name));
        assertEquals("Database URL", enCtx.getString(R.string.label_db_url));
        assertEquals("Enter your Firebase Database URL", enCtx.getString(R.string.hint_db_url));
        assertEquals("Paste the database URL provided for your project.", enCtx.getString(R.string.helper_db_url));
        assertEquals("Reader Key", enCtx.getString(R.string.label_reader_key));
        assertEquals("Enter your Reader Key", enCtx.getString(R.string.hint_reader_key));
        assertEquals("Paste the Reader Key issued for this project.", enCtx.getString(R.string.helper_reader_key));

        View root = LayoutInflater.from(enCtx).inflate(R.layout.dialog_project, null, false);
        List<EditText> edits = new ArrayList<>();
        collectEditTexts(root, edits);
        assertEquals("dialog_project.xml must contain strictly 3 EditText controls", 3, edits.size());

        assertNotNull(root.findViewById(R.id.tvLabelPName));
        assertNotNull(root.findViewById(R.id.tvHelperPName));
        assertNotNull(root.findViewById(R.id.tvLabelPUrl));
        assertNotNull(root.findViewById(R.id.tvHelperPUrl));
        assertNotNull(root.findViewById(R.id.tvLabelPKey));
        assertNotNull(root.findViewById(R.id.tvHelperPKey));

        // URL and Key inputs must always remain LTR even inside an RTL Activity window
        Prefs.setLanguageTag(ctx, "ar");
        org.robolectric.android.controller.ActivityController<MainActivity> ctrl =
                org.robolectric.Robolectric.buildActivity(MainActivity.class).setup();
        try {
            MainActivity act = ctrl.get();
            act.findViewById(R.id.nav_settings).performClick();
            act.findViewById(R.id.btnAddProject).performClick();
            org.robolectric.shadows.ShadowLooper.shadowMainLooper().idle();
            android.app.Dialog dlg = org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertNotNull(dlg);
            assertEquals(View.TEXT_DIRECTION_LTR, dlg.findViewById(R.id.etPUrl).getTextDirection());
            assertEquals(View.TEXT_DIRECTION_LTR, dlg.findViewById(R.id.etPKey).getTextDirection());
            dlg.dismiss();
        } finally {
            ctrl.pause().stop().destroy();
            Prefs.setLanguageTag(ctx, LocaleManager.TAG_ENGLISH);
        }
    }

    @Test
    public void sectionHeadersAndNonLatinScriptsUseZeroSpacingAndNoForcedAllCaps() {
        for (String tag : Arrays.asList("bn", "ar", "ur", "fa", "ps", "hi", "ta", "th", "zh-CN", "ja", "ko")) {
            Prefs.setLanguageTag(ctx, tag);
            Context locCtx = LocaleManager.wrap(ctx);
            locCtx.setTheme(R.style.Theme_NexOra);
            View settings = LayoutInflater.from(locCtx).inflate(R.layout.page_settings, null, false);
            NexoraTypography.applyToTree(settings);

            List<TextView> tvs = new ArrayList<>();
            collectTextViews(settings, tvs);
            assertFalse(tvs.isEmpty());
            for (TextView tv : tvs) {
                assertEquals("Non-Latin letterSpacing must be 0 in " + tag + " for " + tv.getText(),
                        0f, tv.getLetterSpacing(), 0.0001f);
                assertEquals("textScaleX must remain 1f in " + tag,
                        1f, tv.getTextScaleX(), 0.0001f);
                assertFalse("allCaps must be false in " + tag + " for " + tv.getText(),
                        tv.isAllCaps());
            }
        }
    }

    @Test
    public void editTextDynamicScriptFallbackAndMixedTextSafety() {
        Prefs.setLanguageTag(ctx, LocaleManager.TAG_ENGLISH);
        Context enCtx = LocaleManager.wrap(ctx);
        enCtx.setTheme(R.style.Theme_NexOra);

        View root = LayoutInflater.from(enCtx).inflate(R.layout.dialog_project, null, false);
        View boxName = root.findViewById(R.id.boxPName);
        EditText etName = root.findViewById(R.id.etPName);
        TextView tvHintName = root.findViewById(R.id.tvHintPName);

        etName.setLetterSpacing(0.12f);
        etName.setTextScaleX(1.25f);
        etName.setText("প্রজেক্ট Alpha"); // Mixed Bengali + Latin inside Latin locale
        NexoraTypography.applyToTree(root);

        assertEquals(0f, etName.getLetterSpacing(), 0.0001f);
        assertEquals(1f, etName.getTextScaleX(), 0.0001f);
        assertFalse(NexoraTypography.canRenderCleanly(NexoraTypography.getInter(enCtx, false), etName.getText()));

        // Attach FuturisticFieldEffect and confirm non-Latin text stays zero-spaced and scale-safe
        FuturisticFieldEffect.Controller ctrl =
                FuturisticFieldEffect.attach(boxName, etName, tvHintName, 0, false);
        try {
            etName.setText("مشروع نيكسورا");
            assertEquals(0f, etName.getLetterSpacing(), 0.0001f);
            assertEquals(1f, etName.getTextScaleX(), 0.0001f);
            assertEquals(View.VISIBLE, tvHintName.getVisibility());
        } finally {
            ctrl.cancel();
        }
    }

    @Test
    public void recyclerRowRecyclingResetsSpacingAndTextScale() {
        Prefs.setLanguageTag(ctx, LocaleManager.TAG_BENGALI);
        Context bnCtx = LocaleManager.wrap(ctx);
        bnCtx.setTheme(R.style.Theme_NexOra);

        SmsAdapter adapter = new SmsAdapter(s -> {});
        Sms sms = new Sms("id1", "bKash", "body", 1700000000000L, "bkash",
                "TRX123456", 500.0, "01700000000", 1,
                Sms.OwnershipState.ASSIGNED, "p1", Sms.SYNC_PENDING, 1);
        adapter.submit(Arrays.asList(sms));

        FrameLayout parent = new FrameLayout(bnCtx);
        SmsAdapter.VH vh = adapter.onCreateViewHolder(parent, 0);
        // Simulate stale recycled view properties
        vh.methodName.setLetterSpacing(0.1f);
        vh.methodName.setTextScaleX(1.3f);
        vh.proj.setLetterSpacing(0.1f);
        vh.proj.setTextScaleX(1.2f);
        vh.state.setLetterSpacing(0.08f);
        vh.state.setTextScaleX(1.15f);

        adapter.onBindViewHolder(vh, 0);

        assertEquals(0f, vh.methodName.getLetterSpacing(), 0.0001f);
        assertEquals(1f, vh.methodName.getTextScaleX(), 0.0001f);
        assertEquals(0f, vh.proj.getLetterSpacing(), 0.0001f);
        assertEquals(1f, vh.proj.getTextScaleX(), 0.0001f);
        assertEquals(0f, vh.state.getLetterSpacing(), 0.0001f);
        assertEquals(1f, vh.state.getTextScaleX(), 0.0001f);
    }

    @Test
    public void brandFooterViewDrawsCleanlyInDarkAndLightModes() {
        for (String mode : new String[]{ThemeManager.MODE_DARK, ThemeManager.MODE_LIGHT}) {
            ThemeManager.setModeAndApply(ctx, mode);
            BrandFooterView view = new BrandFooterView(ctx);
            view.measure(
                    View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 480, 100);
            Bitmap bmp = Bitmap.createBitmap(480, 100, Bitmap.Config.ARGB_8888);
            view.draw(new Canvas(bmp));
            assertTrue("BrandFooterView must remain intact in " + mode, view.isIntact());
            bmp.recycle();
        }
    }

    @Test
    public void backendAuthorizationRemainsFailClosed() {
        Project unauth = new Project("p_local", "Demo Project",
                "https://demo-example.firebaseio.com", "NX-DEMO-0001", 0, "");
        BackendAuthorization.AuthStatus status = BackendAuthorization.evaluate(unauth);
        assertFalse("Unauthenticated project must fail closed", BackendAuthorization.canUploadSms(unauth));
        assertEquals(BackendAuthorization.AuthStatus.SYNC_AUTHORIZATION_BLOCKED, status);
    }

    private static void collectEditTexts(View root, List<EditText> out) {
        if (root instanceof EditText) {
            out.add((EditText) root);
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                collectEditTexts(vg.getChildAt(i), out);
            }
        }
    }

    private static void collectTextViews(View root, List<TextView> out) {
        if (root instanceof TextView && !(root instanceof EditText)) {
            out.add((TextView) root);
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                collectTextViews(vg.getChildAt(i), out);
            }
        }
    }
}
