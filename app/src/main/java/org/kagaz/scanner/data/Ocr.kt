package org.kagaz.scanner.data

import org.kagaz.scanner.R
import android.content.Context
import android.net.Uri
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

data class OcrScript(val id: String, val title: Int, val sample: String)

/** On-device OCR via Google Play services models. Every non-Latin model also reads
 *  English. Results are cached per document and script. */
object Ocr {
    const val LATIN = "latin"
    const val DEVANAGARI = "devanagari"
    const val CHINESE = "chinese"
    const val JAPANESE = "japanese"
    const val KOREAN = "korean"

    val scripts = listOf(
        OcrScript(LATIN, R.string.ocr_latin, "English, French, Spanish, Indonesian…"),
        OcrScript(DEVANAGARI, R.string.ocr_devanagari, "हिन्दी, मराठी, नेपाली, संस्कृत"),
        OcrScript(CHINESE, R.string.ocr_chinese, "简体中文, 繁體中文"),
        OcrScript(JAPANESE, R.string.ocr_japanese, "日本語"),
        OcrScript(KOREAN, R.string.ocr_korean, "한국어"),
    )

    /** What to read until the person picks something in Settings: the writing of their phone's language. */
    fun defaultScript(language: String = java.util.Locale.getDefault().language): String = when (language) {
        "hi", "mr", "ne", "sa" -> DEVANAGARI
        "zh" -> CHINESE
        "ja" -> JAPANESE
        "ko" -> KOREAN
        else -> LATIN
    }

    /** Start of 17 Dec 2026 IST. Before 1.7.0 (17 Dec 2026) every phone read Latin until the person picked otherwise. */
    const val PHONE_LANGUAGE_DEFAULT_SINCE = 1_797_445_800_000L

    /** The script to read with. A choice made in Settings always wins. Without one, an install from before
     *  1.7.0 keeps Latin, so an update never changes how someone's documents are read; a newer install
     *  follows the phone's language. */
    fun startScript(saved: String?, firstInstallMillis: Long, language: String = java.util.Locale.getDefault().language): String =
        saved ?: if (firstInstallMillis < PHONE_LANGUAGE_DEFAULT_SINCE) LATIN else defaultScript(language)

    /** Fetch a model unasked only on Wi-Fi or another unmetered network: the models are large,
     *  and Latin already comes with the app. */
    fun shouldPrefetch(script: String, metered: Boolean): Boolean = script != LATIN && !metered

    fun client(script: String): TextRecognizer = TextRecognition.getClient(
        when (script) {
            DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
            CHINESE -> ChineseTextRecognizerOptions.Builder().build()
            JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
            KOREAN -> KoreanTextRecognizerOptions.Builder().build()
            else -> TextRecognizerOptions.DEFAULT_OPTIONS
        }
    )

    /** Ask Play services to fetch a language model now (it downloads in the background,
     *  outside our app — Kagaz itself still has no internet permission). */
    suspend fun prefetch(context: Context, script: String) {
        val recognizer = client(script)
        try {
            ModuleInstall.getClient(context)
                .installModules(ModuleInstallRequest.newBuilder().addApi(recognizer).build())
                .await()
        } finally {
            recognizer.close()
        }
    }

    suspend fun extract(context: Context, doc: ScanDoc, script: String): String {
        val cache = doc.textFile(script)
        if (cache.exists()) return cache.readText()
        val recognizer = client(script)
        try {
            val pages = doc.pages
            val text = pages.mapIndexed { i, page ->
                val result = recognizer.process(InputImage.fromFilePath(context, Uri.fromFile(page))).await()
                if (pages.size > 1) "— Page ${i + 1} —\n${result.text}" else result.text
            }.joinToString("\n\n").trim()
            cache.writeText(text)
            return text
        } finally {
            recognizer.close()
        }
    }
}
