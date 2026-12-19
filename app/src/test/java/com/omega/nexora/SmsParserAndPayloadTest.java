package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Verifies raw SMS privacy boundaries in SmsParser and strict contract
 * sanitization in PaymentPayload.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class SmsParserAndPayloadTest {

    @Test
    public void rejectsOtpPinAuthCodesAndLoginAlerts() {
        assertNull(SmsParser.parse("Your bKash OTP is 123456. Do not share with anyone."));
        assertNull(SmsParser.parse("Nagad PIN reset verification code 654321. You have received Tk 100 TrxID ABC12345"));
        assertNull(SmsParser.parse("Security Alert: New device login detected on your Rocket account. Auth code: 998811"));
        assertNull(SmsParser.parse("One-time password 887766 for transaction approval."));
    }

    @Test
    public void parsesSupportedDebitsAndRejectsFailedReversedAndPromotionalMessages() {
        SmsParser.Payment sendMoney = SmsParser.parse("You have sent Tk 1,000.00 to 01712345678. TrxID SND12345");
        assertNotNull(sendMoney);
        assertEquals("DEBIT", sendMoney.direction);
        assertEquals(SmsParser.TX_SEND_MONEY, sendMoney.transactionType);
        assertEquals("SND12345", sendMoney.trx);
        assertEquals(1000.00, sendMoney.amount, 0.001);

        SmsParser.Payment cashOut = SmsParser.parse("Cash Out Tk 500.00 to 01812345678 successful. TrxID CSH12345");
        assertNotNull(cashOut);
        assertEquals("DEBIT", cashOut.direction);
        assertEquals(SmsParser.TX_CASH_OUT, cashOut.transactionType);
        assertEquals("CSH12345", cashOut.trx);

        assertNull(SmsParser.parse("Payment failed. You have received Tk 0.00 TrxID FAIL1234"));
        assertNull(SmsParser.parse("Your transaction TrxID REV12345 was reversed. Tk 300.00"));
        assertNull(SmsParser.parse("You have received a special cashback offer of Tk 100! TrxID PROMO123"));
        assertNull(SmsParser.parse("Mobile Recharge Tk 50 successful. TrxID RCH12345"));
    }

    @Test
    public void rejectsConflictingOrDirectionlessTransactionClassification() {
        assertNull(SmsParser.parse(
                "You have received Tk 100.00 from 01712345678 and sent Tk 50.00 to 01812345678. TrxID MIX12345"));
        assertNull(SmsParser.parse("Transaction confirmation Tk 100.00 TrxID CONF12345"));
    }

    @Test
    public void acceptsValidIncomingCreditAndBuildsSanitizedPayload() throws Exception {
        String raw = "You have received Tk 2,450.50 from 01712345678. TrxID ab12cd34. Ref: SECRET_RAW_TEXT";
        SmsParser.Payment p = SmsParser.parse(raw);
        assertNotNull(p);
        assertEquals("CREDIT", p.direction);
        assertEquals("AB12CD34", p.trx);
        assertEquals(2450.50, p.amount, 0.001);
        assertTrue(SmsParser.isValidForQueue("bkash", p));

        Sms sms = new Sms("s1", "bKash", raw, 1700000000000L, "bkash",
                p.trx, p.amount, p.from, 1, Sms.OwnershipState.ASSIGNED, "proj_alpha", Sms.SYNC_PENDING, 1);

        String seal = IntegritySeal.compute("proj_alpha", sms.trx, sms.method, sms.amount, sms.time);
        JSONObject payload = PaymentPayload.buildProjectScoped(sms, "proj_alpha", seal);

        assertEquals("AB12CD34", payload.getString("trx"));
        assertEquals("bkash", payload.getString("method"));
        assertEquals(2450.50, payload.getDouble("amount"), 0.001);
        assertEquals(1700000000000L, payload.getLong("receivedAt"));
        assertEquals(false, payload.getBoolean("used"));
        assertEquals("proj_alpha", payload.getString("projectId"));
        assertEquals(seal, payload.getString("integritySeal"));
        assertEquals("CREDIT", payload.getString("direction"));
        assertEquals("01712345678", payload.getString("sender"));

        assertFalse(payload.has("body"));
        assertFalse(payload.has("sms_body"));
        assertFalse(payload.has("raw_body"));
        assertFalse(payload.has("message"));
        assertFalse(payload.has("otp"));
        assertFalse(payload.has("pin"));
        assertFalse(payload.has("time"));
        assertFalse(payload.toString().contains("SECRET_RAW_TEXT"));
    }

    @Test
    public void paymentPayloadRejectsUnassignedCrossProjectAndForbiddenKeys() throws Exception {
        Sms unassigned = new Sms("s2", "bKash", "raw", 1700000000000L, "bkash",
                "TRX99887", 100.0, "01712345678", 1, Sms.OwnershipState.AMBIGUOUS, "", Sms.SYNC_PENDING, 2);
        assertThrows(IllegalArgumentException.class,
                () -> PaymentPayload.buildProjectScoped(unassigned, "proj_a", "0123456789abcdef"));

        Sms assignedA = new Sms("s3", "bKash", "raw", 1700000000000L, "bkash",
                "TRX99888", 100.0, "01712345678", 1, Sms.OwnershipState.ASSIGNED, "proj_a", Sms.SYNC_PENDING, 1);
        assertThrows(IllegalArgumentException.class,
                () -> PaymentPayload.buildProjectScoped(assignedA, "proj_b", "0123456789abcdef"));
        assertThrows(IllegalArgumentException.class,
                () -> PaymentPayload.buildProjectScoped(assignedA, "proj_a", "short"));

        JSONObject bad = new JSONObject().put("trx", "TRX12345").put("sms_body", "secret");
        assertThrows(SecurityException.class, () -> PaymentPayload.assertNoForbiddenKeys(bad));
        JSONObject badOtp = new JSONObject().put("otp", "123456");
        assertThrows(SecurityException.class, () -> PaymentPayload.assertNoForbiddenKeys(badOtp));
    }
}
