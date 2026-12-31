package org.kagaz.scanner

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks the translated strings that carry the Play link and the Rate card, in every language. */
class StringsTest {
    private val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
    private val files = res.listFiles()!!.filter { it.name.startsWith("values") }.map { File(it, "strings.xml") }.filter { it.exists() }

    private fun value(xml: String, name: String) = Regex("""<string name="$name">(.*?)</string>""").find(xml)?.groupValues?.get(1)

    @Test fun everyShareLineKeepsTheLink() {
        files.forEach { f ->
            val xml = f.readText()
            listOf("credit", "invite").forEach { key ->
                value(xml, key)?.let { assertTrue("${f.parentFile.name} $key has no link", it.contains("%1\$s")) }
            }
        }
    }

    @Test fun rateCardIsInEveryLanguage() {
        val translated = files.filter { value(it.readText(), "rate_sub") != null }
        assertTrue(translated.size > 70)
        translated.forEach { f ->
            val xml = f.readText()
            listOf("rate_card_title", "rate_card_now", "rate_card_later").forEach { key ->
                assertTrue("${f.parentFile.name} is missing $key", !value(xml, key).isNullOrBlank())
            }
        }
    }
}
