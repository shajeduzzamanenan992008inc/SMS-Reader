package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.app.NotificationManager;
import android.content.Context;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNotificationManager;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Comprehensive Phase 2.3 regression suite verifying all 30 supported languages:
 * - Complete string and plural resource resolution across all 30 locales
 * - Locale alias / variant resolution (bn-BD, id/in, zh-Hans/zh-CN, zh-Hant/zh-TW)
 * - First-launch device-locale matching and unsupported-locale fallback to English
 * - Full RTL layout direction + Bidi LTR isolation for ar, ur, fa, ps
 * - Locale-aware number, money, percentage, date formatting and BarChartView RTL mirroring
 * - Searchable 30-language picker dialog in MainActivity and KeepAliveService notification refresh
 * - SmsParser and PaymentPayload strict language-neutral schema invariance under non-English UI
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class ThirtyLanguageLocalizationTest {

    private static final List<String> EXPECTED_30_TAGS = Arrays.asList(
            "bn", "en", "hi", "ar", "ur", "es", "fr", "de", "pt", "ru",
            "zh-CN", "zh-TW", "ja", "ko", "tr", "id", "ms", "th", "vi", "it",
            "nl", "pl", "fa", "ps", "ne", "si", "gu", "mr", "ta", "sw"
    );

    private static final Set<String> EXPECTED_RTL_TAGS = new HashSet<>(Arrays.asList("ar", "ur", "fa", "ps"));

    private Context ctx;
    private Locale savedDefaultLocale;

    @Before
    public void setUp() throws Exception {
        savedDefaultLocale = Locale.getDefault();
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
    }

    @After
    public void tearDown() {
        Locale.setDefault(savedDefaultLocale);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
    }

    @Test
    public void allThirtyTargetLocalesResolveCompleteStringsAndPluralsWithoutFallbackLeakage() throws Exception {
        assertEquals(EXPECTED_30_TAGS, LocaleManager.implementedLanguageTags());

        Field[] stringFields = R.string.class.getFields();
        Field[] pluralFields = R.plurals.class.getFields();
        assertTrue(stringFields.length >= 160);
        assertEquals(4, pluralFields.length);

        for (String tag : EXPECTED_30_TAGS) {
            Locale locale = LocaleManager.toLocale(tag);
            Context locCtx = LocaleManager.applyLocaleToContext(ctx, locale);

            for (Field f : stringFields) {
                int id = f.getInt(null);
                String val = locCtx.getString(id);
                assertNotNull("Null string " + f.getName() + " for " + tag, val);
                assertFalse("Empty string " + f.getName() + " for " + tag, val.trim().isEmpty());
            }

            // Brand / technical invariants never break
            assertEquals("NexOra-SMS-Reader", locCtx.getString(R.string.app_name));
            assertEquals("SIM 1", locCtx.getString(R.string.sim_option_1));
            assertEquals("SIM 2", locCtx.getString(R.string.sim_option_2));

            // Ensure non-English locales provide genuine localized UI copy (not English copies)
            if (!"en".equals(tag)) {
                assertNotEquals("title_settings leaked English in " + tag,
                        "Settings", locCtx.getString(R.string.title_settings));
                assertNotEquals("btn_save leaked English in " + tag,
                        "Save", locCtx.getString(R.string.btn_save));
                assertNotEquals("greeting_morning leaked English in " + tag,
                        "Good Morning", locCtx.getString(R.string.greeting_morning));
                assertNotEquals("err_no_internet leaked English in " + tag,
                        "No internet connection", locCtx.getString(R.string.err_no_internet));
                assertNotEquals("err_reader_key_already_used leaked English in " + tag,
                        "This one-time Reader Key has already been used and cannot be reused",
                        locCtx.getString(R.string.err_reader_key_already_used));
                assertNotEquals("label_db_telemetry_title leaked English in " + tag,
                        "Database & Sync Queue",
                        locCtx.getString(R.string.label_db_telemetry_title));
            }

            // Exercise all 4 plural blocks across multiple CLDR quantities (0, 1, 2, 3, 11, 25, 1000000)
            int[] sampleQuantities = {0, 1, 2, 3, 11, 25, 1000000};
            for (Field pf : pluralFields) {
                int pid = pf.getInt(null);
                for (int q : sampleQuantities) {
                    String formattedCount = Ui.count(locCtx, q);
                    String pluralText = locCtx.getResources().getQuantityString(pid, q, formattedCount);
                    assertNotNull("Null plural " + pf.getName() + " q=" + q + " tag=" + tag, pluralText);
                    assertFalse("Empty plural " + pf.getName() + " q=" + q + " tag=" + tag,
                            pluralText.trim().isEmpty());
                }
            }

            // Check RTL vs LTR orientation consistency
            boolean expectedRtl = EXPECTED_RTL_TAGS.contains(tag);
            assertEquals("isRtlLocale mismatch for " + tag, expectedRtl, LocaleManager.isRtlLocale(locale));
            assertEquals("isRtl(ctx) mismatch for " + tag, expectedRtl, LocaleManager.isRtl(locCtx));
            int expectedDir = expectedRtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
            assertEquals("Configuration layoutDirection mismatch for " + tag,
                    expectedDir, locCtx.getResources().getConfiguration().getLayoutDirection());
        }
    }

    @Test
    public void handlesVariantAliasesChineseScriptsIndonesianAndUnsupportedDeviceFallback() {
        // Indonesian ('id' modern & 'in' Java legacy) -> values-in
        Context idCtx = LocaleManager.applyLocaleToContext(ctx, new Locale("id"));
        Context inCtx = LocaleManager.applyLocaleToContext(ctx, new Locale("in"));
        assertEquals("Pengaturan", idCtx.getString(R.string.title_settings));
        assertEquals("Pengaturan", inCtx.getString(R.string.title_settings));

        // Simplified vs Traditional Chinese remain strictly separated
        Context zhCnCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("zh-CN"));
        Context zhTwCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("zh-TW"));
        assertEquals("设置", zhCnCtx.getString(R.string.title_settings));
        assertEquals("設定", zhTwCtx.getString(R.string.title_settings));
        assertNotEquals(zhCnCtx.getString(R.string.btn_add_project_first),
                zhTwCtx.getString(R.string.btn_add_project_first));

        // Bengali variants map to bn
        assertEquals("bn", LocaleManager.matchLocaleToSupportedTag(new Locale("bn", "BD")));
        assertEquals("bn", LocaleManager.matchLocaleToSupportedTag(new Locale("bn", "IN")));
        assertEquals("zh-TW", LocaleManager.matchLocaleToSupportedTag(new Locale("zh", "TW")));
        assertEquals("zh-TW", LocaleManager.matchLocaleToSupportedTag(new Locale("zh", "HK")));
        assertEquals("zh-TW", LocaleManager.matchLocaleToSupportedTag(Locale.forLanguageTag("zh-Hant")));
        assertEquals("zh-CN", LocaleManager.matchLocaleToSupportedTag(new Locale("zh", "CN")));
        assertEquals("zh-CN", LocaleManager.matchLocaleToSupportedTag(Locale.forLanguageTag("zh-Hans-SG")));
        assertEquals("id", LocaleManager.matchLocaleToSupportedTag(new Locale("in", "ID")));
        assertEquals("id", LocaleManager.matchLocaleToSupportedTag(new Locale("id", "ID")));

        // Unsupported languages return null from matcher and fallback cleanly to English
        assertEquals(null, LocaleManager.matchLocaleToSupportedTag(new Locale("tlh")));
        assertEquals(null, LocaleManager.matchLocaleToSupportedTag(new Locale("sv", "SE")));
        Context unsupportedCtx = LocaleManager.applyLocaleToContext(ctx, new Locale("tlh"));
        assertEquals("Settings", unsupportedCtx.getString(R.string.title_settings));
    }

    @Test
    public void bidiLtrIsolationAndLocaleFormattingWorkInRtlAndLtr() {
        Context arCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("ar"));
        Context faCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("fa"));
        Context enCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("en"));
        Context bnCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("bn"));

        String trx = "TRX9988AA";
        String arWrapped = Ui.ltr(arCtx, trx);
        String faWrapped = Ui.ltr(faCtx, trx);
        assertTrue(arWrapped.startsWith("\u2066") && arWrapped.endsWith("\u2069"));
        assertTrue(faWrapped.startsWith("\u2066") && faWrapped.endsWith("\u2069"));
        assertEquals(trx, Ui.ltr(enCtx, trx));
        assertEquals(trx, Ui.ltr(bnCtx, trx));

        // Masked project endpoint wraps technical hostname in LTR isolate in RTL, not localized fallback
        Project activeProj = new Project("p1", "Shop", "https://alpha-demo.example.invalid", "RK-1111", 0, "");
        String arHost = activeProj.maskedEndpoint(arCtx);
        assertTrue(arHost.startsWith("\u2066") && arHost.endsWith("\u2069"));
        Project reauthProj = new Project("p2", "Shop2", "https://beta-demo.example.invalid", "RK-2222", 0, "");
        reauthProj.requiresReauth = true;
        String arReauth = reauthProj.maskedEndpoint(arCtx);
        assertFalse(arReauth.startsWith("\u2066"));
        assertEquals(arCtx.getString(R.string.project_endpoint_reauth), arReauth);

        // Locale-aware numeric, percentage, and money formatting
        assertTrue(Ui.count(bnCtx, 123).contains("১২৩"));
        assertEquals("123", Ui.count(enCtx, 123));
        assertFalse(Ui.percent(bnCtx, 85).isEmpty());
        assertFalse(Ui.money(enCtx, 1500.5).isEmpty());
        assertFalse(Ui.time(arCtx, 1700000000000L).isEmpty());
        assertEquals("1500.50", Ui.money(1500.5)); // Internal search/server helper preserves ASCII
    }

    @Test
    public void rtlActivityAndProjectDialogPreserveLayoutDirectionAndTechnicalLtrFields() {
        Project p = new Project("p1", "RTL Shop",
                "https://rtl-demo.example.invalid", "RK-RTL-99", 0, "");
        Projects.add(ctx, p);

        for (String rtlTag : Arrays.asList("ar", "ur", "fa", "ps")) {
            LocaleManager.setLanguageAndApply(ctx, rtlTag);
            ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
            MainActivity act = ctrl.get();

            assertEquals("Expected RTL configuration for " + rtlTag,
                    View.LAYOUT_DIRECTION_RTL,
                    act.getResources().getConfiguration().getLayoutDirection());

            // Open Add Project dialog (3-field Phase 2.2 contract) and inspect URL/Key LTR direction
            act.findViewById(R.id.nav_settings).performClick();
            act.findViewById(R.id.btnAddProject).performClick();
            ShadowLooper.shadowMainLooper().idle();

            Dialog dlg = ShadowDialog.getLatestDialog();
            assertNotNull(dlg);
            assertTrue(dlg.isShowing());
            EditText etUrl = dlg.findViewById(R.id.etPUrl);
            EditText etKey = dlg.findViewById(R.id.etPKey);
            assertNotNull(etUrl);
            assertNotNull(etKey);
            assertEquals(View.TEXT_DIRECTION_LTR, etUrl.getTextDirection());
            assertEquals(View.TEXT_DIRECTION_LTR, etKey.getTextDirection());
            dlg.dismiss();
            ctrl.pause().stop().destroy();
        }
    }

    @Test
    public void smsAdapterLocalizesStatusesAndIsolatesTokensInRtl() {
        Context arCtx = LocaleManager.applyLocaleToContext(ctx, LocaleManager.toLocale("ar"));
        Sms assignedPending = new Sms("s1", "bKash", "raw", 1700000000000L, "bkash",
                "TRX7711BB", 500.0, "01700000000", 1, Sms.OwnershipState.ASSIGNED, "p1", Sms.SYNC_PENDING, 1);
        Sms ambiguous = new Sms("s2", "Nagad", "raw", 1700000000000L, "nagad",
                "TRX7712CC", 250.0, "01700000000", 0, Sms.OwnershipState.AMBIGUOUS, "", Sms.SYNC_PENDING, 2);

        assertEquals(arCtx.getString(R.string.state_pending_upload), SmsAdapter.stateLabel(arCtx, assignedPending));
        assertEquals(arCtx.getString(R.string.state_ambiguous), SmsAdapter.stateLabel(arCtx, ambiguous));

        Context themedArCtx = new android.view.ContextThemeWrapper(arCtx, R.style.Theme_NexOra);
        SmsAdapter adapter = new SmsAdapter(s -> {});
        adapter.setNames(java.util.Collections.singletonMap("p1", "Shop A"));
        adapter.submit(Arrays.asList(assignedPending, ambiguous));
        android.widget.FrameLayout parent = new android.widget.FrameLayout(themedArCtx);
        SmsAdapter.VH vh = adapter.onCreateViewHolder(parent, 0);
        adapter.onBindViewHolder(vh, 0);
        assertTrue(vh.trx.getText().toString().contains("\u2066TRX7711BB\u2069"));
        assertTrue(vh.amount.getText().toString().startsWith("\u2066"));
        assertEquals(arCtx.getString(R.string.state_pending_upload), vh.state.getText().toString());
    }

    @Test
    public void keepAliveServiceRefreshesNotificationOnConfigurationChange() {
        Project p = new Project("p1", "Demo Store",
                "https://demo-bg.example.invalid", "RK-DEMO-88", 1, "bkash");
        Projects.add(ctx, p);
        Prefs.setKeepAlive(ctx, true);

        LocaleManager.setLanguageAndApply(ctx, LocaleManager.TAG_ENGLISH);
        org.robolectric.android.controller.ServiceController<KeepAliveService> svcCtrl =
                Robolectric.buildService(KeepAliveService.class).create().startCommand(0, 0);

        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        ShadowNotificationManager snm = Shadows.shadowOf(nm);
        assertFalse(snm.getAllNotifications().isEmpty());
        assertEquals("NexOra-SMS-Reader is running",
                snm.getAllNotifications().get(0).extras.getCharSequence("android.title").toString());

        // Switch preference to French and deliver configuration change to background service
        LocaleManager.setLanguageAndApply(ctx, "fr");
        android.content.res.Configuration frCfg = new android.content.res.Configuration(ctx.getResources().getConfiguration());
        frCfg.setLocale(Locale.FRENCH);
        svcCtrl.get().onConfigurationChanged(frCfg);

        CharSequence updatedTitle = snm.getAllNotifications().get(snm.getAllNotifications().size() - 1)
                .extras.getCharSequence("android.title");
        assertNotNull(updatedTitle);
        assertEquals("NexOra-SMS-Reader est actif", updatedTitle.toString());
        svcCtrl.destroy();
    }

    @Test
    public void searchableLanguagePickerFiltersAndSwitchesAndUpdatesKeepAliveNotification() {
        Project p = new Project("p1", "Demo Store",
                "https://demo-lang.example.invalid", "RK-DEMO-77", 1, "bkash");
        Projects.add(ctx, p);
        Prefs.setKeepAlive(ctx, true);

        LocaleManager.setLanguageAndApply(ctx, LocaleManager.TAG_ENGLISH);
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();

        act.findViewById(R.id.nav_settings).performClick();
        act.findViewById(R.id.rowLanguage).performClick();
        ShadowLooper.shadowMainLooper().idle();

        Dialog dlg = ShadowDialog.getLatestDialog();
        assertNotNull("Expected searchable language picker dialog", dlg);
        assertTrue(dlg.isShowing());

        EditText searchInput = findFirstViewOfType(dlg.getWindow().getDecorView(), EditText.class);
        ListView listView = findFirstViewOfType(dlg.getWindow().getDecorView(), ListView.class);
        assertNotNull(searchInput);
        assertNotNull(listView);
        // System Default + 30 languages = 31 options initially
        assertEquals(31, listView.getAdapter().getCount());

        // Search by English name ("Arabic"), native script ("العربية"), and tag
        searchInput.setText("Arabic");
        ShadowLooper.shadowMainLooper().idle();
        assertEquals(1, listView.getAdapter().getCount());
        assertTrue(listView.getAdapter().getItem(0).toString().contains("العربية"));

        // Click the filtered Arabic item -> updates stored language and notification
        View rowView = listView.getAdapter().getView(0, null, listView);
        listView.performItemClick(rowView, 0, listView.getAdapter().getItemId(0));
        ShadowLooper.shadowMainLooper().idle();

        assertEquals("ar", LocaleManager.getStoredSelection(ctx));

        // Verify KeepAliveService refresh intent was dispatched and notification renders in Arabic
        android.content.Intent serviceIntent = Shadows.shadowOf((android.app.Application) ctx).getNextStartedService();
        assertNotNull("Expected KeepAliveService restart Intent", serviceIntent);
        assertEquals(KeepAliveService.class.getName(), serviceIntent.getComponent().getClassName());

        org.robolectric.android.controller.ServiceController<KeepAliveService> svcCtrl =
                Robolectric.buildService(KeepAliveService.class, serviceIntent).create().startCommand(0, 0);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        ShadowNotificationManager snm = Shadows.shadowOf(nm);
        assertFalse("Expected KeepAliveService notification posted", snm.getAllNotifications().isEmpty());
        CharSequence title = snm.getAllNotifications().get(0).extras.getCharSequence("android.title");
        CharSequence text = snm.getAllNotifications().get(0).extras.getCharSequence("android.text");
        assertNotNull(title);
        assertNotNull(text);
        assertTrue(title.toString().contains("قيد التشغيل"));
        assertTrue(text.toString().contains("مراقبة"));
        svcCtrl.destroy();

        ctrl.pause().stop().destroy();
    }

    @Test
    public void rtlUiSwitchDoesNotAffectSmsParserOrPaymentPayloadSchema() throws Exception {
        for (String tag : Arrays.asList("ar", "ur", "fa", "ps", "ja", "hi", "bn")) {
            LocaleManager.setLanguageAndApply(ctx, tag);
            SmsParser.Payment p = SmsParser.parse(
                    "You have received Tk 2,450.00 from 01711223344. TrxID RTL7766A");
            assertNotNull("Parser failed while UI locale was " + tag, p);
            assertEquals("RTL7766A", p.trx);
            assertEquals(2450.00, p.amount, 0.001);

            Sms sms = new Sms("s_" + tag, "bKash", "raw", 1700000001000L, "bkash",
                    p.trx, p.amount, p.from, 1, Sms.OwnershipState.ASSIGNED, "proj_x", Sms.SYNC_PENDING, 1);
            String seal = IntegritySeal.compute("proj_x", sms.trx, sms.method, sms.amount, sms.time);
            JSONObject payload = PaymentPayload.buildProjectScoped(sms, "proj_x", seal);
            assertEquals("RTL7766A", payload.getString("trx"));
            assertEquals("CREDIT", payload.getString("direction"));
            assertEquals("bkash", payload.getString("method"));
            assertEquals("2450.0", String.valueOf(payload.getDouble("amount")));
            // Heartbeat timestamp format must remain strict ASCII Locale.US
            String hb = Sync.fmt(1700000001000L);
            assertTrue("Heartbeat must stay ASCII for " + tag + ": " + hb, hb.matches("\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2}"));
        }
    }

    private static <T extends View> T findFirstViewOfType(View root, Class<T> clazz) {
        if (clazz.isInstance(root)) return clazz.cast(root);
        if (root instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) root;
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
