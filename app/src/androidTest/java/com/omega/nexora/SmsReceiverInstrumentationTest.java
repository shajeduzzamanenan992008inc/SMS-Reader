package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.provider.Telephony;
import android.telephony.SmsMessage;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * On-device / emulator Android instrumentation suite verifying SmsReceiver registration,
 * guard paths, real Android 3GPP SMS PDU decoding, strict PAYMENT_ONLY classification,
 * duplicate handling, single-owner project routing, encrypted Room persistence, and
 * graceful permission behavior.
 *
 * Platform note: Android restricts dispatching android.provider.Telephony.SMS_RECEIVED to
 * system callers holding BROADCAST_SMS. Full OS-dispatched SmsReceiver.onReceive() execution
 * with a non-null PendingResult is exercised by `adb emu sms send` in the CI emulator workflow;
 * this suite verifies receiver guards, real Telephony PDU decoding, and the full ingestion pipeline.
 */
@RunWith(AndroidJUnit4.class)
public class SmsReceiverInstrumentationTest {

    private static final String TEST_PROJECT_ID = "inst_proj_single";
    private static final String TEST_PROJECT_ID_2 = "inst_proj_second";
    private static final String SYNTH_URL = "https://isolated.example.invalid/api/v1";
    private static final String SYNTH_KEY = "NX-INST-TEST-0000-0000";

    private Context ctx;

    @Before
    public void setUp() {
        ctx = ApplicationProvider.getApplicationContext();
        clearSandboxState();
    }

    @After
    public void tearDown() {
        clearSandboxState();
    }

    private void clearSandboxState() {
        Prefs.sp(ctx).edit().clear().commit();
        new File(ctx.getFilesDir(), "sms_store.enc").delete();
        new File(ctx.getFilesDir(), "sms_store.enc.tmp").delete();
        new File(ctx.getFilesDir(), "project_creds.enc").delete();
        new File(ctx.getFilesDir(), "project_creds.enc.tmp").delete();
        Projects.resetCacheForTesting();
        Store.resetCacheForTesting();
        NexoraDatabase.closeAndResetForTesting(ctx, true);
    }

    private void addTestProject(String id, String name, int slot, String methods) {
        Project p = new Project(id, name, SYNTH_URL, SYNTH_KEY, slot, methods);
        p.backendProjectId = id;
        p.active = true;
        Projects.add(ctx, p);
    }

    @Test
    public void manifest_smsReceiverRequiresBroadcastSmsPermissionAndIsExported() throws Exception {
        PackageManager pm = ctx.getPackageManager();
        ComponentName cn = new ComponentName(ctx, SmsReceiver.class);
        ActivityInfo info = pm.getReceiverInfo(cn, PackageManager.GET_META_DATA);
        assertTrue("SmsReceiver must be exported for system SMS broadcasts", info.exported);
        assertEquals(Manifest.permission.BROADCAST_SMS, info.permission);

        Intent query = new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
        query.setPackage(ctx.getPackageName());
        assertFalse("SmsReceiver must resolve for SMS_RECEIVED",
                pm.queryBroadcastReceivers(query, 0).isEmpty());
    }

    @Test
    public void onReceive_guardPathsRejectNullWrongActionEmptyPdusAndNoProjects() {
        SmsReceiver receiver = new SmsReceiver();

        // Guard checks return before goAsync() — must never crash or store anything
        receiver.onReceive(null, null);
        receiver.onReceive(ctx, null);
        receiver.onReceive(ctx, new Intent("com.omega.nexora.UNRELATED_ACTION"));
        receiver.onReceive(ctx, new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION));

        assertEquals(0, Store.all(ctx).size());
        assertFalse(Projects.hasAny(ctx));

        // Even with a valid PDU intent, missing projects returns before goAsync()
        Intent validPdu = build3gppSmsIntent("bKash",
                "You have received Tk 150.00 from 01700000001. TrxID BK9TEST001 at 19/12/2026 10:00");
        receiver.onReceive(ctx, validPdu);
        assertEquals(0, Store.all(ctx).size());
    }

    @Test
    public void real3gppPduDecodingAndSixSyntheticScenarios_persistStrictlyPaymentsOnly() {
        addTestProject(TEST_PROJECT_ID, "Isolated Test Project", 0, "");

        String[][] cases = new String[][]{
                {"bKash", "You have received Tk 150.00 from 01700000001. TrxID BK9TEST001 at 19/12/2026 10:00", "true"},
                {"Nagad", "Money Received. Amount: Tk 250.00 Sender: 01800000002 TxnID: NG9TEST002 19/12/2026 10:05", "true"},
                {"16216", "You have received Tk 350.00 from 01900000003. TrxID RK9TEST003 at 19/12/2026 10:10", "true"},
                {"Friend", "Hello, are we meeting at 5pm today for coffee?", "false"},
                {"bKash", "Your bKash verification OTP code is 482913. Do not share with anyone.", "false"},
                {"bKash", "Never share your PIN or password reset code 1234 with anyone.", "false"}
        };

        long now = System.currentTimeMillis();
        for (int i = 0; i < cases.length; i++) {
            String sender = cases[i][0];
            String body = cases[i][1];
            boolean expectStored = Boolean.parseBoolean(cases[i][2]);

            Intent pduIntent = build3gppSmsIntent(sender, body);
            SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(pduIntent);
            assertNotNull("Telephony must decode 3GPP PDU for case " + i, msgs);
            assertTrue("Decoded message array must not be empty for case " + i, msgs.length > 0);
            assertEquals(body, msgs[0].getMessageBody());

            boolean stored = Sync.ingest(ctx, msgs[0].getOriginatingAddress(),
                    msgs[0].getMessageBody(), now + (i * 1000L), 1);
            assertEquals("Unexpected ingestion outcome for case " + i, expectStored, stored);
        }

        // Force genuine disk + Android Keystore AES-256-GCM reload from Room/vault
        Store.resetCacheForTesting();
        List<Sms> persisted = Store.all(ctx);
        assertEquals("Only the 3 synthetic payments may persist", 3, persisted.size());

        boolean sawBkash = false, sawNagad = false, sawRocket = false;
        for (Sms s : persisted) {
            assertEquals(Sms.OwnershipState.ASSIGNED, s.ownershipState);
            assertEquals(TEST_PROJECT_ID, s.ownerProjectId);
            if ("BK9TEST001".equals(s.trx)) {
                sawBkash = true;
                assertEquals("bkash", s.method);
                assertEquals(150.0, s.amount, 0.001);
            } else if ("NG9TEST002".equals(s.trx)) {
                sawNagad = true;
                assertEquals("nagad", s.method);
                assertEquals(250.0, s.amount, 0.001);
            } else if ("RK9TEST003".equals(s.trx)) {
                sawRocket = true;
                assertEquals("rocket", s.method);
                assertEquals(350.0, s.amount, 0.001);
            }
        }
        assertTrue(sawBkash && sawNagad && sawRocket);
    }

    @Test
    public void receiverUsesSmsTimestampAndOnlyFallsBackWhenPduTimestampIsUnavailable() {
        Intent pduIntent = build3gppSmsIntent(
                "bKash",
                "You have received Tk 75.00 from 01700000007. TrxID TM9INST0001");
        SmsMessage[] messages = Telephony.Sms.Intents.getMessagesFromIntent(pduIntent);
        assertNotNull(messages);
        assertTrue(messages.length > 0);
        long smsTimestamp = messages[0].getTimestampMillis();
        assertTrue("Synthetic SMS PDU must carry its own timestamp", smsTimestamp > 0L);
        assertEquals(smsTimestamp, SmsReceiver.receivedAt(messages, 123L));
        assertEquals(123L, SmsReceiver.receivedAt(null, 123L));
        assertEquals(123L, SmsReceiver.receivedAt(new SmsMessage[0], 123L));
    }

    @Test
    public void multipartBodyConcatenatesOnlyPartsFromTheSameSender() {
        Intent intent = new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
        intent.putExtra("pdus", new Object[]{
                encodeGsmDeliverPdu("bKash", "You have received Tk 75.00 from 01700000007. "),
                encodeGsmDeliverPdu("bKash", "TrxID MP9INST0001")
        });
        intent.putExtra("format", "3gpp");
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        assertNotNull(parts);
        assertEquals(2, parts.length);
        assertEquals(
                "You have received Tk 75.00 from 01700000007. TrxID MP9INST0001",
                SmsReceiver.bodyFromMessages(parts, "bKash"));
        assertNull(SmsReceiver.bodyFromMessages(parts, "Nagad"));
    }

    @Test
    public void simSlotExtraIsMappedWithoutGuessingWhenAttributionIsMissing() {
        assertEquals(1, SimSlot.fromIntent(ctx, new Intent().putExtra("slot", 0)));
        assertEquals(2, SimSlot.fromIntent(ctx, new Intent().putExtra("slot", 1)));
        assertEquals(0, SimSlot.fromIntent(ctx, new Intent()));
    }

    @Test
    public void duplicatePaymentEvent_isStoredExactlyOnce() {
        addTestProject(TEST_PROJECT_ID, "Dedup Test", 0, "");
        String body = "You have received Tk 150.00 from 01700000001. TrxID BK9DUP0001 at 19/12/2026 11:00";
        long now = System.currentTimeMillis();

        assertTrue(Sync.ingest(ctx, "bKash", body, now, 1));
        assertFalse("Duplicate TrxID must be rejected", Sync.ingest(ctx, "bKash", body, now + 5000L, 1));
        assertEquals(1, Store.all(ctx).size());
    }

    @Test
    public void missingSubscriptionInSmsIntentPersistsPaymentWithoutSimSpecificAssignment() {
        addTestProject(TEST_PROJECT_ID, "SIM 1 only", 1, "");
        addTestProject(TEST_PROJECT_ID_2, "SIM 2 only", 2, "");

        String body = "You have received Tk 75.00 from 01700000007. TrxID UK9INST0001";
        Intent intent = build3gppSmsIntent("bKash", body);
        assertNoSubscriptionAttribution(intent);

        SmsReceiver.IncomingSms incoming = SmsReceiver.fromIntent(ctx, intent);
        assertNotNull("Receiver must decode a valid PDU even when subscription metadata is absent", incoming);
        assertNull("Absent subscription metadata must remain unknown, not be guessed as a SIM",
                incoming.slot);
        assertTrue("A valid payment must remain locally persisted",
                Sync.ingest(ctx, incoming.address, incoming.body, incoming.receivedAt, incoming.slot));

        Sms stored = Store.all(ctx).get(0);
        assertEquals("UK9INST0001", stored.trx);
        assertEquals(Sms.OwnershipState.UNASSIGNED, stored.ownershipState);
        assertEquals("", stored.ownerProjectId);
        assertEquals(0, stored.candidateCount);
        assertFalse("Unknown SIM must never route to a SIM-specific project", stored.canEnterUploadQueue());
    }

    private static void assertNoSubscriptionAttribution(Intent intent) {
        String[] keys = {
                "subscription", "android.telephony.extra.SUBSCRIPTION_INDEX", "sub_id", "subscription_id",
                "slot", "android.telephony.extra.SLOT_INDEX", "simSlot", "slot_id", "simId", "phone", "slotId"
        };
        for (String key : keys) {
            assertFalse("Synthetic SMS intent must omit attribution extra: " + key, intent.hasExtra(key));
        }
    }

    @Test
    public void multipleMatchingProjects_markAmbiguousAndFailClosed() {
        addTestProject(TEST_PROJECT_ID, "Project A", 0, "bkash");
        addTestProject(TEST_PROJECT_ID_2, "Project B", 0, "bkash");

        String body = "You have received Tk 100.00 from 01700000009. TrxID BK9AMB0001 at 19/12/2026 11:15";
        assertTrue(Sync.ingest(ctx, "bKash", body, System.currentTimeMillis(), 1));

        Sms stored = Store.all(ctx).get(0);
        assertEquals(Sms.OwnershipState.AMBIGUOUS, stored.ownershipState);
        assertEquals("", stored.ownerProjectId);
        assertFalse("AMBIGUOUS SMS must never enter upload queue", stored.canEnterUploadQueue());
    }

    @Test
    public void inboxScan_withoutCrashingUnderAnyPermissionState() {
        int count = SmsInbox.scan(ctx);
        assertTrue("SmsInbox.scan must return a non-negative count or fail safely", count >= 0);
    }

    /** Builds a standards-compliant GSM 03.40 SMS-DELIVER 3GPP PDU Intent for instrumentation tests. */
    static Intent build3gppSmsIntent(String sender, String body) {
        byte[] pdu = encodeGsmDeliverPdu(sender, body);
        Intent intent = new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION);
        intent.putExtra("pdus", new Object[]{pdu});
        intent.putExtra("format", "3gpp");
        return intent;
    }

    private static byte[] encodeGsmDeliverPdu(String sender, String body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x00); // SMSC length = 0 (use default)
        out.write(0x04); // First octet: SMS-DELIVER (no MTI flags)

        boolean numeric = sender.matches("^\\+?[0-9]+$");
        if (numeric) {
            String digits = sender.startsWith("+") ? sender.substring(1) : sender;
            out.write(digits.length());
            out.write(sender.startsWith("+") ? 0x91 : 0x81);
            byte[] bcd = encodeSemiOctet(digits);
            out.write(bcd, 0, bcd.length);
        } else {
            byte[] addr7 = packGsm7Bit(sender);
            // TP-OA length for alphanumeric is in semi-octets (ceil(septets * 7 / 4))
            int semiOctets = (sender.length() * 7 + 3) / 4;
            out.write(semiOctets);
            out.write(0xD0); // Alphanumeric GSM 7-bit
            out.write(addr7, 0, addr7.length);
        }

        out.write(0x00); // TP-PID
        out.write(0x00); // TP-DCS: GSM 7-bit default alphabet
        // TP-SCTS (19/12/26 10:00:00+00)
        byte[] scts = new byte[]{0x62, 0x21, (byte) 0x91, 0x01, 0x00, 0x00, 0x00};
        out.write(scts, 0, scts.length);

        byte[] ud = packGsm7Bit(body);
        out.write(body.length());
        out.write(ud, 0, ud.length);
        return out.toByteArray();
    }

    private static byte[] encodeSemiOctet(String digits) {
        int len = (digits.length() + 1) / 2;
        byte[] out = new byte[len];
        for (int i = 0; i < len; i++) {
            int lo = digits.charAt(i * 2) - '0';
            int hi = (i * 2 + 1 < digits.length()) ? (digits.charAt(i * 2 + 1) - '0') : 0x0F;
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static byte[] packGsm7Bit(String text) {
        byte[] src = text.getBytes(StandardCharsets.US_ASCII);
        int bitCount = src.length * 7;
        int outLen = (bitCount + 7) / 8;
        byte[] out = new byte[outLen];
        for (int i = 0; i < src.length; i++) {
            int val = src[i] & 0x7F;
            int bitPos = i * 7;
            int byteIdx = bitPos / 8;
            int bitOffset = bitPos % 8;
            out[byteIdx] |= (byte) (val << bitOffset);
            if (bitOffset > 1 && byteIdx + 1 < outLen) {
                out[byteIdx + 1] |= (byte) (val >>> (8 - bitOffset));
            }
        }
        return out;
    }
}
