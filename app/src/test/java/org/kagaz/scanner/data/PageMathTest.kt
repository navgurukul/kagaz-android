package org.kagaz.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PageMathTest {
    @Test fun stampKeepsItsShapeAndPlace() {
        val b = stampBox(1000, 1400, 400, 100, fx = 0.1f, fy = 0.5f, fw = 0.4f)
        assertEquals(StampBox(100f, 700f, 400f, 100f), b)
    }

    @Test fun stampNearTheBottomIsPulledUpOntoThePage() {
        val b = stampBox(1000, 1400, 400, 100, fx = 0.1f, fy = 0.99f, fw = 0.4f)
        assertEquals(1300f, b.top, 0.001f)
        assertEquals(1400f, b.top + b.height, 0.001f)
    }

    @Test fun stampTallerThanThePageStartsAtTheTop() {
        val b = stampBox(1000, 200, 100, 100, fx = 0f, fy = 0.5f, fw = 0.5f) // 500 px tall on a 200 px page
        assertEquals(0f, b.top, 0.001f)
    }

    @Test fun pdfWithExactlyTheLimitIsNotCut() {
        assertEquals(100 to false, importPlan(100))
        assertEquals(99 to false, importPlan(99))
        assertEquals(1 to false, importPlan(1))
    }

    @Test fun pdfOverTheLimitKeepsTheFirstPages() {
        assertEquals(100 to true, importPlan(101))
        assertEquals(100 to true, importPlan(500))
        assertEquals(3 to true, importPlan(10, maxPages = 3))
    }

    @Test fun pagesAreDecodedFullSizeUpToTheCap() {
        assertEquals(1, editableSampleSize(1650, 2333, 1650))   // an A4 page
        assertEquals(1, editableSampleSize(1650, 6600, 1650))   // the tallest page Kagaz makes
        assertEquals(2, editableSampleSize(1650, 6601, 1650))
        assertEquals(2, editableSampleSize(4000, 3000, 1650))   // a big camera photo
        assertEquals(4, editableSampleSize(1650, 20000, 1650))
    }
}
