package com.omega.nexora;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Locale;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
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
    public static final String CODE_INVALID_CERT_CONFIG = "INVALID_CERTIFICATE_CONFIGURATION";
    public static final String CODE_DEBUG_CERT_ON_RELEASE = "DEBUG_CERTIFICATE_ON_RELEASE";

    /** Known workspace Android Debug certificate SHA-256; never valid as a production release pin. */
    static final String KNOWN_DEBUG_CERT_SHA256 =
            "3938601903479982d86ea8b5b3b94c13ee0df3e96bd63ab3ea4ee4c885a3113c";

    private static final Pattern SHA256_HEX_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");

    public enum IntegrityStatus {
        OK_DEBUG,
        OK_RELEASE_PINNED,
        RELEASE_CERTIFICATE_NOT_CONFIGURED,
        INVALID_CERTIFICATE_CONFIGURATION,
        DEBUG_CERTIFICATE_ON_RELEASE,
        TAMPERED_CREDIT,
        TAMPERED_CERTIFICATE
    }

    private static final class CertInfo {
        final String sha256;
        final boolean isAndroidDebugDn;

        CertInfo(String sha256, boolean isAndroidDebugDn) {
            this.sha256 = sha256;
            this.isAndroidDebugDn = isAndroidDebugDn;
        }
    }

    private static final String SALT = "NEXORA::SMS::READER::v1";
    private static final String IV = "83ij8Di3/TWWye3h";
    private static final String CT = "WirE5ROliwQ9mOIHwx4n8qVqrj5Lz1GSDLK3eL1a/z23GBWI/aso2YQfLIKN";
    private static final String H1 = "8a734473234f06c8";
    private static final String H2 = "830768120df3f517";
    private static final String H3 = "aa08540e83ebc533";
    private static final String H4 = "788ea630d077536a";

    /** Production release certificate SHA-256 (lowercase hex, no colons).
     * Normalized from: 47:E7:42:B4:90:95:B2:7C:C6:DB:7E:D8:19:DA:EE:3C:49:51:36:7D:A6:1E:68:E1:B8:F0:E4:D9:2D:F8:AC:B3 */
    private static final String CERT =
            "47e742b49095b27cc6db7ed819daee3c4951367da61e68e1b8f0e4d92df8acb3";

    /** Validates that CERT is configured for release builds. Call during app startup. */
    public static void validateReleaseCertOrThrow(Context ctx) {
        boolean isDebuggable = (ctx.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (!isDebuggable) {
            if (CERT == null || CERT.trim().isEmpty()) {
                throw new IllegalStateException("RELEASE_CERTIFICATE_NOT_CONFIGURED: Brand.CERT must be configured with release certificate SHA-256 for production builds. Run `keytool -list -v -keystore <release.keystore> -alias <alias>` and set Brand.CERT.");
            }
            if (!isValidReleaseFingerprint(CERT)) {
                throw new IllegalStateException("INVALID_CERTIFICATE_CONFIGURATION: Brand.CERT contains invalid or debug certificate fingerprint.");
            }
        }
    }

    public static boolean isReleasePinningActive() {
        return isValidReleaseFingerprint(CERT);
    }

    static boolean isValidReleaseFingerprint(String configuredCertSha256) {
        if (configuredCertSha256 == null) return false;
        String trimmed = configuredCertSha256.trim().toLowerCase(Locale.ROOT);
        if (!SHA256_HEX_PATTERN.matcher(trimmed).matches()) return false;
        return !KNOWN_DEBUG_CERT_SHA256.equals(trimmed);
    }

    /** The decrypted credit line, or null if tampered with. */
    public static String text(Context ctx) {
        try {
            byte[] key = MessageDigest.getInstance("SHA-256")
                    .digest((ctx.getPackageName() + SALT).getBytes(StandardCharsets.UTF_8));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(128, Base64.decode(IV, Base64.NO_WRAP)));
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
        CertInfo info = readSigningCertInfo(ctx);
        return evaluateReleasePolicy(isDebuggable, CERT, info.sha256, info.isAndroidDebugDn);
    }

    /** Pure policy evaluator for release vs debug certificate integrity checks. */
    static IntegrityStatus evaluateReleasePolicy(boolean isDebuggable, String configuredCertSha256, String actualCertSha256) {
        return evaluateReleasePolicy(isDebuggable, configuredCertSha256, actualCertSha256, false);
    }

    /** Pure policy evaluator rejecting empty/malformed release pins and debug certificates on release builds. */
    static IntegrityStatus evaluateReleasePolicy(
            boolean isDebuggable,
            String configuredCertSha256,
            String actualCertSha256,
            boolean actualIsDebugCert) {
        if (isDebuggable) {
            return IntegrityStatus.OK_DEBUG;
        }
        if (configuredCertSha256 == null || configuredCertSha256.trim().isEmpty()) {
            return IntegrityStatus.RELEASE_CERTIFICATE_NOT_CONFIGURED;
        }
        String expected = configuredCertSha256.trim().toLowerCase(Locale.ROOT);
        if (!isValidReleaseFingerprint(expected)) {
            return IntegrityStatus.INVALID_CERTIFICATE_CONFIGURATION;
        }
        if (actualIsDebugCert || (actualCertSha256 != null && KNOWN_DEBUG_CERT_SHA256.equalsIgnoreCase(actualCertSha256.trim()))) {
            return IntegrityStatus.DEBUG_CERTIFICATE_ON_RELEASE;
        }
        if (actualCertSha256 == null || !actualCertSha256.trim().equalsIgnoreCase(expected)) {
            return IntegrityStatus.TAMPERED_CERTIFICATE;
        }
        return IntegrityStatus.OK_RELEASE_PINNED;
    }

    public static boolean valid(Context ctx) {
        IntegrityStatus st = status(ctx);
        return st == IntegrityStatus.OK_DEBUG || st == IntegrityStatus.OK_RELEASE_PINNED;
    }

    @SuppressWarnings("deprecation")
    private static CertInfo readSigningCertInfo(Context ctx) {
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
            if (sig == null) return new CertInfo(null, false);
            byte[] encoded = sig.toByteArray();
            String sha256 = hex(MessageDigest.getInstance("SHA-256").digest(encoded));
            boolean isDebugDn = false;
            try {
                X509Certificate x509 = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(encoded));
                String dn = x509.getSubjectX500Principal().getName();
                if (dn != null && dn.toLowerCase(Locale.ROOT).contains("cn=android debug")) {
                    isDebugDn = true;
                }
            } catch (Exception ignored) { }
            return new CertInfo(sha256, isDebugDn);
        } catch (Exception e) {
            return new CertInfo(null, false);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
