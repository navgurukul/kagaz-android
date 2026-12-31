package org.kagaz.scanner.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kagaz.scanner.AppViewModel
import org.kagaz.scanner.R
import org.kagaz.scanner.data.MarkCutout
import org.kagaz.scanner.data.MarkKind
import org.kagaz.scanner.data.Watermark
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun markName(kind: MarkKind): String = stringResource(
    when (kind) { MarkKind.SIGNATURE -> R.string.mark_signature; MarkKind.INITIALS -> R.string.mark_initials; MarkKind.STAMP -> R.string.mark_stamp }
)

/** The mark's name as it reads inside a sentence: "Add your signature". */
@Composable
fun markWord(kind: MarkKind): String = stringResource(
    when (kind) { MarkKind.SIGNATURE -> R.string.mark_signature_word; MarkKind.INITIALS -> R.string.mark_initials_word; MarkKind.STAMP -> R.string.mark_stamp_word }
)

fun markIcon(kind: MarkKind) = when (kind) {
    MarkKind.SIGNATURE -> Icons.Outlined.Draw
    MarkKind.INITIALS -> Icons.Outlined.Gesture
    MarkKind.STAMP -> Icons.Outlined.Approval
}

/**
 * Adds or replaces a saved mark: the person draws it, or picks a photo of it on paper and we cut it out.
 * Calls [onSaved] with the saved mark, or [onDismiss] if they stop.
 */
@Composable
fun AddMarkFlow(vm: AppViewModel, kind: MarkKind, onDismiss: () -> Unit, onSaved: (Bitmap) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf("choose") } // choose, draw, working, preview
    var cutout by remember { mutableStateOf<Bitmap?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) { step = "choose"; return@rememberLauncherForActivityResult }
        step = "working"
        scope.launch {
            val bmp = withContext(Dispatchers.Default) { runCatching { decodePhoto(ctx, uri)?.let { MarkCutout.fromPhoto(it) } }.getOrNull() }
            if (bmp == null) { ctx.toast(ctx.getString(R.string.mark_not_found)); step = "choose" }
            else { cutout = bmp; step = "preview" }
        }
    }
    fun save(bmp: Bitmap, source: String) = scope.launch {
        runCatching { vm.saveMark(kind, bmp, source) }
            .onSuccess { onSaved(bmp) }
            .onFailure { ctx.toast(ctx.getString(R.string.save_failed, it.message.orEmpty())); onDismiss() }
    }
    when (step) {
        "choose" -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(markIcon(kind), null) },
            title = { Text(stringResource(R.string.add_your_mark, markWord(kind))) },
            text = {
                Column {
                    Text(stringResource(R.string.mark_saved_note), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    ChoiceRow(Icons.Outlined.Gesture, stringResource(R.string.draw_it), stringResource(R.string.draw_it_sub)) { step = "draw" }
                    ChoiceRow(Icons.Outlined.AddPhotoAlternate, stringResource(R.string.upload_photo), stringResource(R.string.upload_photo_sub)) {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        )
        "draw" -> SignaturePadDialog(
            title = stringResource(R.string.draw_your_mark, markWord(kind)),
            onDismiss = { step = "choose" },
        ) { bmp -> step = "working"; save(bmp, "drawn") }
        "working" -> Dialog(onDismissRequest = {}) {
            Surface(shape = RoundedCornerShape(24.dp)) {
                Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp)); Spacer(Modifier.width(16.dp)); Text(stringResource(R.string.working))
                }
            }
        }
        "preview" -> cutout?.let { bmp ->
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(stringResource(R.string.cutout_title)) },
                text = {
                    Column {
                        Checkerboard(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp))) {
                            Image(bmp.asImageBitmap(), markName(kind), Modifier.fillMaxSize().padding(12.dp), contentScale = ContentScale.Fit)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(R.string.cutout_note), style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = { Button(onClick = { step = "working"; save(bmp, "photo") }) { Text(stringResource(R.string.use_this)) } },
                dismissButton = {
                    TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text(stringResource(R.string.try_another))
                    }
                },
            )
        }
    }
}

/** Reads a picked photo at a size good enough for a mark, turned the right way up where the phone allows. */
private fun decodePhoto(ctx: android.content.Context, uri: Uri): Bitmap? {
    if (android.os.Build.VERSION.SDK_INT >= 28) {
        val src = android.graphics.ImageDecoder.createSource(ctx.contentResolver, uri)
        return android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > 2000) decoder.setTargetSampleSize(long / 2000 + 1)
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1400) sample *= 2
    return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}

@Composable
private fun ChoiceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column { Text(title, style = MaterialTheme.typography.titleSmall); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A light grey checkerboard, the usual way to show that the area around a cut-out is see-through. */
@Composable
fun Checkerboard(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier) {
        Canvas(Modifier.matchParentSize()) {
            val cell = 10.dp.toPx()
            drawRect(Color.White)
            var y = 0f; var row = 0
            while (y < size.height) {
                var x = if (row % 2 == 0) 0f else cell
                while (x < size.width) { drawRect(Color(0xFFE6E6E6), androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Size(cell, cell)); x += cell * 2 }
                y += cell; row++
            }
        }
        content()
    }
}

/** Settings: the saved signature, initials and stamp, to add, replace or delete. */
@Composable
fun SavedMarksSection(vm: AppViewModel) {
    val saved by vm.savedMarks.collectAsStateWithLifecycle()
    val version by vm.version.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf<MarkKind?>(null) }
    var deleting by remember { mutableStateOf<MarkKind?>(null) }
    Column {
        MarkKind.entries.forEach { kind ->
            val has = kind in saved
            ListItem(
                leadingContent = {
                    Checkerboard(Modifier.size(width = 72.dp, height = 40.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))) {
                        if (has) {
                            val img = remember(kind, version) { BitmapFactory.decodeFile(vm.markFile(kind).path)?.asImageBitmap() }
                            img?.let { Image(it, markName(kind), Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit) }
                        } else Icon(markIcon(kind), null, Modifier.align(Alignment.Center), tint = MaterialTheme.colorScheme.outline)
                    }
                },
                headlineContent = { Text(markName(kind)) },
                supportingContent = { Text(stringResource(if (has) R.string.mark_saved else R.string.mark_not_added)) },
                trailingContent = {
                    Row {
                        if (has) IconButton(onClick = { deleting = kind }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                        TextButton(onClick = { adding = kind }) { Text(stringResource(if (has) R.string.replace else R.string.add)) }
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
    }
    adding?.let { kind -> AddMarkFlow(vm, kind, onDismiss = { adding = null }) { adding = null } }
    deleting?.let { kind ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_mark_q, markWord(kind))) },
            text = { Text(stringResource(R.string.delete_mark_body)) },
            confirmButton = { TextButton(onClick = { vm.deleteMark(kind); deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Watermark: pick the words and look, see it on the first page, then make a watermarked copy. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatermarkDialog(page: File, onDismiss: () -> Unit, onApply: (Watermark) -> Unit) {
    val today = remember { SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date()) }
    val presets = listOf(
        stringResource(R.string.wm_copy), stringResource(R.string.wm_confidential), stringResource(R.string.wm_draft),
        stringResource(R.string.wm_kyc_only, today),
    )
    var mark by remember { mutableStateOf(Watermark(presets[0])) }
    val base = remember(page) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(page.path, o)
        var s = 1; while (o.outWidth / (s * 2) >= 700) s *= 2
        BitmapFactory.decodeFile(page.path, BitmapFactory.Options().apply { inSampleSize = s })
    }
    var preview by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(mark, base) {
        val b = base ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) {
            val copy = b.copy(Bitmap.Config.ARGB_8888, true)
            mark.draw(android.graphics.Canvas(copy), copy.width, copy.height)
            copy.asImageBitmap()
        }
    }
    val hostView = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val bars = remember(hostView) {
        androidx.core.view.ViewCompat.getRootWindowInsets(hostView)?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
    val topPad = with(density) { (bars?.top ?: 0).toDp() }
    val bottomPad = with(density) { (bars?.bottom ?: 0).toDp() }.coerceAtLeast(16.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(top = topPad, bottom = bottomPad).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.watermark), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.watermark_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    preview?.let { Image(it, stringResource(R.string.preview), Modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant), contentScale = ContentScale.Fit) }
                        ?: CircularProgressIndicator()
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    OutlinedTextField(mark.text, { mark = mark.copy(text = it.take(60)) }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.watermark_text)) }, singleLine = true)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        presets.forEach { p -> SuggestionChip(onClick = { mark = mark.copy(text = p) }, label = { Text(p) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.colour), Modifier.width(88.dp), style = MaterialTheme.typography.labelLarge)
                        listOf(Watermark.GREY, Watermark.RED, Watermark.BLUE).forEach { c ->
                            Box(
                                Modifier.padding(6.dp).size(32.dp).clip(RoundedCornerShape(50)).background(Color(c))
                                    .border(3.dp, if (mark.colour == c) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(50))
                                    .clickable { mark = mark.copy(colour = c) },
                            )
                        }
                    }
                    LabeledSlider(stringResource(R.string.wm_strength), mark.opacity, 0.1f..0.7f) { mark = mark.copy(opacity = it) }
                    LabeledSlider(stringResource(R.string.size), mark.size, 0.03f..0.14f) { mark = mark.copy(size = it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(mark.slanted, { mark = mark.copy(slanted = true) }, { Text(stringResource(R.string.wm_slanted)) })
                        FilterChip(!mark.slanted, { mark = mark.copy(slanted = false) }, { Text(stringResource(R.string.wm_straight)) })
                        Spacer(Modifier.width(8.dp))
                        FilterChip(mark.repeat, { mark = mark.copy(repeat = true) }, { Text(stringResource(R.string.wm_repeat)) })
                        FilterChip(!mark.repeat, { mark = mark.copy(repeat = false) }, { Text(stringResource(R.string.wm_once)) })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    Button(enabled = mark.text.isNotBlank(), onClick = { onApply(mark.copy(text = mark.text.trim())) }) { Text(stringResource(R.string.make_watermarked_copy)) }
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(88.dp), style = MaterialTheme.typography.labelLarge)
        Slider(value, onChange, Modifier.weight(1f), valueRange = range)
    }
}
