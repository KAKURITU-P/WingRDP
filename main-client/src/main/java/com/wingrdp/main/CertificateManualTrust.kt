package com.wingrdp.main

/**
 * Dialog-local state for the optional manual-trust path.
 *
 * A new instance is created for every certificate dialog, so the
 * acknowledgment and the "copied from this dialog" flag never survive
 * reopening. Copying is allowed only after acknowledgment, and a copied value
 * is reported as manual trust rather than independent verification.
 */
internal class CertificateManualTrust(private val review: CertificateRejection) {

    enum class Match { NONE, INDEPENDENT, MANUAL }

    var acknowledged: Boolean = false
        private set

    var copiedFromDialog: Boolean = false
        private set

    fun setAcknowledged(value: Boolean) {
        acknowledged = value
    }

    /** Returns the fingerprint to copy, or null while copying is not allowed. */
    fun copyFingerprint(): String? {
        if (!acknowledged || !review.canTrust) return null
        val fingerprint = review.normalizedFingerprint
        if (fingerprint.isEmpty()) return null
        copiedFromDialog = true
        return fingerprint
    }

    fun matchFor(enteredFingerprint: String): Match = when {
        // Keep this safe on its own, not only because the UI hides the button.
        !review.canTrust || !review.confirmsFingerprint(enteredFingerprint) -> Match.NONE
        copiedFromDialog -> Match.MANUAL
        else -> Match.INDEPENDENT
    }
}
