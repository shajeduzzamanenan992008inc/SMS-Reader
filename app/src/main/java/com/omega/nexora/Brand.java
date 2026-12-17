package com.omega.nexora;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * NexOra-SMS-Reader - © Shajeduzzaman Enan - OMEGA Future Experience
 *
 * Branding credit verification + explicit certificate integrity diagnostics.
 * If CERT is empty in a non-debuggable (release) build, status fails closed with
 * RELEASE_CERTIFICATE_NOT_CONFIGURED rather than silently claiming pinning is active.
 */
public final class Brand {
    private Brand() {}

    public static final String CODE_RELEASE_CERT_MISSING = "RELEASE_CERTIFICATE_NOT_CONFIGURED";

    public enum IntegrityStatus {
        OK_DEBUG,
        OK_RELEASE_PINNED,
        RELEASE_CERTIFICATE_NOT_CONFIGURED,
        TAMPERED_CREDIT,
        TAMPERED_CERTIFICATE
    }

    private static final String SALT = "NEXORA::SMS::READER::v1";
    private static final String IV = "88EzNBe5e5a/ElpW2JDBBg==";
    private static final String CT = "VD5y5TR7Oxf8lVBnxvP6qqpdv3s3+SfQJU9DJRFXNKc=";
    private static final String H1 = "8a734473234f06c8";
    private static final String H2 = "830768120df3f517";
    private static final String H3 = "aa08540e83ebc533";
    private static final String H4 = "788ea630d077536a";

    /** Production release certificate SHA-256 (lowercase hex, no colons). Empty = not configured. */
    private static final String CERT = "";

    public static boolean isReleasePinningActive() {
        return !CERT.isEmpty();
    }

    /** The decrypted credit line, or null if tampered with. */
    public static String text(Context ctx) {
        try {
            byte[] key = MessageDigest.getInstance("SHA-256")
                    .digest((ctx.getPackageName() + SALT).getBytes(StandardCharsets.UTF_8));
            Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new IvParameterSpec(Base64.decode(IV, Base64.NO_WRAP)));
            String s = new String(c.doFinal(Base64.decode(CT, Base64.NO_WRAP)), StandardCharsets.UTF_8);
            String h = hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
            return h.equals(H1 + H2 + H3 + H4) ? s : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static IntegrityStatus status(Context ctx) {
        if (text(ctx) == null) {
            return IntegrityStatus.TAMPERED_CREDIT;
        }
        boolean isDebuggable = (ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        String signerSha256 = readSigningCertSha256(ctx);
        return evaluateReleasePolicy(isDebuggable, CERT, signerSha256);
    }

    /** Pure policy evaluator for release vs debug certificate integrity checks. */
    static IntegrityStatus evaluateReleasePolicy(boolean isDebuggable, String configuredCertSha256, String actualCertSha256) {
        if (isDebuggable) {
            return IntegrityStatus.OK_DEBUG;
        }
        if (configuredCertSha256 == null || configuredCertSha256.trim().isEmpty()) {
            return IntegrityStatus.RELEASE_CERTIFICATE_NOT_CONFIGURED;
        }
        if (actualCertSha256 == null || !actualCertSha256.equalsIgnoreCase(configuredCertSha256.trim())) {
            return IntegrityStatus.TAMPERED_CERTIFICATE;
        }
        return IntegrityStatus.OK_RELEASE_PINNED;
    }

    public static boolean valid(Context ctx) {
        IntegrityStatus st = status(ctx);
        return st == IntegrityStatus.OK_DEBUG || st == IntegrityStatus.OK_RELEASE_PINNED;
    }

    @SuppressWarnings("deprecation")
    private static String readSigningCertSha256(Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            Signature sig = null;
            if (Build.VERSION.SDK_INT >= 28) {
                android.content.pm.SigningInfo si = pm.getPackageInfo(ctx.getPackageName(),
                        PackageManager.GET_SIGNING_CERTIFICATES).signingInfo;
                if (si != null && si.getApkContentsSigners().length > 0) sig = si.getApkContentsSigners()[0];
            } else {
                Signature[] sigs = pm.getPackageInfo(ctx.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
                if (sigs != null && sigs.length > 0) sig = sigs[0];
            }
            if (sig == null) return null;
            return hex(MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()));
        } catch (Exception e) {
            return null;
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
