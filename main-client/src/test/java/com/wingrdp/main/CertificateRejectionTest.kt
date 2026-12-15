package com.wingrdp.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificateRejectionTest {

    private val pin = "a".repeat(64)
    private val otherPin = "b".repeat(64)

    private fun rejection(
        reasons: Int,
        fingerprint: String = pin,
        flags: Int = 0,
    ) = CertificateRejection(
        host = "server.example",
        port = 3389,
        fingerprint = fingerprint,
        subject = "CN=server.example",
        issuer = "CN=server.example",
        notBefore = "2025-01-01 00:00:00 UTC",
        notAfter = "2027-01-01 00:00:00 UTC",
        flags = flags,
        reasons = reasons,
    )

    @Test
    fun untrustedButWellFormedCertificateCanBeExplicitlyPinned() {
        val review = rejection(CertificateRejection.REASON_UNVERIFIED)
        assertTrue(review.unverifiedChain)
        assertTrue(review.canTrust)
    }

    @Test
    fun hostnameMismatchCanBePinnedAfterExplicitReview() {
        val review = rejection(CertificateRejection.REASON_HOST_MISMATCH)
        assertTrue(review.hostnameMismatch)
        assertTrue(review.canTrust)
    }

    @Test
    fun selfSignedCertificateWithHostnameMismatchCanBePinned() {
        val review = rejection(
            CertificateRejection.REASON_HOST_MISMATCH or
                CertificateRejection.REASON_UNVERIFIED,
        )
        assertTrue(review.hostnameMismatch)
        assertTrue(review.unverifiedChain)
        assertTrue(review.canTrust)
    }

    @Test
    fun hostnameMismatchDoesNotOverrideExpiryOrOtherHardFailures() {
        assertFalse(
            rejection(
                CertificateRejection.REASON_HOST_MISMATCH or
                    CertificateRejection.REASON_EXPIRED,
            ).canTrust,
        )
        assertFalse(
            rejection(
                CertificateRejection.REASON_HOST_MISMATCH or
                    CertificateRejection.REASON_ENDPOINT_MISMATCH,
            ).canTrust,
        )
        assertFalse(
            rejection(
                CertificateRejection.REASON_HOST_MISMATCH or
                    CertificateRejection.REASON_REDIRECT,
            ).canTrust,
        )
    }

    @Test
    fun onlyTheExactEnteredFingerprintConfirmsTheCertificate() {
        val review = rejection(CertificateRejection.REASON_HOST_MISMATCH)
        assertTrue(review.confirmsFingerprint(pin))
        assertTrue(review.confirmsFingerprint(pin.uppercase().chunked(2).joinToString(":")))
        assertFalse(review.confirmsFingerprint(""))
        assertFalse(review.confirmsFingerprint("not-a-fingerprint"))
        assertFalse(review.confirmsFingerprint(otherPin))
    }

    @Test
    fun expiredCertificateIsNeverBypassedByAPin() {
        val review = rejection(CertificateRejection.REASON_EXPIRED)
        assertTrue(review.expired)
        assertFalse(review.canTrust)
    }

    @Test
    fun notYetValidCertificateIsNeverBypassedByAPin() {
        assertFalse(rejection(CertificateRejection.REASON_NOT_YET_VALID).canTrust)
    }

    @Test
    fun unknownValidityPeriodIsNeverBypassedByAPin() {
        assertFalse(rejection(CertificateRejection.REASON_TIME_INVALID).canTrust)
    }

    @Test
    fun redirectedGatewayAndLegacyConnectionsAreNotTrustable() {
        assertFalse(rejection(CertificateRejection.REASON_REDIRECT).canTrust)
        assertFalse(rejection(CertificateRejection.REASON_GATEWAY).canTrust)
        assertFalse(rejection(CertificateRejection.REASON_LEGACY).canTrust)
    }

    @Test
    fun endpointMismatchAndUnparsedCertificateAreNotTrustable() {
        assertFalse(rejection(CertificateRejection.REASON_ENDPOINT_MISMATCH).canTrust)
        assertFalse(rejection(CertificateRejection.REASON_UNPARSED).canTrust)
    }

    @Test
    fun invalidFingerprintIsNotTrustable() {
        assertFalse(rejection(CertificateRejection.REASON_UNVERIFIED, fingerprint = "").canTrust)
        assertFalse(rejection(CertificateRejection.REASON_UNVERIFIED, fingerprint = "xyz").canTrust)
    }

    @Test
    fun aChangedCertificateIsDetectedAgainstTheSavedPin() {
        val review = rejection(
            CertificateRejection.REASON_PIN_MISMATCH,
            fingerprint = otherPin,
        )
        assertTrue(review.pinMismatch)
        assertTrue(review.changedFrom(pin))
        assertFalse(review.changedFrom(otherPin))
        assertFalse(review.changedFrom(null))
        // A changed certificate still requires an explicit decision.
        assertTrue(review.canTrust)
    }

    @Test
    fun aHardFailureStillBlocksTrustWhenOtherReasonsArePresent() {
        val review = rejection(
            CertificateRejection.REASON_UNVERIFIED or CertificateRejection.REASON_EXPIRED,
        )
        assertTrue(review.unverifiedChain)
        assertTrue(review.expired)
        assertFalse(review.canTrust)
    }

    @Test
    fun endpointFormattingCoversIpv4HostnamesAndIpv6() {
        assertEquals("server.example:3389", CertificateRejection.formatEndpoint("server.example", 3389))
        assertEquals("192.168.10.20:3390", CertificateRejection.formatEndpoint("192.168.10.20", 3390))
        assertEquals("[::1]:3389", CertificateRejection.formatEndpoint("::1", 3389))
        assertEquals("[::1]:3389", CertificateRejection.formatEndpoint("[::1]", 3389))
    }
}
