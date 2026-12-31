package org.kagaz.scanner.data

import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** One page for [SecurePdf]: a baseline RGB JPEG and the page size in PDF points. */
class PdfPageImage(val jpeg: ByteArray, val widthPx: Int, val heightPx: Int, val widthPt: Int = 595) {
    val heightPt: Int get() = (widthPt * heightPx.toFloat() / widthPx).toInt().coerceAtLeast(1)
}

/**
 * Writes an image-only PDF that needs a password to open, using the PDF standard security
 * handler with 128-bit AES (V4/R4, "AESV2"), which every common PDF reader supports.
 * Pure JVM code with no Android dependencies, so it can be unit tested on a laptop.
 * Nothing about the password is stored by Kagaz.
 */
object SecurePdf {
    private val PAD = byteArrayOf(
        0x28, 0xBF.toByte(), 0x4E, 0x5E, 0x4E, 0x75, 0x8A.toByte(), 0x41, 0x64, 0x00, 0x4E, 0x56, 0xFF.toByte(), 0xFA.toByte(), 0x01, 0x08,
        0x2E, 0x2E, 0x00, 0xB6.toByte(), 0xD0.toByte(), 0x68, 0x3E, 0x80.toByte(), 0x2F, 0x0C, 0xA9.toByte(), 0xFE.toByte(), 0x64, 0x53, 0x69, 0x7A,
    )
    private const val PERMS = -4 // all permissions (print, copy...) once opened
    private val random = SecureRandom()

    /** PDF passwords for this handler must be Latin-1; we keep to printable ASCII so every reader agrees. */
    fun isValidPassword(pw: String) = pw.isNotEmpty() && pw.length <= 32 && pw.all { it.code in 0x20..0x7E }

    fun write(pages: List<PdfPageImage>, userPassword: String, out: OutputStream) {
        require(pages.isNotEmpty()) { "No pages" }
        require(userPassword.isNotEmpty()) { "Empty password" }
        val ownerPassword = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(Locale.ROOT, it) }
        val id = ByteArray(16).also(random::nextBytes)

        val user = padded(userPassword)
        val o = ownerEntry(padded(ownerPassword), user)
        val key = fileKey(user, o, id)
        val u = userEntry(key, id)

        val w = Writer(out)
        w.raw("%PDF-1.6\n%âãÏÓ\n".toByteArray(Charsets.ISO_8859_1))
        // Objects: 1 catalog, 2 pages tree, then (page, content, image) per page, then encrypt.
        val pageIds = pages.indices.map { 3 + it * 3 }
        val encryptId = 3 + pages.size * 3
        w.obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
        w.obj(2, "<< /Type /Pages /Count ${pages.size} /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] >>")
        pages.forEachIndexed { i, p ->
            val pid = pageIds[i]; val cid = pid + 1; val iid = pid + 2
            w.obj(pid, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${p.widthPt} ${p.heightPt}] " +
                "/Resources << /XObject << /Im0 $iid 0 R >> >> /Contents $cid 0 R >>")
            val content = "q ${p.widthPt} 0 0 ${p.heightPt} 0 0 cm /Im0 Do Q".toByteArray(Charsets.ISO_8859_1)
            w.stream(cid, "", aes(objectKey(key, cid), content))
            w.stream(iid, "/Type /XObject /Subtype /Image /Width ${p.widthPx} /Height ${p.heightPx} " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode ", aes(objectKey(key, iid), p.jpeg))
        }
        w.obj(encryptId, "<< /Filter /Standard /V 4 /R 4 /Length 128 " +
            "/CF << /StdCF << /AuthEvent /DocOpen /CFM /AESV2 /Length 16 >> >> /StmF /StdCF /StrF /StdCF " +
            "/O <${hex(o)}> /U <${hex(u)}> /P $PERMS >>")
        w.finish(size = encryptId + 1, trailer = "/Root 1 0 R /Encrypt $encryptId 0 R /ID [<${hex(id)}> <${hex(id)}>]")
    }

    // ---- standard security handler, revision 4 (ISO 32000-1, 7.6.3) ----

    private fun padded(pw: String): ByteArray {
        require(isValidPassword(pw)) { "Use English letters, numbers and symbols only" }
        val b = pw.toByteArray(Charsets.ISO_8859_1).take(32).toByteArray()
        return b + PAD.copyOfRange(0, 32 - b.size)
    }

    /** Algorithm 3: the /O entry. */
    private fun ownerEntry(owner: ByteArray, user: ByteArray): ByteArray {
        var h = md5(owner)
        repeat(50) { h = md5(h) }
        val k = h.copyOf(16)
        var r = rc4(k, user)
        for (i in 1..19) r = rc4(ByteArray(16) { (k[it].toInt() xor i).toByte() }, r)
        return r
    }

    /** Algorithm 2: the file encryption key. */
    private fun fileKey(user: ByteArray, o: ByteArray, id: ByteArray): ByteArray {
        val p = byteArrayOf(PERMS.toByte(), (PERMS shr 8).toByte(), (PERMS shr 16).toByte(), (PERMS shr 24).toByte())
        var h = md5(user + o + p + id)
        repeat(50) { h = md5(h.copyOf(16)) }
        return h.copyOf(16)
    }

    /** Algorithm 5: the /U entry. */
    private fun userEntry(key: ByteArray, id: ByteArray): ByteArray {
        var r = rc4(key, md5(PAD + id))
        for (i in 1..19) r = rc4(ByteArray(16) { (key[it].toInt() xor i).toByte() }, r)
        return r + ByteArray(16)
    }

    /** Algorithm 1 (AES variant): per-object key. */
    private fun objectKey(key: ByteArray, num: Int): ByteArray =
        md5(key + byteArrayOf(num.toByte(), (num shr 8).toByte(), (num shr 16).toByte(), 0, 0) + "sAlT".toByteArray()).copyOf(16)

    private fun aes(key: ByteArray, data: ByteArray): ByteArray {
        val iv = ByteArray(16).also(random::nextBytes)
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return iv + c.doFinal(data)
    }

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b)

    /** RC4 written out by hand: not every Android crypto provider ships it. */
    private fun rc4(key: ByteArray, data: ByteArray): ByteArray {
        val s = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
            val t = s[i]; s[i] = s[j]; s[j] = t
        }
        var a = 0; var b = 0
        return ByteArray(data.size) { n ->
            a = (a + 1) and 0xFF; b = (b + s[a]) and 0xFF
            val t = s[a]; s[a] = s[b]; s[b] = t
            (data[n].toInt() xor s[(s[a] + s[b]) and 0xFF]).toByte()
        }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(Locale.ROOT, it) }

    private class Writer(private val out: OutputStream) {
        private var pos = 0L
        private val offsets = sortedMapOf<Int, Long>()
        fun raw(b: ByteArray) { out.write(b); pos += b.size }
        private fun text(s: String) = raw(s.toByteArray(Charsets.ISO_8859_1))
        fun obj(num: Int, body: String) { offsets[num] = pos; text("$num 0 obj\n$body\nendobj\n") }
        fun stream(num: Int, dict: String, data: ByteArray) {
            offsets[num] = pos
            text("$num 0 obj\n<< $dict/Length ${data.size} >>\nstream\n")
            raw(data)
            text("\nendstream\nendobj\n")
        }
        fun finish(size: Int, trailer: String) {
            val xref = pos
            val sb = StringBuilder("xref\n0 $size\n0000000000 65535 f \n")
            for (i in 1 until size) sb.append("%010d 00000 n \n".format(Locale.ROOT, offsets.getValue(i)))
            sb.append("trailer\n<< /Size $size $trailer >>\nstartxref\n$xref\n%%EOF\n")
            text(sb.toString())
            out.flush()
        }
    }
}

/** Builds a .docx (Word) file from plain text, one section per scanned page. Pure JVM. */
object DocxWriter {
    fun write(pages: List<String>, out: OutputStream) {
        val body = StringBuilder()
        pages.forEachIndexed { i, page ->
            if (i > 0) body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            page.lines().forEach { line ->
                body.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(esc(line)).append("</w:t></w:r></w:p>")
            }
        }
        val document = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="0" w:footer="0" w:gutter="0"/></w:sectPr></w:body></w:document>"""
        val types = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>"""
        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""
        java.util.zip.ZipOutputStream(out).use { zip ->
            listOf("[Content_Types].xml" to types, "_rels/.rels" to rels, "word/document.xml" to document).forEach { (name, xml) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name)); zip.write(xml.toByteArray()); zip.closeEntry()
            }
        }
    }

    /** Splits Kagaz OCR output ("— Page N —" headers) back into pages. */
    fun splitPages(text: String): List<String> {
        val parts = text.split(Regex("(?m)^— Page \\d+ —\\n?")).map { it.trim() }
        return parts.filter { it.isNotEmpty() }.ifEmpty { listOf(text.trim()) }
    }

    private fun esc(s: String) = buildString {
        s.forEach { c ->
            when {
                c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;")
                c == '\t' -> append(' ')
                c.code < 0x20 -> {} // control characters are invalid in XML
                else -> append(c)
            }
        }
    }
}
