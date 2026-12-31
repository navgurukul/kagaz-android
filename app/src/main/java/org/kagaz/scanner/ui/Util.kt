package org.kagaz.scanner.ui

import org.kagaz.scanner.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.Text
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The app's name in the phone's language, e.g. कागज़ or Papel (res/values-xx). */
@Composable
fun appName() = androidx.compose.ui.res.stringResource(R.string.app_name)

/** In India by phone region or clock, whatever the language: many phones there are set to English (US). */
fun isIndia() = java.util.Locale.getDefault().country == "IN" ||
    java.util.TimeZone.getDefault().id in setOf("Asia/Kolkata", "Asia/Calcutta")

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.copyText(text: String) {
    val cm = getSystemService(ClipboardManager::class.java)
    cm.setPrimaryClip(ClipData.newPlainText("Kagaz", text))
    toast(getString(R.string.copied))
}

fun Context.uriFor(file: File): Uri = FileProvider.getUriForFile(this, "$packageName.files", file)

fun Context.shareFile(file: File, mime: String, name: String, caption: String? = null) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uriFor(file))
        putExtra(Intent.EXTRA_SUBJECT, name)
        caption?.let { putExtra(Intent.EXTRA_TEXT, it) }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    // Photos keep their caption on WhatsApp; PDFs and Word files don't, so note if WhatsApp is picked.
    val followUp = caption != null && !mime.startsWith("image/")
    startActivity(if (followUp) Intent.createChooser(send, getString(R.string.share), org.kagaz.scanner.ShareTargetReceiver.sender(this))
        else Intent.createChooser(send, getString(R.string.share)))
}

/** Share several page images at once (used on Android 9 and older instead of saving to the gallery). */
fun Context.shareImages(files: List<File>, caption: String? = null) {
    val uris = ArrayList(files.map { uriFor(it) })
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "image/jpeg"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        caption?.let { putExtra(Intent.EXTRA_TEXT, it) }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(send, getString(R.string.share_pages)))
}

fun Context.shareText(text: String, caption: String? = null) {
    val full = if (caption == null) text else "$text\n\n$caption"
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, full), getString(R.string.share)))
}

fun Context.openFile(file: File, mime: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(file), mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: ActivityNotFoundException) {
        toast(getString(R.string.no_app_file))
    }
}

fun Context.openUrl(url: String) {
    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    catch (e: Exception) { toast(getString(R.string.no_app_link)) }
}

/** Tiny async thumbnail loader — avoids pulling in an image library. */
@Composable
fun FileImage(file: File, maxPx: Int, modifier: Modifier = Modifier, crop: Boolean = true) {
    val stamp = file.lastModified() to file.length()
    var bmp by remember(file, stamp) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file, stamp, maxPx) {
        bmp = withContext(Dispatchers.IO) { decodeSampled(file, maxPx) }
    }
    val b = bmp
    if (b != null) {
        Image(b.asImageBitmap(), null, modifier, contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

private fun decodeSampled(file: File, maxPx: Int): Bitmap? {
    if (!file.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxPx || bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** Text that gets smaller, down to [min] sp, until it fits in [lines] without cutting a word in two. Some languages need
 *  far more room than English. */
@Composable
fun ShrinkText(text: String, style: TextStyle, lines: Int, min: Int) {
    var size by remember(text) { mutableFloatStateOf(style.fontSize.value) }
    val smallest = size <= min
    Text(
        text, style = style.copy(fontSize = size.sp, lineHeight = (size * 1.2f).sp),
        maxLines = if (smallest) lines + 1 else lines, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!smallest && (it.hasVisualOverflow || it.splitsWord())) size = maxOf(size * 0.94f, min.toFloat()) },
    )
}

/** True if a line ends in the middle of a word. Chinese, Thai and others write without spaces, so there it is normal. */
private fun TextLayoutResult.splitsWord(): Boolean {
    val text = layoutInput.text.text
    return (0 until lineCount - 1).any { line ->
        val end = getLineEnd(line)
        end in 1 until text.length && !text[end - 1].isWhitespace() && text[end - 1] !in "-/" && text[end].isLetter() && UNSPACED.none { it == Character.UnicodeScript.of(text[end].code) }
    }
}

private val UNSPACED = listOf(
    Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HANGUL,
    Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER, Character.UnicodeScript.MYANMAR,
)
