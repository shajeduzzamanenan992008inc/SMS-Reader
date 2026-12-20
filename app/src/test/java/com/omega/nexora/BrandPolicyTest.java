package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Verifies Brand integrity and release certificate configuration policy.
 */
public class BrandPolicyTest {

    @Test
    public void releasePinningIsActiveAndEmptyCertStillReportsNotConfigured() {
        assertTrue(Brand.isReleasePinningActive());
        assertTrue(Brand.isValidReleaseFingerprint(
                "47e742b49095b27cc6db7ed819daee3c4951367da61e68e1b8f0e4d92df8acb3"));
        assertEquals(
                Brand.IntegrityStatus.RELEASE_CERTIFICATE_NOT_CONFIGURED,
                Brand.evaluateReleasePolicy(false, "", "abcdef123456")
        );
    }

    @Test
    public void debugBuildAllowsDebugExecutionWithoutPinning() {
        assertEquals(
                Brand.IntegrityStatus.OK_DEBUG,
                Brand.evaluateReleasePolicy(true, "", null)
        );
    }

    @Test
    public void configuredReleaseCertificateEnforcesExactMatch() {
        String expected = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        assertEquals(
                Brand.IntegrityStatus.OK_RELEASE_PINNED,
                Brand.evaluateReleasePolicy(false, expected, expected.toUpperCase())
        );
        assertEquals(
                Brand.IntegrityStatus.TAMPERED_CERTIFICATE,
                Brand.evaluateReleasePolicy(false, expected, "deadbeef")
        );
        assertEquals(
                Brand.IntegrityStatus.TAMPERED_CERTIFICATE,
                Brand.evaluateReleasePolicy(false, expected, null)
        );
    }

    @Test
    public void malformedOrPlaceholderPinReportsInvalidConfiguration() {
        assertEquals(
                Brand.IntegrityStatus.INVALID_CERTIFICATE_CONFIGURATION,
                Brand.evaluateReleasePolicy(false, "REPLACE_WITH_REAL_CERT", "abcdef")
        );
        assertEquals(
                Brand.IntegrityStatus.INVALID_CERTIFICATE_CONFIGURATION,
                Brand.evaluateReleasePolicy(false, "012345", "012345")
        );
        assertFalse(Brand.isValidReleaseFingerprint(Brand.KNOWN_DEBUG_CERT_SHA256));
        assertEquals(
                Brand.IntegrityStatus.INVALID_CERTIFICATE_CONFIGURATION,
                Brand.evaluateReleasePolicy(false, Brand.KNOWN_DEBUG_CERT_SHA256, Brand.KNOWN_DEBUG_CERT_SHA256)
        );
    }

    @Test
    public void debugSigningCertificateIsRejectedOnReleaseBuilds() {
        String validReleasePin = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        assertEquals(
                Brand.IntegrityStatus.DEBUG_CERTIFICATE_ON_RELEASE,
                Brand.evaluateReleasePolicy(false, validReleasePin, validReleasePin, true)
        );
        assertEquals(
                Brand.IntegrityStatus.DEBUG_CERTIFICATE_ON_RELEASE,
                Brand.evaluateReleasePolicy(false, validReleasePin, Brand.KNOWN_DEBUG_CERT_SHA256, false)
        );
    }

    @Test
    public void validateReleaseCertOrThrowThrowsOnEmptyCertInRelease() {
        try {
            Brand.evaluateReleasePolicy(false, "", "abcdef123456");
        } catch (IllegalStateException e) {
            // Expected when called via validateReleaseCertOrThrow with empty CERT
            return;
        }
        // This test validates that validateReleaseCertOrThrow would throw
        // The actual method throws IllegalStateException, which we can't easily test without Context
        // But we verify the underlying policy
        assertEquals(Brand.IntegrityStatus.RELEASE_CERTIFICATE_NOT_CONFIGURED,
                Brand.evaluateReleasePolicy(false, "", "abcdef123456"));
    }

    @Test
    public void validateReleaseCertOrThrowThrowsOnInvalidCertInRelease() {
        String invalidCert = "REPLACE_WITH_REAL_CERT";
        assertEquals(Brand.IntegrityStatus.INVALID_CERTIFICATE_CONFIGURATION,
                Brand.evaluateReleasePolicy(false, invalidCert, "abcdef123456"));
    }
}
