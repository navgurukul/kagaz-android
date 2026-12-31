package org.kagaz.scanner.data

/** Where a signature or stamp lands on a page, in that page's pixels. */
data class StampBox(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * Places an overlay of [overlayW] x [overlayH] on a [pageW] x [pageH] page. [fx], [fy] and [fw] are fractions of the
 * page (what the user saw on screen); the height follows the overlay's own shape. The top is pulled up if needed so a
 * stamp dropped near the bottom stays whole on the page.
 */
fun stampBox(pageW: Int, pageH: Int, overlayW: Int, overlayH: Int, fx: Float, fy: Float, fw: Float): StampBox {
    val w = fw * pageW
    val h = w * overlayH / overlayW
    val left = fx * pageW
    val top = (fy * pageH).coerceAtMost((pageH - h).coerceAtLeast(0f))
    return StampBox(left, top, w, h)
}

/** How many pages of a [pageCount]-page PDF come in, and whether the rest was cut off. Exactly [maxPages] is not cut. */
fun importPlan(pageCount: Int, maxPages: Int = MAX_IMPORT_PAGES): Pair<Int, Boolean> =
    minOf(pageCount, maxPages) to (pageCount > maxPages)

/** The power-of-two shrink for decoding a page to draw on: none unless it is wider than 2 x [full] or taller than
 *  4 x [full] (pages are at most [full] wide, and a long receipt at most 4 x as tall). */
fun editableSampleSize(width: Int, height: Int, full: Int): Int {
    var sample = 1
    while (width / sample > full * 2 || height / sample > full * 4) sample *= 2
    return sample
}
