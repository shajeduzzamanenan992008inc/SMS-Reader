package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * NexOra-SMS-Reader identity migration regression checks.
 * Pure JVM tests: parser behavior, package identity and Brand integrity data.
 */
public class IdentityMigrationTest {

    @Test
    public void namespaceIsNexOra() {
        assertEquals("com.omega.nexora", IdentityMigrationTest.class.getPackage().getName());
    }

    @Test
    public void providerRecognitionUnchanged() {
        assertEquals("bkash", SmsParser.provider("bKash"));
        assertEquals("nagad", SmsParser.provider("16247-Nagad"));
        assertEquals("rocket", SmsParser.provider("Rocket"));
        assertNull(SmsParser.provider("UnknownBank"));
    }

    @Test
    public void parsesIncomingPaymentSms() {
        SmsParser.Payment p = SmsParser.parse(
                "You have received Tk 1,250.00 from 01712345678. TrxID ABC123XYZ. Your balance is Tk 5000.");
        assertNotNull(p);
        assertEquals("ABC123XYZ", p.trx);
        assertEquals(1250.0, p.amount, 0.001);
        assertEquals("01712345678", p.from);
    }

    @Test
    public void normalizesBengaliDigitsAndZeroWidth() {
        String body = "You have received Tk \u09E7\u09E8\u09E9. \u200BTrxID XYZ12345";
        SmsParser.Payment p = SmsParser.parse(body);
        assertNotNull(p);
        assertEquals(123.0, p.amount, 0.001);
        assertEquals("XYZ12345", p.trx);
    }

    @Test
    public void nonPaymentMessagesAreIgnored() {
        assertNull(SmsParser.parse("Your OTP is 123456 for bKash"));
        assertFalse(SmsParser.normalize(null).contains("x"));
    }

    /**
     * The encrypted Brand credit line is bound to the application package name.
     * These constants must stay in sync with Brand.java.
     */
    @Test
    public void brandCreditDecryptsOnlyForNexOraPackage() throws Exception {
        String salt = "NEXORA::SMS::READER::v1";
        String iv = "83ij8Di3/TWWye3h";
        String ct = "WirE5ROliwQ9mOIHwx4n8qVqrj5Lz1GSDLK3eL1a/z23GBWI/aso2YQfLIKN";
        String expected = "Powered by Shajeduzzaman Enan";

        String decrypted = decrypt("com.omega.nexora", salt, iv, ct);
        assertEquals(expected, decrypted);
        assertTrue(sha256Hex(decrypted).startsWith("8a734473234f06c8"));

        String wrongPkg = decrypt("com.ishan.sms", salt, iv, ct);
        assertTrue(wrongPkg == null || !expected.equals(wrongPkg));
    }

    private static String decrypt(String pkg, String salt, String ivB64, String ctB64) throws Exception {
        try {
            byte[] key = MessageDigest.getInstance("SHA-256")
                    .digest((pkg + salt).getBytes(StandardCharsets.UTF_8));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, java.util.Base64.getDecoder().decode(ivB64)));
            return new String(c.doFinal(java.util.Base64.getDecoder().decode(ctB64)),
                    StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static String sha256Hex(String s) throws Exception {
        byte[] b = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
