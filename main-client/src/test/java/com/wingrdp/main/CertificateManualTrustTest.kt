package com.wingrdp.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificateManualTrustTest {

    private val pin = "a".repeat(64)
    private val otherPin = "b".repeat(64)

    private fun review(
        reasons: Int = CertificateRejection.REASON_HOST_MISMATCH,
        fingerprint: String = pin,
    ) = CertificateRejection(
        host = "server.example",
        port = 3389,
        fingerprint = fingerprint,
        subject = "CN=server.example",
        issuer = "CN=server.example",
        notBefore = "2025-01-01 00:00:00 UTC",
        notAfter = "2027-01-01 00:00:00 UTC",
        flags = 0,
        reasons = reasons,
    )

    @Test
    fun copyingRequiresTheRiskAcknowledgment() {
        val trust = CertificateManualTrust(review())
        assertNull(trust.copyFingerprint())
        trust.setAcknowledged(true)
        assertEquals(pin, trust.copyFingerprint())
    }

    @Test
    fun copyingMarksTheApprovalAsManual() {
        val trust = CertificateManualTrust(review())
        trust.setAcknowledged(true)
        assertEquals(CertificateManualTrust.Match.INDEPENDENT, trust.matchFor(pin))
        trust.copyFingerprint()
        assertTrue(trust.copiedFromDialog)
        assertEquals(CertificateManualTrust.Match.MANUAL, trust.matchFor(pin))
    }

    @Test
    fun wrongFingerprintNeverMatches() {
        val trust = CertificateManualTrust(review())
        trust.setAcknowledged(true)
        trust.copyFingerprint()
        assertEquals(CertificateManualTrust.Match.NONE, trust.matchFor(otherPin))
        assertEquals(CertificateManualTrust.Match.NONE, trust.matchFor(""))
    }

    @Test
    fun hardFailuresCannotBeCopiedEvenAfterAcknowledgment() {
        val trust = CertificateManualTrust(review(CertificateRejection.REASON_EXPIRED))
        trust.setAcknowledged(true)
        assertNull(trust.copyFingerprint())
        assertEquals(CertificateManualTrust.Match.NONE, trust.matchFor(pin))
    }

    @Test
    fun aNewDialogStartsWithNoAcknowledgmentOrCopyState() {
        val first = CertificateManualTrust(review())
        first.setAcknowledged(true)
        first.copyFingerprint()
        val second = CertificateManualTrust(review())
        assertFalse(second.acknowledged)
        assertFalse(second.copiedFromDialog)
        assertNull(second.copyFingerprint())
    }

    @Test
    fun uncheckingDoesNotEraseThatTheValueWasCopied() {
        val trust = CertificateManualTrust(review())
        trust.setAcknowledged(true)
        trust.copyFingerprint()
        trust.setAcknowledged(false)
        assertTrue(trust.copiedFromDialog)
        assertEquals(CertificateManualTrust.Match.MANUAL, trust.matchFor(pin))
    }
}
