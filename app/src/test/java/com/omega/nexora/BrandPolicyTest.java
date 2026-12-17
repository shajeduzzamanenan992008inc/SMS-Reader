package com.omega.nexora;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

/**
 * Verifies Brand integrity and release certificate configuration policy.
 */
public class BrandPolicyTest {

    @Test
    public void releasePinningExplicitlyReportsNotConfiguredWhenCertEmpty() {
        assertFalse(Brand.isReleasePinningActive());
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
}
