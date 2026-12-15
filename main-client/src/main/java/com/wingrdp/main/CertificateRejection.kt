package com.wingrdp.main

/**
 * Details of a server certificate that FreeRDP could not verify.
 *
 * The native callback fills this from the certificate itself, not from user
 * input. [canTrust] still refuses to turn a pin into a blanket bypass: an
 * invalid validity period or a redirected/gateway connection can never be
 * approved by pinning. A name mismatch may be approved only after the user
 * confirms the exact SHA-256 through a separate trusted channel, because IP,
 * VPN and alias connections commonly present a certificate for another name.
 */
data class CertificateRejection(
    val host: String,
    val port: Int,
    val fingerprint: String,
    val subject: String,
    val issuer: String,
    val notBefore: String,
    val notAfter: String,
    val flags: Int,
    val reasons: Int,
) {
    val normalizedFingerprint: String
        get() = CertificateTrust.normalizeFingerprint(fingerprint).orEmpty()

    val hostnameMismatch: Boolean get() = has(REASON_HOST_MISMATCH)
    val expired: Boolean get() = has(REASON_EXPIRED)
    val notYetValid: Boolean get() = has(REASON_NOT_YET_VALID)
    val pinMismatch: Boolean get() = has(REASON_PIN_MISMATCH)
    val endpointMismatch: Boolean get() = has(REASON_ENDPOINT_MISMATCH)
    val redirected: Boolean get() = has(REASON_REDIRECT)
    val gateway: Boolean get() = has(REASON_GATEWAY)
    val legacy: Boolean get() = has(REASON_LEGACY)
    val unparsed: Boolean get() = has(REASON_UNPARSED)
    val timeInvalid: Boolean get() = has(REASON_TIME_INVALID)
    val unverifiedChain: Boolean get() = has(REASON_UNVERIFIED)

    /**
     * True when this exact endpoint and certificate may be confirmed after an
     * explicit fingerprint comparison. A name mismatch is allowed here, but it
     * is never hidden: the UI keeps showing the warning and requires the user to
     * enter the offered SHA-256 instead of accepting the displayed value.
     */
    val canTrust: Boolean
        get() = normalizedFingerprint.isNotEmpty() &&
            !expired && !notYetValid && !endpointMismatch &&
            !redirected && !gateway && !legacy && !unparsed && !timeInvalid

    /** True only when [input] is the exact offered SHA-256 (separators allowed). */
    fun confirmsFingerprint(input: String): Boolean {
        val normalized = CertificateTrust.normalizeFingerprint(input) ?: return false
        return normalizedFingerprint.isNotEmpty() && normalized == normalizedFingerprint
    }

    fun changedFrom(previousFingerprint: String?): Boolean {
        val previous = previousFingerprint
            ?.let { CertificateTrust.normalizeFingerprint(it) }
            ?: return false
        return previous != normalizedFingerprint
    }

    fun endpoint(): String = formatEndpoint(host, port)

    private fun has(reason: Int): Boolean = reasons and reason != 0

    companion object {
        // Must match the CERT_REJECT_* bits in wingrdp.c.
        const val REASON_HOST_MISMATCH = 1 shl 0
        const val REASON_EXPIRED = 1 shl 1
        const val REASON_NOT_YET_VALID = 1 shl 2
        const val REASON_CHANGED = 1 shl 3
        const val REASON_PIN_MISMATCH = 1 shl 4
        const val REASON_ENDPOINT_MISMATCH = 1 shl 5
        const val REASON_REDIRECT = 1 shl 6
        const val REASON_GATEWAY = 1 shl 7
        const val REASON_LEGACY = 1 shl 8
        const val REASON_UNPARSED = 1 shl 9
        const val REASON_TIME_INVALID = 1 shl 10
        const val REASON_UNVERIFIED = 1 shl 11

        fun formatEndpoint(host: String, port: Int): String =
            if (':' in host && !host.startsWith("[")) "[$host]:$port" else "$host:$port"
    }
}
