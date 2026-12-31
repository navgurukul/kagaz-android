package org.kagaz.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkCutoutTest {
    private val paper = 0xFFEDE8DC.toInt() // off-white paper under indoor light
    private val ink = 0xFF1A2A6B.toInt()   // blue pen
    private val stampRed = 0xFFD9534F.toInt()

    private fun page(w: Int, h: Int, fill: Int = paper) = IntArray(w * h) { fill }
    private fun IntArray.box(w: Int, l: Int, t: Int, r: Int, b: Int, c: Int) { for (y in t until b) for (x in l until r) this[y * w + x] = c }
    private fun alpha(c: Int) = (c ushr 24) and 0xFF

    @Test fun paperIsTheBrightBackgroundNotTheInk() {
        val w = 100; val h = 100
        val px = page(w, h).apply { box(w, 20, 40, 80, 60, ink) }
        assertEquals(paper, MarkCutout.paperColour(px))
    }

    @Test fun inkStaysSolidAndPaperGoesClear() {
        val w = 100; val h = 60
        val px = page(w, h).apply { box(w, 30, 20, 70, 30, ink) }
        val (out, crop) = MarkCutout.cut(px, w, h)!!
        assertEquals(0, alpha(out[5 * w + 5]))          // paper corner
        assertEquals(255, alpha(out[25 * w + 50]))      // middle of the stroke
        // Cropped tightly around the stroke, with a little room.
        assertTrue(crop[0] in 20..30 && crop[2] in 70..80)
        assertTrue(crop[1] in 10..20 && crop[3] in 30..40)
    }

    @Test fun aColouredStampIsKeptInItsColour() {
        val w = 80; val h = 80
        val px = page(w, h).apply { box(w, 20, 20, 60, 60, stampRed) }
        val (out, _) = MarkCutout.cut(px, w, h)!!
        val c = out[40 * w + 40]
        assertEquals(255, alpha(c))
        assertTrue("red stays the strongest channel", ((c shr 16) and 0xFF) > ((c shr 8) and 0xFF) + 60)
    }

    @Test fun faintShadowsOnThePaperAreDropped() {
        val w = 60; val h = 60
        val px = page(w, h).apply { box(w, 0, 0, 30, 60, 0xFFDCD7CB.toInt()) } // a slightly darker half: shadow
        assertNull(MarkCutout.cut(px, w, h))
    }

    @Test fun aBlankPhotoHasNoMark() = assertNull(MarkCutout.cut(page(40, 40), 40, 40))

    @Test fun aSingleSpeckIsNotAMark() {
        val w = 50; val h = 50
        val px = page(w, h).apply { box(w, 10, 10, 12, 12, ink) }
        assertNull(MarkCutout.cut(px, w, h))
    }

    @Test fun aRealStrokeIsFound() {
        val w = 50; val h = 50
        val px = page(w, h).apply { box(w, 10, 10, 40, 13, ink) }
        assertNotNull(MarkCutout.cut(px, w, h))
    }
}
