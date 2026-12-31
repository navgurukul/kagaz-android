package org.kagaz.scanner.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** The marks a person can keep on the phone and put on any page: signature, initials and stamp. */
enum class MarkKind(val key: String) { SIGNATURE("signature"), INITIALS("initials"), STAMP("stamp") }

/** Saved marks, as transparent PNGs in app-private storage (`filesDir/marks/<kind>.png`). They never leave the phone:
 *  not in the app's backup file, and the backup rules (res/xml) keep them out of Android's cloud backup. */
class MarkStore(filesDir: File) {
    private val dir = File(filesDir, "marks")

    init {
        // Up to 1.7.0 the one saved signature lived at filesDir/signature.png.
        val old = File(filesDir, "signature.png")
        if (old.exists()) {
            dir.mkdirs()
            val target = file(MarkKind.SIGNATURE)
            if (!target.exists()) old.renameTo(target) else old.delete()
        }
    }

    fun file(kind: MarkKind) = File(dir, kind.key + ".png")
    fun has(kind: MarkKind) = file(kind).exists()
    fun load(kind: MarkKind): Bitmap? = file(kind).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    fun save(kind: MarkKind, bmp: Bitmap) {
        dir.mkdirs()
        val f = file(kind)
        val tmp = File(dir, f.name + ".tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(f)
    }

    fun delete(kind: MarkKind) { file(kind).delete() }
}

/** Turns a photo of a signature, initials or a stamp on paper into a clean, transparent cut-out. */
object MarkCutout {
    /** Pixels this far (0..255, per channel) from the paper colour are fully ink; closer ones fade out. */
    const val FADE_FROM = 38
    const val SOLID_AT = 110

    /**
     * Works on ARGB pixels so it can be tested on the JVM. Returns the cut-out pixels and their crop box
     * (left, top, right, bottom, exclusive), or null if nothing on the page stands out from the paper.
     */
    fun cut(px: IntArray, w: Int, h: Int): Pair<IntArray, IntArray>? {
        val paper = paperColour(px)
        val pr = (paper shr 16) and 0xFF; val pg = (paper shr 8) and 0xFF; val pb = paper and 0xFF
        val out = IntArray(px.size)
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val c = px[i]
            val cr = (c shr 16) and 0xFF; val cg = (c shr 8) and 0xFF; val cb = c and 0xFF
            val d = maxOf(kotlin.math.abs(cr - pr), kotlin.math.abs(cg - pg), kotlin.math.abs(cb - pb))
            if (d <= FADE_FROM) continue
            val a = ((d - FADE_FROM).toFloat() / (SOLID_AT - FADE_FROM)).coerceIn(0f, 1f)
            // The camera blends ink with paper at the edges: take the paper back out so the ink stays strong.
            fun unblend(v: Int, p: Int) = (p + (v - p) / a.coerceAtLeast(0.35f)).toInt().coerceIn(0, 255)
            out[i] = ((a * 255).toInt() shl 24) or (unblend(cr, pr) shl 16) or (unblend(cg, pg) shl 8) or unblend(cb, pb)
            if (a > 0.3f) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        }
        if (r < 0) return null
        // Specks of dust far from the mark would stretch the box; a box this thin is noise, not a mark.
        if (r - l < 4 && b - t < 4) return null
        val pad = maxOf(4, (maxOf(r - l, b - t) * 0.03f).toInt())
        return out to intArrayOf((l - pad).coerceAtLeast(0), (t - pad).coerceAtLeast(0), (r + pad + 1).coerceAtMost(w), (b + pad + 1).coerceAtMost(h))
    }

    /** The paper: the average of the brightest quarter of pixels (ink is a small part of a mark photo). */
    fun paperColour(px: IntArray): Int {
        if (px.isEmpty()) return 0xFFFFFFFF.toInt()
        val step = maxOf(1, px.size / 20000)
        val sample = (px.indices step step).map { px[it] }
        val lum = sample.map { lumaOf(it) }.sorted()
        val cut = lum[(lum.size * 3) / 4]
        var r = 0L; var g = 0L; var bl = 0L; var n = 0
        sample.forEach { c -> if (lumaOf(c) >= cut) { r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; bl += c and 0xFF; n++ } }
        if (n == 0) return 0xFFFFFFFF.toInt()
        return (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (bl / n).toInt()
    }

    private fun lumaOf(c: Int) = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000

    /** Android wrapper: scales the photo down, cuts the mark out and crops it. Null if no mark was found. */
    fun fromPhoto(photo: Bitmap, maxSide: Int = 1400): Bitmap? {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(photo.width, photo.height))
        val src = if (scale < 1f) Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt().coerceAtLeast(1), (photo.height * scale).toInt().coerceAtLeast(1), true) else photo
        val w = src.width; val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        if (src !== photo) src.recycle()
        val (out, box) = cut(px, w, h) ?: return null
        val full = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        val cropped = Bitmap.createBitmap(full, box[0], box[1], box[2] - box[0], box[3] - box[1])
        if (cropped !== full) full.recycle()
        return cropped
    }
}
