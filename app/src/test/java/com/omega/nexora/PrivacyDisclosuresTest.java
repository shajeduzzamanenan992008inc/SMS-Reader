package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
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
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;

/**
 * Verifies Play-compliant prominent disclosures, versioned consent persistence,
 * Settings review entry, and keep-alive toggle gating before OS prompts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class PrivacyDisclosuresTest {

    private Context ctx;

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.resetCacheForTesting();
        deleteAllFiles(ctx.getFilesDir());
        Prefs.sp(ctx).edit().clear().commit();
        LocaleManager.setLanguageAndApply(ctx, LocaleManager.TAG_ENGLISH);
        MotionHelper.setReducedMotionForTesting(true);
    }

    @After
    public void tearDown() {
        MotionHelper.setReducedMotionForTesting(null);
        Store.setCryptoEngineForTesting(null);
        Projects.setCryptoEngineForTesting(null);
        Projects.resetCacheForTesting();
    }

    @Test
    public void consentStateDefaultsUnacceptedAndPersistsVersionAndRevocation() {
        assertTrue(PrivacyDisclosures.needsDisclosure(ctx, Prefs.DISCLOSURE_SMS));
        assertTrue(PrivacyDisclosures.needsDisclosure(ctx, Prefs.DISCLOSURE_BACKGROUND));
        assertTrue(PrivacyDisclosures.needsDisclosure(ctx, Prefs.DISCLOSURE_BATTERY));
        assertEquals(0L, Prefs.disclosureAcceptedAt(ctx, Prefs.DISCLOSURE_SMS));

        Prefs.setDisclosureAccepted(ctx, Prefs.DISCLOSURE_SMS, true);
        assertTrue(PrivacyDisclosures.hasAccepted(ctx, Prefs.DISCLOSURE_SMS));
        assertFalse(PrivacyDisclosures.needsDisclosure(ctx, Prefs.DISCLOSURE_SMS));
        assertTrue(Prefs.disclosureAcceptedAt(ctx, Prefs.DISCLOSURE_SMS) > 0L);

        Prefs.setDisclosureAccepted(ctx, Prefs.DISCLOSURE_SMS, false);
        assertFalse(PrivacyDisclosures.hasAccepted(ctx, Prefs.DISCLOSURE_SMS));
        assertEquals(0L, Prefs.disclosureAcceptedAt(ctx, Prefs.DISCLOSURE_SMS));
    }

    @Test
    public void settingsRowsShowDisclosuresBeforePromptsAndRespectDecline() {
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

        // SMS disclosure on rowSms click; declining keeps consent false
        act.findViewById(R.id.rowSms).performClick();
        AlertDialog smsDlg = latestAlertDialog();
        assertNotNull("Expected SMS prominent disclosure dialog", smsDlg);
        assertEquals(act.getString(R.string.disclosure_sms_title), dialogTitle(smsDlg));
        smsDlg.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertFalse(PrivacyDisclosures.hasAccepted(act, Prefs.DISCLOSURE_SMS));

        // Background disclosure on rowNotif click
        act.findViewById(R.id.rowNotif).performClick();
        AlertDialog bgDlg = latestAlertDialog();
        assertNotNull("Expected background prominent disclosure dialog", bgDlg);
        assertEquals(act.getString(R.string.disclosure_bg_title), dialogTitle(bgDlg));
        bgDlg.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertFalse(PrivacyDisclosures.hasAccepted(act, Prefs.DISCLOSURE_BACKGROUND));

        // Battery disclosure on rowBattery click
        act.findViewById(R.id.rowBattery).performClick();
        AlertDialog batDlg = latestAlertDialog();
        assertNotNull("Expected battery prominent disclosure dialog", batDlg);
        assertEquals(act.getString(R.string.disclosure_battery_title), dialogTitle(batDlg));
        batDlg.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertFalse(PrivacyDisclosures.hasAccepted(act, Prefs.DISCLOSURE_BATTERY));

        // Privacy summary review row opens all disclosures dialog
        act.findViewById(R.id.rowPrivacyDisclosures).performClick();
        AlertDialog summaryDlg = latestAlertDialog();
        assertNotNull("Expected privacy summary dialog", summaryDlg);
        assertEquals(act.getString(R.string.privacy_summary_title), dialogTitle(summaryDlg));
        summaryDlg.dismiss();

        ctrl.pause().stop().destroy();
    }

    @Test
    public void keepAliveToggleOnRequiresBackgroundDisclosureConsent() {
        ActivityController<MainActivity> ctrl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity act = ctrl.get();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

        SwitchCompat sw = act.findViewById(R.id.swKeepAlive);
        assertNotNull(sw);
        sw.setChecked(false);
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

        // Attempt to turn keep-alive back ON before accepting background disclosure
        act.findViewById(R.id.rowKeep).performClick();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

        AlertDialog bgDlg = latestAlertDialog();
        assertNotNull("Expected background disclosure when enabling keep-alive", bgDlg);
        assertEquals(act.getString(R.string.disclosure_bg_title), dialogTitle(bgDlg));
        assertFalse("Switch must remain off until disclosure is accepted", sw.isChecked());

        // Accept disclosure -> switch turns on and consent persists
        bgDlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        assertTrue(PrivacyDisclosures.hasAccepted(act, Prefs.DISCLOSURE_BACKGROUND));
        assertTrue(sw.isChecked());
        assertTrue(Prefs.keepAlive(act));

        ctrl.pause().stop().destroy();
    }

    private static AlertDialog latestAlertDialog() {
        Dialog dlg = ShadowAlertDialog.getLatestDialog();
        return dlg instanceof AlertDialog ? (AlertDialog) dlg : null;
    }

    private static String dialogTitle(AlertDialog dlg) {
        TextView tv = dlg.findViewById(androidx.appcompat.R.id.alertTitle);
        return tv != null && tv.getText() != null ? tv.getText().toString() : "";
    }

    private static void deleteAllFiles(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) deleteAllFiles(f);
            else f.delete();
        }
    }
}
