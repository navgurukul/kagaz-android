package org.kagaz.scanner.data

import org.kagaz.scanner.R
import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Page files by page number. Older versions wrote the number in the phone's own digits (page_٠٠١.jpg), and
 *  toIntOrNull reads those too, so a document with both kinds keeps its order. */
internal val PAGE_ORDER = compareBy<File>({ f -> f.name.filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE }, { it.name })

/** An opened PDF keeps at most this many pages (each becomes a page image, like a scan). */
const val MAX_IMPORT_PAGES = 100

/** An opened PDF: the new document, and whether the PDF had more than [MAX_IMPORT_PAGES] pages so only the first came in. */
data class PdfImport(val doc: ScanDoc, val cut: Boolean)

data class ScanDoc(
    val id: String,
    val title: String,
    val createdAt: Long,
    val dir: File,
) {
    val pdf: File get() = File(dir, "document.pdf")
    val pages: List<File>
        get() = File(dir, "pages").listFiles()?.filter { it.name.endsWith(".jpg") }?.sortedWith(PAGE_ORDER).orEmpty()

    fun textFile(script: String) = File(dir, "text_$script.txt")

    /** Any OCR text already extracted (in whichever script), used for search. */
    fun cachedText(): String? =
        dir.listFiles()?.firstOrNull { it.name.startsWith("text_") && it.name.endsWith(".txt") }?.readText()
}

/** All documents live in the app's private storage. Nothing ever leaves the device
 *  unless the user explicitly shares or backs it up. */
class DocStore(private val context: Context) {
    private val root = File(context.filesDir, "docs").apply { mkdirs() }

    fun list(): List<ScanDoc> =
        root.listFiles()?.mapNotNull { read(it) }?.sortedByDescending { it.createdAt }.orEmpty()

    fun get(id: String): ScanDoc? = read(File(root, id))

    fun save(pdfUri: Uri?, pageUris: List<Uri>): ScanDoc {
        val dir = newDir()
        val pagesDir = File(dir, "pages").apply { mkdirs() }
        val resolver = context.contentResolver
        pageUris.forEachIndexed { i, uri ->
            resolver.openInputStream(uri)?.use { input ->
                File(pagesDir, pageName(i)).outputStream().use { input.copyTo(it) }
            }
        }
        val pdf = File(dir, "document.pdf")
        val copied = pdfUri?.let { uri ->
            resolver.openInputStream(uri)?.use { input -> pdf.outputStream().use { input.copyTo(it) } }
        } != null
        if (!copied) PdfBuilder.build(pagesDir.listFiles()!!.sortedWith(PAGE_ORDER), pdf)
        return finish(dir, defaultTitle(R.string.title_scan))
    }

    /** New document from existing page images (merge / extract). */
    fun createFromPages(title: String, pages: List<File>): ScanDoc {
        val dir = newDir()
        val pagesDir = File(dir, "pages").apply { mkdirs() }
        pages.forEachIndexed { i, f -> f.copyTo(File(pagesDir, pageName(i))) }
        PdfBuilder.build(pagesDir.listFiles()!!.sortedWith(PAGE_ORDER), File(dir, "document.pdf"))
        return finish(dir, title)
    }

    /** Append newly scanned pages to an existing document. */
    fun appendPages(doc: ScanDoc, pageUris: List<Uri>) {
        val pagesDir = File(doc.dir, "pages").apply { mkdirs() }
        var n = doc.pages.size
        pageUris.forEach { uri ->
            context.contentResolver.openInputStream(uri)?.use { input ->
                File(pagesDir, pageName(n++)).outputStream().use { input.copyTo(it) }
            }
        }
        PdfBuilder.build(doc.pages, doc.pdf)
        clearText(doc)
    }

    /** Rotate one page image by [degrees] (clockwise) and rebuild the PDF. */
    fun rotatePage(doc: ScanDoc, page: File, degrees: Float = 90f) {
        val src = android.graphics.BitmapFactory.decodeFile(page.path) ?: return
        val m = android.graphics.Matrix().apply { postRotate(degrees) }
        val rotated = android.graphics.Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        page.outputStream().use { rotated.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
        src.recycle(); rotated.recycle()
        PdfBuilder.build(doc.pages, doc.pdf)
        clearText(doc)
    }

    /** ID card mode: put front and back of a card on one A4 page, ready to print. */
    fun createIdCard(pageUris: List<Uri>): ScanDoc {
        val resolver = context.contentResolver
        val cards = pageUris.take(2).mapNotNull { uri ->
            resolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
        }
        // A4 at 150 dpi.
        val pageW = 1240; val pageH = 1754
        val canvasBmp = android.graphics.Bitmap.createBitmap(pageW, pageH, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(canvasBmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        // Real ID-1 card is 85.6 mm wide = ~506 px at 150 dpi; print it at true size.
        val cardW = 506
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        val border = android.graphics.Paint().apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 2f; color = 0xFFBBBBBB.toInt() }
        cards.forEachIndexed { i, card ->
            val h = (cardW * card.height.toFloat() / card.width).toInt()
            val left = (pageW - cardW) / 2
            val top = if (i == 0) pageH / 4 - h / 2 else pageH * 3 / 4 - h / 2
            val dst = android.graphics.Rect(left, top, left + cardW, top + h)
            canvas.drawBitmap(card, null, dst, paint)
            canvas.drawRect(dst, border)
            card.recycle()
        }
        val dir = newDir()
        val pagesDir = File(dir, "pages").apply { mkdirs() }
        val page = File(pagesDir, pageName(0))
        page.outputStream().use { canvasBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
        canvasBmp.recycle()
        PdfBuilder.build(listOf(page), File(dir, "document.pdf"))
        return finish(dir, defaultTitle(R.string.title_id))
    }

    /** A smaller copy of the PDF in the cache, for WhatsApp/email. */
    fun smallPdf(doc: ScanDoc): File {
        val out = File(context.cacheDir, "share/${doc.title.replace(Regex("[\\\\/:*?\"<>|]"), "_")} (${context.getString(R.string.file_small)}).pdf")
        PdfBuilder.build(doc.pages, out, PdfBuilder.SMALL)
        return out
    }

    // ---- Premium tools (free in Kagaz) ----------------------------------------------

    private fun shareName(doc: ScanDoc) = doc.title.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    /** Password-protected copy of the PDF (AES-128). The original in Kagaz stays unlocked. */
    fun writeLockedPdf(doc: ScanDoc, password: String, out: OutputStream) {
        val pages = doc.pages.mapNotNull { f ->
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(f.path, bounds)
            if (bounds.outWidth <= 0) return@mapNotNull null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= PdfBuilder.FULL) sample *= 2
            var bmp = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return@mapNotNull null
            if (bmp.width > PdfBuilder.FULL) {
                val scaled = android.graphics.Bitmap.createScaledBitmap(bmp, PdfBuilder.FULL, (bmp.height * PdfBuilder.FULL.toFloat() / bmp.width).toInt().coerceAtLeast(1), true)
                bmp.recycle(); bmp = scaled
            }
            val jpeg = java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
            PdfPageImage(jpeg, bmp.width, bmp.height).also { bmp.recycle() }
        }
        SecurePdf.write(pages, password, out)
    }

    fun lockedPdf(doc: ScanDoc, password: String): File {
        val out = File(context.cacheDir, "share/${shareName(doc)} (${context.getString(R.string.file_locked)}).pdf").apply { parentFile?.mkdirs() }
        out.outputStream().use { writeLockedPdf(doc, password, it) }
        return out
    }

    /** Word (.docx) file from OCR text, one Word page per scanned page. */
    fun wordFile(doc: ScanDoc, text: String): File {
        val out = File(context.cacheDir, "share/${shareName(doc)}.docx").apply { parentFile?.mkdirs() }
        out.outputStream().use { DocxWriter.write(DocxWriter.splitPages(text), it) }
        return out
    }

    /** Draws [overlay] (a signature or typed text) onto [page]. Position and width are
     *  fractions of the page, so they match what the user saw on screen. */
    fun stamp(doc: ScanDoc, page: File, overlay: android.graphics.Bitmap, fx: Float, fy: Float, fw: Float) =
        stampPages(doc, listOf(page), overlay, fx, fy, fw)

    /**
     * Draws [overlay] at the same place on each of [pages] (e.g. initials on every page), then rebuilds the PDF once.
     * Every stamped page is written to a temporary file first and only then moved over its original, so a failure
     * part-way (out of memory, a full phone) leaves the document as it was rather than half stamped.
     */
    fun stampPages(doc: ScanDoc, pages: List<File>, overlay: android.graphics.Bitmap, fx: Float, fy: Float, fw: Float) {
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
        val done = ArrayList<Pair<File, File>>()
        try {
            pages.forEach { page ->
                val bmp = decodeEditable(page) ?: return@forEach
                val b = stampBox(bmp.width, bmp.height, overlay.width, overlay.height, fx, fy, fw)
                android.graphics.Canvas(bmp).drawBitmap(overlay, null, android.graphics.RectF(b.left, b.top, b.left + b.width, b.top + b.height), paint)
                val tmp = File(page.parentFile, page.name + ".tmp")
                done += page to tmp
                try { tmp.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } } finally { bmp.recycle() }
            }
        } catch (e: Throwable) {
            done.forEach { it.second.delete() }; throw e
        }
        done.forEach { (page, tmp) -> if (!tmp.renameTo(page)) { tmp.copyTo(page, overwrite = true); tmp.delete() } }
        PdfBuilder.build(doc.pages, doc.pdf)
    }

    /** A page image as a bitmap that can be drawn on, decoded straight into an editable one (no second copy),
     *  scaled down only if it is far beyond what a page ever needs. */
    private fun decodeEditable(f: File): android.graphics.Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = editableSampleSize(bounds.outWidth, bounds.outHeight, PdfBuilder.FULL)
        return android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply {
            inMutable = true; inSampleSize = sample; inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
        })
    }

    /** A new document: a copy of [doc] with [mark] drawn over every page. The original stays as it was. */
    fun watermarkCopy(doc: ScanDoc, mark: Watermark, title: String): ScanDoc {
        val dir = newDir()
        try {
            val pagesDir = File(dir, "pages").apply { mkdirs() }
            doc.pages.forEachIndexed { i, f ->
                val bmp = decodeEditable(f) ?: return@forEachIndexed
                mark.draw(android.graphics.Canvas(bmp), bmp.width, bmp.height)
                File(pagesDir, pageName(i)).outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                bmp.recycle()
            }
            val made = pagesDir.listFiles().orEmpty().sortedWith(PAGE_ORDER)
            require(made.isNotEmpty()) { "no pages" }
            PdfBuilder.build(made, File(dir, "document.pdf"))
            return finish(dir, title)
        } catch (e: Exception) {
            dir.deleteRecursively(); throw e
        }
    }

    /**
     * Opens a PDF from another app or the file picker as a document: each page becomes a page image, the same as
     * a scan, so it can be signed, stamped, watermarked, read and searched. Throws [SecurityException] for a
     * password-protected PDF and [IllegalArgumentException] for a file that isn't a PDF.
     */
    fun importPdf(uri: Uri, title: String?, maxPages: Int = MAX_IMPORT_PAGES): PdfImport {
        // PdfRenderer needs a seekable file, and content:// streams often aren't: copy it to the cache first.
        val tmp = File(context.cacheDir, "import-${UUID.randomUUID()}.pdf")
        try {
            context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                ?: throw java.io.FileNotFoundException(uri.toString())
            val dir = newDir()
            try {
                val pagesDir = File(dir, "pages").apply { mkdirs() }
                var cut = false
                android.os.ParcelFileDescriptor.open(tmp, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    android.graphics.pdf.PdfRenderer(fd).use { renderer ->
                        require(renderer.pageCount > 0) { "empty PDF" }
                        val (take, more) = importPlan(renderer.pageCount, maxPages)
                        cut = more
                        for (i in 0 until take) renderer.openPage(i).use { p ->
                            val w = PdfBuilder.FULL
                            val h = (w * p.height.toFloat() / p.width).toInt().coerceIn(1, w * 4)
                            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            p.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            File(pagesDir, pageName(i)).outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                            bmp.recycle()
                        }
                    }
                }
                PdfBuilder.build(pagesDir.listFiles()!!.sortedWith(PAGE_ORDER), File(dir, "document.pdf"))
                val doc = finish(dir, title?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTitle(R.string.title_scan))
                return PdfImport(doc, cut = cut)
            } catch (e: Exception) {
                dir.deleteRecursively(); throw e
            }
        } finally {
            tmp.delete()
        }
    }

    /** Saves every page as a JPEG in Pictures/Kagaz (Android 10+). Returns how many were saved. */
    fun saveImagesToGallery(doc: ScanDoc): Int {
        val resolver = context.contentResolver
        var n = 0
        doc.pages.forEachIndexed { i, f ->
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "${shareName(doc)} - ${i + 1}.jpg")
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Kagaz")
            }
            val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@forEachIndexed
            resolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            n++
        }
        return n
    }

    fun merge(docs: List<ScanDoc>): ScanDoc =
        createFromPages(defaultTitle(R.string.title_merged), docs.flatMap { it.pages })

    /** Apply a new page order (pages not in [ordered] are deleted) and rebuild the PDF. */
    fun setPages(doc: ScanDoc, ordered: List<File>) {
        val pagesDir = File(doc.dir, "pages")
        val keep = ordered.toSet()
        doc.pages.filter { it !in keep }.forEach { it.delete() }
        val temps = ordered.mapIndexed { i, f -> File(pagesDir, "tmp_%03d.jpg.part".format(Locale.ROOT, i)).also { f.renameTo(it) } }
        temps.forEachIndexed { i, f -> f.renameTo(File(pagesDir, pageName(i))) }
        PdfBuilder.build(doc.pages, doc.pdf)
        clearText(doc)
    }

    fun rename(doc: ScanDoc, title: String) = writeMeta(doc.dir, title.trim().ifEmpty { doc.title }, doc.createdAt)

    fun delete(doc: ScanDoc) { doc.dir.deleteRecursively() }

    private fun clearText(doc: ScanDoc) {
        doc.dir.listFiles()?.filter { it.name.startsWith("text_") }?.forEach { it.delete() }
    }

    // ---- Backup / restore -------------------------------------------------------------

    /** Writes every document plus QR history into a single zip. */
    fun exportZip(out: OutputStream, qrJson: String) {
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("kagaz-backup.json"))
            zip.write(JSONObject().put("version", 1).put("qr", qrJson).toString().toByteArray())
            zip.closeEntry()
            root.walkTopDown().filter { it.isFile }.forEach { f ->
                zip.putNextEntry(ZipEntry("docs/" + f.relativeTo(root).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Restores a backup, skipping documents that already exist. Returns (docsAdded, qrJson?). */
    fun importZip(input: InputStream): Pair<Int, String?> {
        var qr: String? = null
        val existing = root.list()?.toSet().orEmpty()
        val added = mutableSetOf<String>()
        val rootPath = root.canonicalPath + File.separator
        var sawMarker = false
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name == "kagaz-backup.json") {
                    sawMarker = true
                    qr = JSONObject(zip.readBytes().decodeToString()).optString("qr", null)
                } else if (!e.isDirectory && e.name.startsWith("docs/")) {
                    val rel = e.name.removePrefix("docs/")
                    val id = rel.substringBefore('/')
                    if (id in existing) continue
                    val target = File(root, rel)
                    if (!target.canonicalPath.startsWith(rootPath)) continue // zip-slip guard
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zip.copyTo(it) }
                    added += id
                }
            }
        }
        require(sawMarker) { context.getString(R.string.not_a_backup) }
        return added.count { File(root, "$it/meta.json").exists() } to qr
    }

    // ---- helpers ----------------------------------------------------------------------

    private fun newDir() = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
    private fun pageName(i: Int) = "page_%03d.jpg".format(Locale.ROOT, i + 1)
    private fun defaultTitle(prefix: Int) =
        "${context.getString(prefix)} " + SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date())

    private fun finish(dir: File, title: String): ScanDoc {
        val now = System.currentTimeMillis()
        writeMeta(dir, title, now)
        return ScanDoc(dir.name, title, now, dir)
    }

    private fun writeMeta(dir: File, title: String, createdAt: Long) {
        File(dir, "meta.json").writeText(JSONObject().put("title", title).put("createdAt", createdAt).toString())
    }

    private fun read(dir: File): ScanDoc? {
        val meta = File(dir, "meta.json")
        if (!meta.exists()) return null
        return runCatching {
            val j = JSONObject(meta.readText())
            ScanDoc(dir.name, j.getString("title"), j.getLong("createdAt"), dir)
        }.getOrNull()
    }
}
