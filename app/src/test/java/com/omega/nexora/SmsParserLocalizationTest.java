package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Verifies SMS parsing across Bengali and English MFS notifications while keeping
 * API payloads strictly language-neutral and rejecting OTP/PIN/debit/promo SMS.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class SmsParserLocalizationTest {

    @Test
    public void parsesBengaliIncomingBkashNagadRocketSmsWithBanglaDigits() throws Exception {
        String bkashBn = "আপনি ০১৭১২৩৪৫৬৭৮ থেকে ১,৫০০.৫০ টাকা পেয়েছেন। TrxID bn88aa99";
        SmsParser.Payment p1 = SmsParser.parse(bkashBn);
        assertNotNull(p1);
        assertEquals("CREDIT", p1.direction);
        assertEquals("BN88AA99", p1.trx);
        assertEquals(1500.50, p1.amount, 0.001);
        assertEquals("01712345678", p1.from);
        assertTrue(SmsParser.isValidForQueue("bkash", p1));

        String nagadBn = "০১৮৯৮৭৬৫৪৩২ নম্বর থেকে ৳ ৫০০ ক্যাশ ইন হয়েছে। লেনদেন আইডি: NG772211";
        SmsParser.Payment p2 = SmsParser.parse(nagadBn);
        assertNotNull(p2);
        assertEquals("NG772211", p2.trx);
        assertEquals(500.0, p2.amount, 0.001);
        assertEquals("01898765432", p2.from);
        assertTrue(SmsParser.isValidForQueue("nagad", p2));

        // API payload must remain strict English/neutral schema with zero raw Bengali SMS body
        Sms sms = new Sms("s_bn_1", "bKash", bkashBn, 1700000050000L, "bkash",
                p1.trx, p1.amount, p1.from, 1, Sms.OwnershipState.ASSIGNED, "proj_bn", Sms.SYNC_PENDING, 1);
        String seal = IntegritySeal.compute("proj_bn", sms.trx, sms.method, sms.amount, sms.time);
        JSONObject payload = PaymentPayload.buildProjectScoped(sms, "proj_bn", seal);
        assertEquals("BN88AA99", payload.getString("trx"));
        assertEquals("CREDIT", payload.getString("direction"));
        assertEquals("bkash", payload.getString("method"));
        assertFalse(payload.toString().contains("টাকা"));
        assertFalse(payload.toString().contains("পেয়েছেন"));
    }

    @Test
    public void parsesEnglishIncomingPaymentSmsWithInvisibleChars() {
        String raw = "You\u00A0have\u200B received Tk\u00A0750.25 from 01911223344. TrxID en55xy66";
        SmsParser.Payment p = SmsParser.parse(raw);
        assertNotNull(p);
        assertEquals("EN55XY66", p.trx);
        assertEquals(750.25, p.amount, 0.001);
        assertEquals("01911223344", p.from);
    }

    @Test
    public void parsesBengaliDebitsAndRejectsOtpPinFailedAndPromoMessages() {
        assertNull(SmsParser.parse("আপনার বিকাশ ওটিপি 456789। কারো সাথে শেয়ার করবেন না।"));
        assertNull(SmsParser.parse("নগদ পিন কোড রিসেট ভেরিফিকেশন কোড 123456। ৫০০ টাকা পেয়েছেন TrxID AA112233"));

        SmsParser.Payment bnSend = SmsParser.parse("আপনি 01712345678 নম্বরে ৫০০ টাকা পাঠিয়েছেন। TrxID SND99887");
        assertNotNull(bnSend);
        assertEquals("DEBIT", bnSend.direction);
        assertEquals(SmsParser.TX_SEND_MONEY, bnSend.transactionType);
        assertEquals("SND99887", bnSend.trx);

        SmsParser.Payment bnCashOut = SmsParser.parse("ক্যাশ আউট ৫০০ টাকা সফল হয়েছে। TrxID CSH99887");
        assertNotNull(bnCashOut);
        assertEquals("DEBIT", bnCashOut.direction);
        assertEquals(SmsParser.TX_CASH_OUT, bnCashOut.transactionType);
        assertEquals("CSH99887", bnCashOut.trx);

        assertNull(SmsParser.parse("লেনদেন ব্যর্থ হয়েছে। ৫০০ টাকা পাওয়া যায়নি। TrxID FL998877"));
        assertNull(SmsParser.parse("ক্যাশব্যাক অফার! ১০০ টাকা পেয়েছেন TrxID PRM11223"));
    }
}
