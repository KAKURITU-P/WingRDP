package com.wingrdp.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CertificateDialogBoundsTest {

    @Test
    fun landscapeDialogFitsTheVisibleFrame() {
        val size = CertificateDialogBounds.dialog(2400, 1080, 2.75f)
        assertTrue(size.width in 1..2400)
        assertTrue(size.height in 1..1080)
        // 92% of 1080 = 993, below the 680dp cap at this density.
        assertEquals(993, size.height)
    }

    @Test
    fun portraitDialogIsCappedInHeight() {
        val size = CertificateDialogBounds.dialog(1080, 2400, 2.75f)
        assertTrue(size.width <= 1080)
        assertEquals((680 * 2.75f).toInt(), size.height)
    }

    @Test
    fun smallWindowStaysInsideItsFrame() {
        val size = CertificateDialogBounds.dialog(600, 400, 2.0f)
        assertTrue(size.width in 1..600)
        assertTrue(size.height in 1..400)
    }

    @Test
    fun tinyFrameStillReturnsUsablePositiveBounds() {
        val size = CertificateDialogBounds.dialog(200, 150, 2.75f)
        assertTrue(size.width in 1..200)
        assertTrue(size.height in 1..150)
    }

    @Test
    fun invalidFrameReturnsZero() {
        assertEquals(CertificateDialogBounds.Size(0, 0), CertificateDialogBounds.dialog(0, 100, 2f))
        assertEquals(CertificateDialogBounds.Size(0, 0), CertificateDialogBounds.dialog(100, 0, 2f))
        assertEquals(CertificateDialogBounds.Size(0, 0), CertificateDialogBounds.dialog(100, 100, 0f))
    }

    @Test
    fun scrollAreaReservesRoomForTitleAndButtons() {
        val density = 2.75f
        val scroll = CertificateDialogBounds.scroll(1080, density)
        assertEquals(1080 - (132 * density).toInt(), scroll)
        assertTrue(scroll < 1080)
    }

    @Test
    fun scrollAreaNeverExceedsTheFrame() {
        for (height in listOf(1, 50, 150, 400, 1080, 2400)) {
            val scroll = CertificateDialogBounds.scroll(height, 2.75f)
            assertTrue("height=$height scroll=$scroll", scroll in 1..height)
        }
    }

    @Test
    fun detailsStartFoldedOnlyForUnchangedTrustableLandscapeCertificates() {
        assertFalse(
            CertificateDialogBounds.detailsExpandedByDefault(
                canTrust = true, landscape = true, changed = false,
            ),
        )
        assertTrue(
            CertificateDialogBounds.detailsExpandedByDefault(
                canTrust = true, landscape = false, changed = false,
            ),
        )
        assertTrue(
            CertificateDialogBounds.detailsExpandedByDefault(
                canTrust = false, landscape = true, changed = false,
            ),
        )
        assertTrue(
            CertificateDialogBounds.detailsExpandedByDefault(
                canTrust = false, landscape = false, changed = false,
            ),
        )
        // A changed certificate must show the previous fingerprint even in landscape.
        assertTrue(
            CertificateDialogBounds.detailsExpandedByDefault(
                canTrust = true, landscape = true, changed = true,
            ),
        )
    }
}
