package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;

/**
 * Verifies NexOra-SMS-Reader multilingual behavior:
 * - Default Bengali (bn-BD) launch locale
 * - Full resource completeness across bn-BD and en
 * - Safe English fallback for unimplemented future languages
 * - Arabic/Urdu RTL readiness
 * - Activity recreation preserving Settings navigation without losing projects, SMS, or keys
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class MultilingualAndLocaleRobolectricTest {

    private Context ctx;

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
    }

    @After
    public void tearDown() {
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
    }

    @Test
    public void firstLaunchDefaultsToBengaliAndFutureSlotsStayUnimplemented() {
        assertEquals(LocaleManager.TAG_BENGALI, LocaleManager.getStoredSelection(ctx));
        Locale eff = LocaleManager.resolveEffectiveLocale(ctx);
        assertEquals("bn", eff.getLanguage());
        assertEquals("BD", eff.getCountry());

        assertTrue(LocaleManager.isLanguageImplemented("bn-BD"));
        assertTrue(LocaleManager.isLanguageImplemented("en"));

        List<String> planned = LocaleManager.plannedFutureLanguageTags();
        for (String tag : planned) {
            assertFalse("Future language should not be marked implemented yet: " + tag,
                    LocaleManager.isLanguageImplemented(tag));
        }
    }

    @Test
    public void allStringResourcesRenderNonEmptyInBothBengaliAndEnglishAndPreserveConjuncts() throws Exception {
        Context bnCtx = LocaleManager.applyLocaleToContext(ctx, new Locale("bn", "BD"));
        Context enCtx = LocaleManager.applyLocaleToContext(ctx, Locale.ENGLISH);

        Field[] fields = R.string.class.getFields();
        assertTrue("Expected populated R.string resources", fields.length >= 100);

        for (Field f : fields) {
            int resId = f.getInt(null);
            String name = f.getName();
            String bnVal = bnCtx.getString(resId);
            String enVal = enCtx.getString(resId);
            assertNotNull("Missing bn string for " + name, bnVal);
            assertNotNull("Missing en string for " + name, enVal);
            assertFalse("Empty bn string for " + name, bnVal.trim().isEmpty());
            assertFalse("Empty en string for " + name, enVal.trim().isEmpty());
            assertEquals("NexOra-SMS-Reader", bnCtx.getString(R.string.app_name));
            assertEquals("NexOra-SMS-Reader", enCtx.getString(R.string.app_name));
        }

        // Verify Bengali conjuncts (যুক্তাক্ষর) and vowel signs survive resource compilation intact
        String bnAbout = bnCtx.getString(R.string.about_text);
        assertTrue(bnAbout.contains("এনক্রিপ্টেড"));
        assertTrue(bnAbout.contains("সংরক্ষণ"));
        assertTrue(bnCtx.getString(R.string.lang_bn_native).contains("বাংলা"));
        assertEquals("English", enCtx.getString(R.string.lang_en_native));
    }

    @Test
    public void unimplementedLanguagesFallbackToEnglishAndRtlDirectionIsSupported() {
        for (String tag : new String[]{"hi", "zh", "fr", "es"}) {
            Context fallbackCtx = LocaleManager.applyLocaleToContext(ctx, new Locale(tag));
            assertEquals("Settings", fallbackCtx.getString(R.string.title_settings));
            assertEquals("Save", fallbackCtx.getString(R.string.btn_save));
        }

        for (String rtlTag : new String[]{"ar", "ur"}) {
            Locale rtlLocale = new Locale(rtlTag);
            assertTrue(LocaleManager.isRtlLocale(rtlLocale));
            Context rtlCtx = LocaleManager.applyLocaleToContext(ctx, rtlLocale);
            assertTrue(LocaleManager.isRtl(rtlCtx));
            assertEquals(View.LAYOUT_DIRECTION_RTL,
                    rtlCtx.getResources().getConfiguration().getLayoutDirection());
            // Unimplemented RTL UI still falls back cleanly to English strings without crash
            assertEquals("Settings", rtlCtx.getString(R.string.title_settings));
        }
    }

    @Test
    public void languageSwitchRecreatesMainActivitySafelyPreservingTabAndEncryptedData() {
        Project alpha = new Project("proj_1", "Alpha Shop",
                "https://alpha-demo.example.invalid", "RK-ALPHA-99", 1, "bkash");
        Projects.add(ctx, alpha);
        assertTrue(Sync.ingest(ctx, "bKash",
                "You have received Tk 950.00 from 01712345678. TrxID MLANG101", 1700000020000L, 1));

        // 1. Start in Bengali (default), navigate to Settings tab
        ActivityController<MainActivity> ctrl1 = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act1 = ctrl1.get();
        assertEquals("সেটিংস", ((TextView) act1.findViewById(R.id.tvLanguageValue)).getContext()
                .getString(R.string.title_settings));
        assertEquals("বাংলা (বাংলাদেশ)", ((TextView) act1.findViewById(R.id.tvLanguageValue)).getText().toString());
        act1.findViewById(R.id.nav_settings).performClick();
        assertEquals(View.VISIBLE, act1.findViewById(R.id.pageSettings).getVisibility());

        // 2. Switch language to English and simulate Activity recreation saving tab state
        LocaleManager.setLanguageAndApply(act1, LocaleManager.TAG_ENGLISH);
        Bundle saved = new Bundle();
        ctrl1.saveInstanceState(saved);
        ctrl1.pause().stop().destroy();

        ActivityController<MainActivity> ctrl2 = Robolectric.buildActivity(MainActivity.class).create(saved).start().resume();
        MainActivity act2 = ctrl2.get();
        assertEquals(View.VISIBLE, act2.findViewById(R.id.pageSettings).getVisibility());
        assertEquals("English", ((TextView) act2.findViewById(R.id.tvLanguageValue)).getText().toString());
        assertEquals("Sync Now", ((TextView) act2.findViewById(R.id.btnSyncNow)).getText().toString());
        assertEquals("Clear Local History", ((TextView) act2.findViewById(R.id.btnClear)).getText().toString());

        // 3. Verify Projects, encrypted credentials, and encrypted SMS were NOT reset or lost
        Projects.resetCacheForTesting();
        List<Project> reloadedProjects = Projects.all(ctx);
        assertEquals(1, reloadedProjects.size());
        assertEquals("https://alpha-demo.example.invalid", reloadedProjects.get(0).dbUrl);
        assertEquals("RK-ALPHA-99", reloadedProjects.get(0).key);

        List<Sms> reloadedSms = Store.all(ctx);
        assertEquals(1, reloadedSms.size());
        assertEquals("MLANG101", reloadedSms.get(0).trx);
        assertEquals(Sms.OwnershipState.ASSIGNED, reloadedSms.get(0).ownershipState);
        assertEquals("proj_1", reloadedSms.get(0).ownerProjectId);

        // 4. Switch back to Bengali and verify persistence
        LocaleManager.setLanguageAndApply(act2, LocaleManager.TAG_BENGALI);
        Bundle saved2 = new Bundle();
        ctrl2.saveInstanceState(saved2);
        ctrl2.pause().stop().destroy();

        ActivityController<MainActivity> ctrl3 = Robolectric.buildActivity(MainActivity.class).create(saved2).start().resume();
        MainActivity act3 = ctrl3.get();
        assertEquals(View.VISIBLE, act3.findViewById(R.id.pageSettings).getVisibility());
        assertEquals("এখনই সিঙ্ক করুন", ((TextView) act3.findViewById(R.id.btnSyncNow)).getText().toString());
        ctrl3.pause().stop().destroy();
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
