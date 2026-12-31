package org.kagaz.scanner.ui

import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.kagaz.scanner.AppViewModel
import org.kagaz.scanner.Analytics
import org.kagaz.scanner.Growth
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(vm: AppViewModel, id: String, onBack: () -> Unit, onEditPages: () -> Unit, onOpenDoc: (String) -> Unit) {
    val ctx = LocalContext.current
    val docs by vm.docs.collectAsStateWithLifecycle()
    val version by vm.version.collectAsStateWithLifecycle()
    val doc = remember(docs, id, version) { vm.doc(id) } ?: run { LaunchedEffect(Unit) { onBack() }; return }
    val pages = remember(doc, version) { doc.pages }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()

    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var shareAsk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var lockAsk by remember { mutableStateOf(false) }
    var pendingLockPw by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf<org.kagaz.scanner.data.MarkKind?>(null) }
    var watermarkAsk by remember { mutableStateOf(false) }
    val savedMarks by vm.savedMarks.collectAsStateWithLifecycle()
    var textAsk by remember { mutableStateOf(false) }
    var editSheet by remember { mutableStateOf(false) }
    var placing by remember { mutableStateOf<Pair<android.graphics.Bitmap, String>?>(null) }
    val activity = ctx as android.app.Activity
    // Back from sending a file on WhatsApp, which drops the message that went with it: offer to send the link.
    var followUp by rememberSaveable { mutableStateOf<String?>(null) }
    LifecycleResumeEffect(Unit) {
        Growth.takeFollowUp(ctx)?.let { followUp = it }
        onPauseOrDispose { }
    }

    val addLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            val r = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
            val uris = r?.pages?.map { it.imageUri }.orEmpty()
            if (uris.isNotEmpty()) { vm.appendPages(doc, uris); ctx.toast(ctx.resources.getQuantityString(R.plurals.added_n_pages, uris.size, uris.size)) }
        }
    }
    fun addPages() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true).setPageLimit(50)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
            .addOnSuccessListener { addLauncher.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { ctx.toast(ctx.getString(R.string.scanner_unavailable, it.message.orEmpty())) }
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            runCatching { vm.exportPdf(doc, uri) }
                .onSuccess { ctx.toast(ctx.getString(R.string.pdf_saved)) }
                .onFailure { ctx.toast(ctx.getString(R.string.save_failed, it.message.orEmpty())) }
        }
    }

    val saveLockedLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val pw = pendingLockPw; pendingLockPw = null
        if (uri != null && pw != null) scope.launch {
            busy = true
            runCatching { vm.saveLockedPdf(doc, pw, uri) }
                .onSuccess { ctx.toast(ctx.getString(R.string.locked_pdf_saved)) }
                .onFailure { ctx.toast(ctx.getString(R.string.save_failed, it.message.orEmpty())) }
            busy = false
        }
    }
    fun startMark(kind: org.kagaz.scanner.data.MarkKind) {
        val saved = vm.mark(kind)
        if (saved != null) placing = saved to kind.key else adding = kind
    }
    // Opened from "Sign a PDF" on Home: go straight to the sign tools.
    LaunchedEffect(id) { if (vm.signOnOpen == id) { vm.signOnOpen = null; editSheet = true } }
    fun exportWord(text: String, source: String) = scope.launch {
        busy = true
        val f = runCatching { vm.wordFile(doc, text, source) }.getOrNull()
        busy = false
        if (f != null) ctx.shareFile(f, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", doc.title + ".docx", Growth.caption(ctx))
        else ctx.toast(ctx.getString(R.string.word_failed))
    }

    fun readText() {
        if (ocrBusy) return
        ocrBusy = true
        scope.launch {
            val r = runCatching { vm.extractText(doc) }
            Analytics.event("extract_text", "script" to vm.ocrScript.value, "ok" to r.isSuccess, "pages" to pages.size)
            ocrText = r.getOrElse { ctx.getString(R.string.read_failed, it.message.orEmpty()) }
            ocrBusy = false
        }
    }
    fun wordFromMenu() {
        if (ocrBusy) return
        ocrBusy = true
        scope.launch {
            val t = runCatching { vm.extractText(doc) }.getOrNull()
            ocrBusy = false
            if (t.isNullOrBlank()) ctx.toast(ctx.getString(R.string.no_text_export)) else exportWord(t, "menu")
        }
    }
    fun saveImages() {
        if (android.os.Build.VERSION.SDK_INT >= 29) scope.launch {
            val n = runCatching { vm.saveImagesToGallery(doc) }.getOrDefault(0)
            ctx.toast(if (n > 0) ctx.resources.getQuantityString(R.plurals.saved_n_images, n, n, "Pictures/Kagaz") else ctx.getString(R.string.images_failed))
        } else ctx.shareImages(pages, Growth.caption(ctx))
    }
    fun shareSmall() {
        busy = true
        scope.launch {
            val f = runCatching { vm.smallPdf(doc) }.getOrNull()
            busy = false
            Analytics.event("share_pdf", "pages" to pages.size, "size" to "small")
            if (f != null) ctx.shareFile(f, "application/pdf", doc.title + ".pdf", Growth.caption(ctx))
            else ctx.toast(ctx.getString(R.string.small_failed))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.rename)) }, { menu = false; renaming = true }, leadingIcon = { Icon(Icons.Outlined.Edit, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.delete)) }, { menu = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Outlined.Delete, null) })
                    }
                },
            )
        },
        bottomBar = {
            BottomAppBar {
                ActionButton(Modifier.weight(1f), Icons.Outlined.Share, stringResource(R.string.share)) {
                    if (doc.pdf.exists()) shareAsk = true else ctx.toast(ctx.getString(R.string.pdf_missing))
                }
                ActionButton(Modifier.weight(1f), Icons.Outlined.Draw, stringResource(R.string.edit_sign)) { editSheet = true }
                ActionButton(Modifier.weight(1f), Icons.Outlined.TextFields, stringResource(R.string.get_text)) { readText() }
                ActionButton(Modifier.weight(1f), Icons.Outlined.PictureAsPdf, stringResource(R.string.open)) {
                    if (doc.pdf.exists()) ctx.openFile(doc.pdf, "application/pdf") else ctx.toast(ctx.getString(R.string.pdf_missing))
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), pageSpacing = 16.dp) { i ->
                Surface(tonalElevation = 2.dp, shadowElevation = 2.dp, modifier = Modifier.fillMaxSize()) {
                    FileImage(pages[i], 1600, Modifier.fillMaxSize(), crop = false)
                }
            }
            Text(
                stringResource(R.string.page_x_of_y, pager.currentPage + 1, pages.size),
                Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            if (ocrBusy || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            followUp?.let { app ->
                FollowUpCard(onSend = { followUp = null; Growth.sendFollowUp(ctx, app) }, onDismiss = { followUp = null })
            }
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(doc.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(doc, name); renaming = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_doc)) },
            text = { Text(stringResource(R.string.delete_doc_body, doc.title)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(doc); onBack() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    ocrText?.let { original ->
        var text by remember(original) { mutableStateOf(original) }
        AlertDialog(
            onDismissRequest = { ocrText = null },
            title = { Text(stringResource(R.string.extracted_text)) },
            text = {
                Column {
                    Text(stringResource(R.string.extracted_body),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 360.dp),
                        placeholder = { Text(stringResource(R.string.no_text)) })
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = text.isNotBlank(), onClick = { exportWord(text, "ocr") }) { Text("Word") }
                    TextButton(onClick = { ctx.copyText(text) }) { Text(stringResource(R.string.copy)) }
                    TextButton(onClick = { ctx.shareText(text, Growth.caption(ctx)) }) { Text(stringResource(R.string.share)) }
                }
            },
        )
    }
    if (lockAsk) {
        var pw by remember { mutableStateOf("") }
        var pw2 by remember { mutableStateOf("") }
        var show by remember { mutableStateOf(false) }
        val valid = org.kagaz.scanner.data.SecurePdf.isValidPassword(pw) && pw.length >= 4
        val match = pw == pw2
        val vt = if (show) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation()
        AlertDialog(
            onDismissRequest = { lockAsk = false },
            icon = { Icon(Icons.Outlined.Lock, null) },
            title = { Text(stringResource(R.string.send_password)) },
            text = {
                Column {
                    Text(stringResource(R.string.lock_body),
                        style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(pw, { pw = it }, label = { Text(stringResource(R.string.password)) }, singleLine = true, visualTransformation = vt,
                        isError = pw.isNotEmpty() && !valid,
                        supportingText = { if (pw.isNotEmpty() && !valid) Text(stringResource(R.string.password_rule)) },
                        trailingIcon = { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, stringResource(R.string.show_password)) } })
                    OutlinedTextField(pw2, { pw2 = it }, label = { Text(stringResource(R.string.password_again)) }, singleLine = true, visualTransformation = vt,
                        isError = pw2.isNotEmpty() && !match, supportingText = { if (pw2.isNotEmpty() && !match) Text(stringResource(R.string.password_mismatch)) })
                    Text(stringResource(R.string.password_note),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(enabled = valid && match, onClick = {
                    lockAsk = false; busy = true
                    scope.launch {
                        val f = runCatching { vm.lockedPdf(doc, pw) }.getOrNull()
                        busy = false
                        if (f != null) ctx.shareFile(f, "application/pdf", doc.title + ".pdf", Growth.caption(ctx))
                        else ctx.toast(ctx.getString(R.string.lock_failed))
                    }
                }) { Text(stringResource(R.string.share)) }
            },
            dismissButton = {
                TextButton(enabled = valid && match, onClick = {
                    lockAsk = false; pendingLockPw = pw
                    saveLockedLauncher.launch(doc.title.replace(Regex("[\\\\/:*?\"<>|]"), "_") + " (${ctx.getString(R.string.file_locked)}).pdf")
                }) { Text(stringResource(R.string.save_to_phone)) }
            },
        )
    }
    adding?.let { kind ->
        AddMarkFlow(vm, kind, onDismiss = { adding = null }) { bmp -> adding = null; placing = bmp to kind.key }
    }
    if (watermarkAsk) pages.firstOrNull()?.let { first ->
        WatermarkDialog(first, onDismiss = { watermarkAsk = false }) { mark ->
            watermarkAsk = false; busy = true
            scope.launch {
                runCatching { vm.watermark(doc, mark) }
                    .onSuccess { ctx.toast(ctx.getString(R.string.watermarked_done)); onOpenDoc(it.id) }
                    .onFailure { ctx.toast(ctx.getString(R.string.page_failed, it.message.orEmpty())) }
                busy = false
            }
        }
    }
    if (textAsk) {
        TextStampDialog(onDismiss = { textAsk = false }) { bmp -> textAsk = false; placing = bmp to "text" }
    }
    placing?.let { (bmp, kind) ->
        val page = pages.getOrNull(pager.currentPage)
        if (page == null) { placing = null; return@let }
        val markKind = org.kagaz.scanner.data.MarkKind.entries.firstOrNull { it.key == kind }
        PlaceOnPageDialog(
            page = page, overlay = bmp,
            title = if (markKind != null) stringResource(R.string.place_your_mark, markWord(markKind)) else stringResource(R.string.place_text),
            onDismiss = { placing = null },
            onRedraw = markKind?.let { k -> { placing = null; adding = k } },
            pageCount = pages.size,
            everyPageFirst = markKind == org.kagaz.scanner.data.MarkKind.INITIALS,
        ) { fx, fy, fw, everyPage ->
            placing = null; busy = true
            scope.launch {
                runCatching { vm.stamp(doc, if (everyPage) pages else listOf(page), bmp, fx, fy, fw, kind) }
                    .onSuccess { ctx.toast(when (markKind) { null -> ctx.getString(R.string.text_added); org.kagaz.scanner.data.MarkKind.SIGNATURE -> ctx.getString(R.string.signed); else -> ctx.getString(R.string.mark_added) }) }
                    .onFailure { ctx.toast(ctx.getString(R.string.page_failed, it.message.orEmpty())) }
                busy = false
            }
        }
    }
    if (shareAsk) {
        ToolSheet(stringResource(R.string.share_or_save), onDismiss = { shareAsk = false }) { close ->
            ToolRow(Icons.Outlined.Share, stringResource(R.string.send_small), stringResource(R.string.send_small_sub)) { close(); shareSmall() }
            ToolRow(Icons.Outlined.HighQuality, stringResource(R.string.send_full), stringResource(R.string.send_full_sub)) {
                close()
                Analytics.event("share_pdf", "pages" to pages.size, "size" to "original")
                ctx.shareFile(doc.pdf, "application/pdf", doc.title + ".pdf", Growth.caption(ctx))
            }
            ToolRow(Icons.Outlined.Lock, stringResource(R.string.send_password), stringResource(R.string.send_password_sub)) { close(); lockAsk = true }
            ToolRow(Icons.Outlined.Description, stringResource(R.string.send_word), stringResource(R.string.send_word_sub)) { close(); wordFromMenu() }
            ToolRow(Icons.Outlined.Image, stringResource(R.string.send_photo), null) {
                close()
                pages.getOrNull(pager.currentPage)?.let { ctx.shareFile(it, "image/jpeg", doc.title, Growth.caption(ctx)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            ToolRow(Icons.Outlined.Download, stringResource(R.string.save_pdf), stringResource(R.string.save_pdf_sub)) {
                close(); saveLauncher.launch(doc.title.replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".pdf")
            }
            ToolRow(Icons.Outlined.PhotoLibrary, stringResource(R.string.save_gallery), stringResource(R.string.save_gallery_sub)) { close(); saveImages() }
        }
    }
    if (editSheet) {
        ToolSheet(stringResource(R.string.edit_sign), onDismiss = { editSheet = false }) { close ->
            org.kagaz.scanner.data.MarkKind.entries.forEach { kind ->
                ToolRow(markIcon(kind), stringResource(R.string.add_mark_to_page, markWord(kind)),
                    stringResource(if (kind in savedMarks) R.string.mark_ready else R.string.mark_add_sub)) { close(); startMark(kind) }
            }
            ToolRow(Icons.Outlined.TextFields, stringResource(R.string.add_text), stringResource(R.string.add_text_sub)) { close(); textAsk = true }
            ToolRow(Icons.Outlined.BrandingWatermark, stringResource(R.string.watermark), stringResource(R.string.watermark_sub)) { close(); watermarkAsk = true }
            ToolRow(Icons.Outlined.AddAPhoto, stringResource(R.string.add_pages), null) { close(); addPages() }
            ToolRow(Icons.Outlined.RotateRight, stringResource(R.string.rotate_page), null) {
                close(); pages.getOrNull(pager.currentPage)?.let { vm.rotatePage(doc, it) }
            }
            ToolRow(Icons.Outlined.ViewAgenda, stringResource(R.string.organise_pages), null) { close(); onEditPages() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { onDismiss() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text(title, Modifier.padding(start = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
            content(close)
        }
    }
}

@Composable
private fun FollowUpCard(onSend: () -> Unit, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.follow_up), Modifier.weight(1f).padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onSend) { Text(stringResource(R.string.send_link)) }
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, stringResource(R.string.dismiss)) }
        }
    }
}

@Composable
private fun ToolRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String?, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp),
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(title) },
        supportingContent = sub?.let { { Text(it) } },
        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
    )
}

@Composable
private fun ActionButton(modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null)
            ShrinkText(label, MaterialTheme.typography.labelSmall.copy(textAlign = TextAlign.Center), lines = 2, min = 9)
        }
    }
}
