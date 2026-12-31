package org.kagaz.scanner.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import java.io.File

/** Rebuilds a PDF from page JPEGs, entirely on-device. Each page keeps its image's
 *  aspect ratio at A4 width (595pt). [maxPx] limits image resolution: use a small value
 *  (e.g. 1000) for a WhatsApp-friendly "small" PDF. */
object PdfBuilder {
    const val FULL = 1650
    const val SMALL = 800

    fun build(pages: List<File>, out: File, maxPx: Int = FULL) {
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { i, file ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                if (bounds.outWidth <= 0) return@forEachIndexed
                val w = 595
                val h = (w * bounds.outHeight.toFloat() / bounds.outWidth).toInt().coerceAtLeast(1)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxPx) sample *= 2
                var bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: return@forEachIndexed
                if (bmp.width > maxPx) {
                    // Scale to exactly maxPx wide; PdfDocument's own image encoding scales with pixel count.
                    val scaled = Bitmap.createScaledBitmap(bmp, maxPx, (bmp.height * maxPx.toFloat() / bmp.width).toInt().coerceAtLeast(1), true)
                    bmp.recycle(); bmp = scaled
                }
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                page.canvas.drawBitmap(bmp, null, Rect(0, 0, w, h), null)
                pdf.finishPage(page)
                bmp.recycle()
            }
            out.parentFile?.mkdirs()
            val tmp = File(out.parentFile, out.name + ".tmp")
            tmp.outputStream().use { pdf.writeTo(it) }
            tmp.renameTo(out)
        } finally {
            pdf.close()
        }
    }
}
