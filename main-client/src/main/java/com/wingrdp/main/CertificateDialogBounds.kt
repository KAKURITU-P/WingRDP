package com.wingrdp.main

/**
 * Pure sizing rules for the certificate review dialog, kept testable off-device.
 *
 * The dialog must never grow beyond the visible window (landscape LG WING,
 * small multi-window, or an open IME). The scroll area additionally reserves
 * room for the title and the fixed button panel.
 */
internal object CertificateDialogBounds {

    data class Size(val width: Int, val height: Int)

    private const val MAX_WIDTH_DP = 640f
    private const val MAX_HEIGHT_DP = 680f
    private const val MARGIN_DP = 16f
    private const val HEIGHT_FRACTION = 0.92f
    private const val RESERVED_DP = 132f

    fun dialog(frameWidth: Int, frameHeight: Int, density: Float): Size {
        if (frameWidth <= 0 || frameHeight <= 0 || density <= 0f) return Size(0, 0)
        val margin = (MARGIN_DP * density).toInt()
        val width = (frameWidth - margin * 2)
            .coerceAtLeast(1)
            .coerceAtMost((MAX_WIDTH_DP * density).toInt())
            .coerceAtMost(frameWidth)
        val height = (frameHeight * HEIGHT_FRACTION).toInt()
            .coerceAtLeast(1)
            .coerceAtMost((MAX_HEIGHT_DP * density).toInt())
            .coerceAtMost(frameHeight)
        return Size(width, height)
    }

    /** Height available to the scrolling certificate content. */
    fun scroll(frameHeight: Int, density: Float): Int {
        if (frameHeight <= 0 || density <= 0f) return 0
        val reserved = (RESERVED_DP * density).toInt()
        return (frameHeight - reserved).coerceIn(1, frameHeight)
    }

    /**
     * Landscape keeps the secondary certificate details folded only for a
     * trustable certificate that has not changed. A changed certificate always
     * expands so the previous SHA-256 and the warning are visible, and a
     * non-trustable certificate expands so its rejection reasons are visible.
     */
    fun detailsExpandedByDefault(
        canTrust: Boolean,
        landscape: Boolean,
        changed: Boolean,
    ): Boolean = changed || !canTrust || !landscape
}
