package org.kagaz.scanner.ui

import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val INK = 0xFF0D2A6B.toInt() // dark blue, like a pen

/** Draw a signature, initials or stamp with a finger. Returns a cropped, transparent bitmap. */
@Composable
fun SignaturePadDialog(title: String, onDismiss: () -> Unit, onDone: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Box(
                    Modifier.fillMaxWidth().height(220.dp).background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline)
                        .pointerInput(Unit) {
                            padSize = size
                            detectDragGestures(
                                onDragStart = { current = listOf(it) },
                                onDrag = { change, _ -> current = current + change.position },
                                onDragEnd = { if (current.size > 1) strokes += current; current = emptyList() },
                            )
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        (strokes + listOf(current)).forEach { pts ->
                            if (pts.size < 2) return@forEach
                            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                            drawPath(path, Color(INK), style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                    if (strokes.isEmpty() && current.isEmpty())
                        Text(stringResource(R.string.sign_here), Modifier.align(Alignment.Center), color = Color.Gray)
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.mark_saved_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = strokes.isNotEmpty(), onClick = { onDone(renderStrokes(strokes, 4f * 2.6f)) }) { Text(stringResource(R.string.use_this)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear() }) { Text(stringResource(R.string.clear)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

private fun renderStrokes(strokes: List<List<Offset>>, width: Float): Bitmap {
    val all = strokes.flatten()
    val pad = width * 2
    val minX = all.minOf { it.x } - pad; val minY = all.minOf { it.y } - pad
    val w = (all.maxOf { it.x } + pad - minX).toInt().coerceAtLeast(1)
    val h = (all.maxOf { it.y } + pad - minY).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = INK; style = android.graphics.Paint.Style.STROKE; strokeWidth = width
        strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    strokes.forEach { pts ->
        val p = android.graphics.Path()
        p.moveTo(pts[0].x - minX, pts[0].y - minY)
        pts.drop(1).forEach { p.lineTo(it.x - minX, it.y - minY) }
        c.drawPath(p, paint)
    }
    return bmp
}

/** Type text (a name, date, "Approved"...) to place on the page. */
@Composable
fun TextStampDialog(onDismiss: () -> Unit, onDone: (Bitmap) -> Unit) {
    val today = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date()) }
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_text_title)) },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.text_label)) }, singleLine = false, maxLines = 3)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { text = today }, label = { Text(today) })
                    val approved = stringResource(R.string.approved)
                    AssistChip(onClick = { text = approved }, label = { Text(approved) })
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.add_text_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onDone(renderText(text.trim())) }) { Text(stringResource(R.string.next)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun renderText(text: String): Bitmap {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = INK; textSize = 72f; typeface = android.graphics.Typeface.DEFAULT
    }
    val lines = text.lines()
    val fm = paint.fontMetrics
    val lineH = fm.descent - fm.ascent
    val w = (lines.maxOf { paint.measureText(it) } + 16).toInt().coerceAtLeast(1)
    val h = (lineH * lines.size + 16).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    lines.forEachIndexed { i, l -> c.drawText(l, 8f, 8 - fm.ascent + i * lineH, paint) }
    return bmp
}

/** Shows the page; the user drags [overlay] into place and picks its size. With [pageCount] > 1 they can also
 *  put it on every page (initials on each page, a stamp on each page). */
@Composable
fun PlaceOnPageDialog(
    page: File,
    overlay: Bitmap,
    title: String,
    onDismiss: () -> Unit,
    onRedraw: (() -> Unit)?,
    pageCount: Int = 1,
    everyPageFirst: Boolean = false,
    onPlace: (fx: Float, fy: Float, fw: Float, everyPage: Boolean) -> Unit,
) {
    var everyPage by remember { mutableStateOf(everyPageFirst && pageCount > 1) }
    val aspect = remember(page) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(page.path, o)
        if (o.outWidth > 0) o.outWidth.toFloat() / o.outHeight else 0.707f
    }
    val ovAspect = overlay.width.toFloat() / overlay.height
    // Wide marks (a signature) start at a third of the page width; small ones (initials, a round stamp) smaller.
    var fw by remember { mutableFloatStateOf(if (overlay.width >= overlay.height * 2) 0.35f else 0.2f) }
    var fx by remember { mutableFloatStateOf(0.55f) }
    var fy by remember { mutableFloatStateOf((0.97f - 0.35f * aspect / ovAspect).coerceIn(0f, 0.8f)) }
    val image = remember(overlay) { overlay.asImageBitmap() }
    // Dialog windows don't get the activity's insets on every Android version, so read the
    // system bar sizes from the activity's view and pad by them ourselves.
    val hostView = androidx.compose.ui.platform.LocalView.current
    val density0 = LocalDensity.current
    val bars = remember(hostView) {
        androidx.core.view.ViewCompat.getRootWindowInsets(hostView)
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
    val topPad = with(density0) { (bars?.top ?: 0).toDp() }
    val bottomPad = with(density0) { (bars?.bottom ?: 0).toDp() }.coerceAtLeast(24.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(top = topPad, bottom = bottomPad).padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.drag_hint), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    BoxWithConstraints(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 0.7f).background(Color.White)) {
                        val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
                        val density = LocalDensity.current
                        FileImage(page, 1600, Modifier.fillMaxSize(), crop = false)
                        val ow = fw * boxW; val oh = ow / ovAspect
                        Image(
                            image, stringResource(R.string.item_to_place),
                            Modifier
                                .offset { IntOffset((fx * boxW).toInt(), (fy * boxH).toInt()) }
                                .size(with(density) { ow.toDp() }, with(density) { oh.toDp() })
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                                .pointerInput(boxW, boxH) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        fx = (fx + drag.x / boxW).coerceIn(0f, 1f - fw)
                                        fy = (fy + drag.y / boxH).coerceIn(0f, (1f - fw * aspect / ovAspect).coerceAtLeast(0f))
                                    }
                                },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.size), style = MaterialTheme.typography.labelMedium)
                Slider(fw, {
                    fw = it
                    fx = fx.coerceIn(0f, 1f - it)
                    fy = fy.coerceIn(0f, (1f - it * aspect / ovAspect).coerceAtLeast(0f))
                }, valueRange = 0.1f..0.9f)
                if (pageCount > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(everyPage, { everyPage = it })
                    Text(stringResource(R.string.on_every_page, pageCount), style = MaterialTheme.typography.bodyMedium)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (onRedraw != null) TextButton(onClick = onRedraw) { Text(stringResource(R.string.change)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    Button(onClick = { onPlace(fx, fy, fw, everyPage) }) { Text(stringResource(R.string.place_on_page)) }
                }
            }
        }
    }
}
