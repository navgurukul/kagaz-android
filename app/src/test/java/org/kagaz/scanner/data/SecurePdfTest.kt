package org.kagaz.scanner.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

class SecurePdfTest {
    private fun jpeg(): ByteArray = javaClass.classLoader!!.getResourceAsStream("page.jpg")!!.readBytes()

    @Test fun writesEncryptedPdf() {
        val out = ByteArrayOutputStream()
        SecurePdf.write(listOf(PdfPageImage(jpeg(), 512, 512), PdfPageImage(jpeg(), 512, 512, widthPt = 300)), "test1234", out)
        val bytes = out.toByteArray()
        val s = String(bytes, Charsets.ISO_8859_1)
        assertTrue(s.startsWith("%PDF-1.6"))
        assertTrue(s.contains("/CFM /AESV2"))
        assertFalse(s.contains("JFIF")) // image bytes are encrypted
        System.getProperty("kagaz.testOut")?.let { File(it, "locked.pdf").writeBytes(bytes) }
    }

    /** Arabic, Persian, Bengali, Marathi phones use their own digits; a PDF with those in its file table won't open. */
    @Test fun lockedPdfHasPlainDigitsInEveryLanguage() {
        val before = Locale.getDefault()
        try {
            for (tag in listOf("ar-EG-u-nu-arab", "fa-IR-u-nu-arabext", "bn-BD-u-nu-beng", "mr-IN-u-nu-deva")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                val out = ByteArrayOutputStream()
                SecurePdf.write(listOf(PdfPageImage(jpeg(), 512, 512)), "test1234", out)
                val table = String(out.toByteArray(), Charsets.ISO_8859_1).substringAfterLast("\nxref\n").substringBefore("trailer")
                assertTrue("$tag: $table", table.lines().drop(1).filter { it.isNotBlank() }.all { Regex("[0-9]{10} [0-9]{5} [nf] ?").matches(it) })
            }
        } finally { Locale.setDefault(before) }
    }

    @Test fun pagesKeepTheirOrderInAnyDigits() {
        val files = listOf("page_010.jpg", "page_\u0660\u0660\u0662.jpg", "page_001.jpg", "page_003.jpg").map(::File)
        assertEquals(listOf("page_001.jpg", "page_\u0660\u0660\u0662.jpg", "page_003.jpg", "page_010.jpg"), files.sortedWith(PAGE_ORDER).map { it.name })
    }

    @Test fun rejectsNonAsciiPasswords() {
        assertFalse(SecurePdf.isValidPassword("पासवर्ड"))
        assertFalse(SecurePdf.isValidPassword(""))
        assertTrue(SecurePdf.isValidPassword("Abc 12#"))
    }

    @Test fun writesDocx() {
        val text = "— Page 1 —\nHello <world> & co\nनमस्ते\n\n— Page 2 —\nSecond page"
        val pages = DocxWriter.splitPages(text)
        assertEquals(listOf("Hello <world> & co\nनमस्ते", "Second page"), pages)
        val out = ByteArrayOutputStream()
        DocxWriter.write(pages, out)
        val names = mutableListOf<String>()
        ZipInputStream(out.toByteArray().inputStream()).use { z -> while (true) { names += (z.nextEntry ?: break).name } }
        assertEquals(listOf("[Content_Types].xml", "_rels/.rels", "word/document.xml"), names)
        System.getProperty("kagaz.testOut")?.let { File(it, "export.docx").writeBytes(out.toByteArray()) }
    }

    @Test fun singlePageTextHasNoHeader() {
        assertEquals(listOf("Just text"), DocxWriter.splitPages("Just text"))
    }
}
