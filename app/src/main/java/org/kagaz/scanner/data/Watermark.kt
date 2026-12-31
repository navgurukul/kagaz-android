package org.kagaz.scanner.data

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface

/**
 * A text watermark, drawn the way watermark apps usually offer it: a phrase in a chosen colour, faint
 * enough to read the page through, either once across the middle or repeated over the whole page,
 * slanted or straight.
 *
 * @param size text height as a share of the page width.
 * @param opacity 0..1.
 */
data class Watermark(
    val text: String,
    val colour: Int = GREY,
    val opacity: Float = 0.3f,
    val size: Float = 0.07f,
    val slanted: Boolean = true,
    val repeat: Boolean = true,
) {
    companion object {
        const val GREY = 0xFF5F6368.toInt()
        const val RED = 0xFFC62828.toInt()
        const val BLUE = 0xFF1A3C8F.toInt()
        /** A single mark is drawn this much bigger than each mark in the all-over pattern. */
        const val ONCE_SCALE = 2.2f
    }

    /** Draws the watermark over a page of [w] by [h] pixels. */
    fun draw(canvas: Canvas, w: Int, h: Int) {
        val label = text.trim()
        if (label.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colour
            alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            textSize = (size * w).coerceAtLeast(8f)
        }
        val angle = if (slanted) -Math.toDegrees(kotlin.math.atan2(h.toDouble(), w.toDouble())).toFloat() else 0f
        canvas.save()
        canvas.rotate(angle, w / 2f, h / 2f)
        val fm = paint.fontMetrics
        val baselineShift = -(fm.ascent + fm.descent) / 2
        if (!repeat) {
            // Once across the middle, big like a rubber stamp; shrink to fit the page's diagonal (or width) if the phrase is long.
            paint.textSize *= ONCE_SCALE
            val room = (if (slanted) kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat() else w.toFloat()) * 0.85f
            val tw = paint.measureText(label)
            if (tw > room) paint.textSize *= room / tw
            canvas.drawText(label, w / 2f, h / 2f + baselineShift, paint)
        } else {
            val tw = paint.measureText(label)
            val stepX = tw + paint.textSize * 2.5f
            val stepY = paint.textSize * 4f
            // Cover the page's bounding circle so the rotated grid leaves no empty corners.
            val reach = kotlin.math.hypot(w.toDouble(), h.toDouble()).toFloat()
            var row = 0
            var y = h / 2f - reach / 2
            while (y <= h / 2f + reach / 2) {
                val offset = if (row % 2 == 0) 0f else stepX / 2
                var x = w / 2f - reach / 2 - offset
                while (x <= w / 2f + reach / 2 + stepX) {
                    canvas.drawText(label, x, y + baselineShift, paint)
                    x += stepX
                }
                y += stepY; row++
            }
        }
        canvas.restore()
    }
}
