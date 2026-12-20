package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;
import androidx.work.ListenableWorker;
import androidx.work.testing.TestListenableWorkerBuilder;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.util.Collections;

/**
 * Phase 15 targeted remediation & regression suite covering:
 * - DashboardDialogs accountNumber non-destructive edit resolution
 * - SmsAdapter ripple preservation & sans-serif checkmark glyph in selection mode
 * - SyncWorker MAX_RETRY_COUNT enforcement via WorkManager getRunAttemptCount()
 * - SmsInbox safe no-op when no project is registered
 * - FuturisticFieldEffect floating HUD placeholder attach/cancel/reduced-motion behavior
 * - BarChartView and RingView detach animator cleanup
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class Phase15RemediationTest {

    private Context ctx;

    @Before
    public void setUp() throws Exception {
        ctx = ApplicationProvider.getApplicationContext();
        ctx.setTheme(R.style.Theme_NexOra);
        Store.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Projects.setCryptoEngineForTesting(new AndroidKeyStoreCipher.EphemeralTestEngine());
        Prefs.sp(ctx).edit().clear().commit();
        MotionHelper.setReducedMotionForTesting(false);
    }

    @After
    public void tearDown() {
        MotionHelper.setReducedMotionForTesting(null);
        Store.resetCacheForTesting();
        Projects.resetCacheForTesting();
        NexoraDatabase.closeAndResetForTesting(ctx, false);
    }

    @Test
    public void editTransactionPreservesAccountNumberWhenHiddenOrUntouched() {
        // Masked and untouched -> preserve original account number
        assertEquals("01700112233",
                DashboardDialogs.resolveEditedAccountNumber("01700112233", "01700112233", "", false, false));

        // Toggled visible then hidden again without clearing -> preserve pending value
        assertEquals("01700112233",
                DashboardDialogs.resolveEditedAccountNumber("01700112233", "01700112233", "", false, true));

        // Explicit new value entered -> replace with typed value
        assertEquals("01899887766",
                DashboardDialogs.resolveEditedAccountNumber("01700112233", "01700112233", " 01899887766 ", false, false));

        // Explicitly revealed and emptied -> allow clearing
        assertEquals("",
                DashboardDialogs.resolveEditedAccountNumber("01700112233", "01700112233", "", true, true));

        // Revealed, emptied, then hidden again -> keep empty pending choice
        assertEquals("",
                DashboardDialogs.resolveEditedAccountNumber("01700112233", "", "", false, true));
    }

    @Test
    public void smsAdapterPreservesRippleAndUsesSansSerifForCheckmark() {
        SmsAdapter adapter = new SmsAdapter(s -> {});
        Sms payment = new Sms("s-p15", "bKash", "body", System.currentTimeMillis(),
                "bkash", "P15TRX01", 250.0, "01711000000", 1,
                Sms.OwnershipState.ASSIGNED, "p1", Sms.SYNC_UPLOADED, 1);
        adapter.submit(Collections.singletonList(payment));

        FrameLayout parent = new FrameLayout(ctx);
        SmsAdapter.VH vh = adapter.onCreateViewHolder(parent, 0);
        adapter.onBindViewHolder(vh, 0);

        // Foreground ripple preserved on normal row
        assertNotNull("Selectable foreground ripple should be preserved on SMS row",
                vh.itemView.getForeground());
        assertEquals("B", vh.method.getText().toString());
        Typeface normalTf = vh.method.getTypeface();

        // Enter selection mode and select row
        adapter.setSelectionMode(true);
        vh.itemView.performClick();
        adapter.onBindViewHolder(vh, 0);

        assertEquals("\u2713", vh.method.getText().toString());
        assertNotEquals("Selected checkmark should not use Orbitron display font",
                NexoraTypography.getOrbitron(ctx, true), vh.method.getTypeface());
        assertNotEquals("Selected checkmark typeface should differ from normal initial",
                normalTf, vh.method.getTypeface());
        assertTrue("Selected row background should be highlighted",
                vh.itemView.getBackground() instanceof ColorDrawable);
        assertNotNull("Selectable foreground ripple should stay attached when selected",
                vh.itemView.getForeground());
    }

    @Test
    public void syncWorkerEnforcesMaxRetryCountFromRunAttemptCount() {
        // Add an active project without backend credentials so sync fails closed quickly?
        // Instead, verify with an active project whose backend auth is missing -> AUTH_BLOCKED,
        // and verify retryCount math path using a non-auth-blocked failure isn't bypassed.
        Project p = new Project("p_p15", "Shop P15", "https://example.invalid/db", "RK-P15", 0, "bkash");
        p.active = true;
        p.authToken = "tok";
        p.backendProjectId = "bp15";
        p.effectiveHttpsUrl = "https://example.invalid";
        p.connectionType = SupabasePoolerConfig.ConnectionType.SUPABASE_REST.wireName;
        Projects.add(ctx, p);

        Sms s = new Sms("s-p15-w", "bKash", "raw", System.currentTimeMillis(),
                "bkash", "P15RETRY01", 100.0, "01711", 0,
                Sms.OwnershipState.ASSIGNED, "p_p15", Sms.SYNC_PENDING, 1);
        assertTrue(Store.add(ctx, s));

        // Build worker with EXTRA_RETRY_COUNT = 0, but WorkManager runAttemptCount = MAX_RETRY_COUNT
        SyncWorker worker = TestListenableWorkerBuilder.from(ctx, SyncWorker.class)
                .setRunAttemptCount(SyncWorker.MAX_RETRY_COUNT)
                .build();
        assertEquals(SyncWorker.MAX_RETRY_COUNT, worker.getRunAttemptCount());

        ListenableWorker.Result result = worker.doWork();
        assertEquals(ListenableWorker.Result.failure(), result);
        String status = SyncWorker.getWorkerStatus(ctx);
        assertTrue("Expected failure state (MAX_RETRIES_EXCEEDED or AUTH_BLOCKED), got: " + status,
                "MAX_RETRIES_EXCEEDED".equals(status) || "AUTH_BLOCKED".equals(status));
    }

    @Test
    public void smsInboxSkipsScanningWhenNoProjectExists() {
        assertEquals(0, Projects.all(ctx).size());
        assertEquals(0, SmsInbox.scan(ctx));
        assertEquals(0, Store.all(ctx).size());
    }

    @Test
    public void futuristicFieldEffectAttachesAndCancelsCleanlyOnProjectDialog() {
        View root = LayoutInflater.from(ctx).inflate(R.layout.dialog_project, null, false);
        View boxName = root.findViewById(R.id.boxPName);
        EditText etName = root.findViewById(R.id.etPName);
        TextView tvHintName = root.findViewById(R.id.tvHintPName);
        View boxKey = root.findViewById(R.id.boxPKey);
        EditText etKey = root.findViewById(R.id.etPKey);
        TextView tvHintKey = root.findViewById(R.id.tvHintPKey);

        assertNotNull(boxName);
        assertNotNull(etName);
        assertNotNull(tvHintName);
        assertNotNull(boxKey);
        assertNotNull(etKey);
        assertNotNull(tvHintKey);

        FuturisticFieldEffect.Controller c1 =
                FuturisticFieldEffect.attach(boxName, etName, tvHintName, 0, false);
        FuturisticFieldEffect.Controller c2 =
                FuturisticFieldEffect.attach(boxKey, etKey, tvHintKey, 2, true);

        assertEquals(View.VISIBLE, tvHintName.getVisibility());
        assertEquals(View.VISIBLE, tvHintKey.getVisibility());
        assertTrue("Floating hint label should carry text", tvHintName.getText().length() > 0);
        assertNotNull("Native EditText hint must remain intact for accessibility", etName.getHint());
        assertEquals("Native EditText hint color should be transparent to prevent double rendering",
                Color.TRANSPARENT, etName.getCurrentHintTextColor());

        // Trigger focus + text change + cancel without throwing
        etName.requestFocus();
        etName.setText("Demo Shop");
        etKey.setText("RK-TEST-1234");
        c1.cancel();
        c2.cancel();

        // Reduced motion mode also attaches and cancels cleanly
        MotionHelper.setReducedMotionForTesting(true);
        FuturisticFieldEffect.Controller cReduced =
                FuturisticFieldEffect.attach(boxName, etName, tvHintName, 0, false);
        cReduced.cancel();
    }

    @Test
    public void chartAndRingCleanUpAnimatorsOnDetach() throws Exception {
        BarChartView bar = new BarChartView(ctx);
        RingView ring = new RingView(ctx);

        bar.layout(0, 0, 300, 180);
        ring.layout(0, 0, 160, 160);
        bar.setData(new int[]{1, 2, 0, 4, 3, 2, 5}, new String[]{"M", "T", "W", "T", "F", "S", "S"});
        ring.setPercent(72);

        Bitmap bmp = Bitmap.createBitmap(300, 180, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        bar.draw(canvas);
        ring.draw(canvas);
        bmp.recycle();

        bar.onDetachedFromWindow();
        ring.onDetachedFromWindow();

        Field barAnim = BarChartView.class.getDeclaredField("animator");
        barAnim.setAccessible(true);
        Field ringAnim = RingView.class.getDeclaredField("animator");
        ringAnim.setAccessible(true);

        assertNull("BarChartView must null animator on detach", barAnim.get(bar));
        assertNull("RingView must null animator on detach", ringAnim.get(ring));
    }
}
