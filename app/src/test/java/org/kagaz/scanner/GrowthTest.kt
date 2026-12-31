package org.kagaz.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrowthTest {
    @Test fun linkIsBare() = assertEquals("https://play.google.com/store/apps/details?id=org.navgurukul.kagaz", Growth.PLAY)

    @Test fun onlyWhatsAppNeedsAFollowUp() {
        assertTrue(Growth.isWhatsApp("com.whatsapp"))
        assertTrue(Growth.isWhatsApp("com.whatsapp.w4b"))
        assertFalse(Growth.isWhatsApp("com.google.android.gm"))
        assertFalse(Growth.isWhatsApp(null))
    }

    @Test fun followUpExpires() {
        val now = 10_000_000_000L
        assertTrue(Growth.followUpDue(now - 60_000, now))
        assertFalse(Growth.followUpDue(now - 31 * 60_000, now))
        assertFalse(Growth.followUpDue(now + 60_000, now))
        assertFalse(Growth.followUpDue(0, now))
    }
}
