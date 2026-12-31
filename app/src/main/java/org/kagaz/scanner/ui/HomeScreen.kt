package org.kagaz.scanner.ui

import kotlinx.coroutines.launch
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import org.kagaz.scanner.AppViewModel
import org.kagaz.scanner.QuickActions
import org.kagaz.scanner.Growth
import org.kagaz.scanner.data.QrEntry
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: AppViewModel,
    openDoc: (String) -> Unit,
    openSettings: () -> Unit,
    openQrCreate: () -> Unit,
    pendingAction: String? = null,
    consumeAction: () -> Unit = {},
    pendingPdf: android.net.Uri? = null,
    consumePdf: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var shownQr by remember { mutableStateOf<QrEntry?>(null) }
    val selection = remember { mutableStateListOf<String>() }
    var query by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    val docs by vm.docs.collectAsStateWithLifecycle()
    // Read each time Home is shown, so the card can appear after a scan is saved and stays gone once answered.
    var rateAsk by remember { mutableStateOf(Growth.rateAsk(ctx)) }
    BackHandler(enabled = selection.isNotEmpty()) { selection.clear() }

    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val result = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
            val pages = result?.pages?.map { it.imageUri }.orEmpty()
            if (pages.isNotEmpty()) vm.saveScan(result?.pdf?.uri, pages) { openDoc(it.id); Growth.onScanSaved(activity) }
        }
    }

    fun scanDocument() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(50)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG, GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
            .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { ctx.toast(ctx.getString(R.string.scanner_unavailable, it.message.orEmpty())) }
    }

    val idLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val result = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
            val pages = result?.pages?.map { it.imageUri }.orEmpty()
            if (pages.isNotEmpty()) vm.saveIdCard(pages) { openDoc(it.id); Growth.onScanSaved(activity) }
        }
    }

    fun scanIdCard() {
        ctx.toast(ctx.getString(R.string.scan_id_hint))
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(2)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
            .addOnSuccessListener { idLauncher.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { ctx.toast(ctx.getString(R.string.scanner_unavailable, it.message.orEmpty())) }
    }

    fun scanCode() {
        val options = GmsBarcodeScannerOptions.Builder().enableAutoZoom().build()
        GmsBarcodeScanning.getClient(ctx, options).startScan()
            .addOnSuccessListener { code ->
                val value = code.rawValue ?: return@addOnSuccessListener
                val entry = QrEntry(value, kindOf(code.valueType), System.currentTimeMillis())
                vm.addQr(entry)
                shownQr = entry
            }
            .addOnFailureListener { ctx.toast(ctx.getString(R.string.code_scanner_unavailable, it.message.orEmpty())) }
    }

    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    /** Opens a PDF as a document; with [sign], the document opens on its sign tools. */
    fun openPdf(uri: android.net.Uri, source: String, sign: Boolean) {
        if (importing) return
        importing = true
        scope.launch {
            runCatching { vm.importPdf(uri, source) }
                .onSuccess { (doc, cut) ->
                    if (cut) ctx.toast(ctx.getString(R.string.pdf_first_pages, org.kagaz.scanner.data.MAX_IMPORT_PAGES))
                    if (sign) vm.signOnOpen = doc.id
                    openDoc(doc.id)
                }
                .onFailure { e -> ctx.toast(ctx.getString(if (e is SecurityException) R.string.pdf_locked else R.string.pdf_open_failed)) }
            importing = false
        }
    }
    var signAfterPick by rememberSaveable { mutableStateOf(false) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openPdf(uri, if (signAfterPick) "sign_tile" else "open_tile", signAfterPick)
    }
    fun pickPdf(sign: Boolean) { signAfterPick = sign; pdfPicker.launch(arrayOf("application/pdf")) }
    LaunchedEffect(pendingPdf) {
        pendingPdf?.let { tab = 0; openPdf(it, "other_app", sign = false); consumePdf() }
    }

    LaunchedEffect(pendingAction) {
        when (pendingAction) {
            QuickActions.SCAN_DOC -> { tab = 0; scanDocument() }
            QuickActions.SCAN_QR -> { tab = 1; scanCode() }
        }
        if (pendingAction != null) consumeAction()
    }

    Scaffold(
        topBar = {
            if (selection.isNotEmpty()) {
                TopAppBar(
                    title = { Text(pluralStringResource(R.plurals.n_selected, selection.size, selection.size)) },
                    navigationIcon = { IconButton(onClick = { selection.clear() }) { Icon(Icons.Outlined.Close, stringResource(R.string.clear_selection)) } },
                    actions = {
                        if (selection.size >= 2) TextButton(onClick = {
                            // keep the order the user picked them in
                            val picked = selection.mapNotNull { id -> docs.firstOrNull { it.id == id } }
                            vm.merge(picked) { ctx.toast(ctx.resources.getQuantityString(R.plurals.merged_n_docs, picked.size, picked.size)); selection.clear(); openDoc(it.id) }
                        }) { Icon(Icons.Outlined.MergeType, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.merge)) }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                )
            } else TopAppBar(
                title = { Text(appName(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                actions = {
                    if (tab == 1) {
                        if (vm.qrItems.collectAsStateWithLifecycle().value.isNotEmpty()) TextButton(onClick = { vm.clearQr() }) { Text(stringResource(R.string.clear)) }
                        IconButton(onClick = openQrCreate) { Icon(Icons.Outlined.AddBox, stringResource(R.string.create_qr)) }
                    }
                    IconButton(onClick = { Growth.invite(ctx) }) { Icon(Icons.Outlined.GroupAdd, stringResource(R.string.share_app_friends)) }
                    IconButton(onClick = openSettings) { Icon(Icons.Outlined.Settings, stringResource(R.string.settings)) }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0; }, { Icon(Icons.Outlined.Description, null) }, label = { Text(stringResource(R.string.tab_documents), maxLines = 1) })
                NavigationBarItem(tab == 1, { tab = 1; selection.clear() }, { Icon(Icons.Outlined.QrCode2, null) }, label = { Text(stringResource(R.string.tab_qr), maxLines = 1) })
            }
        },
        floatingActionButton = {
            if (selection.isNotEmpty()) Unit
            else if (tab == 0) ExtendedFloatingActionButton(onClick = ::scanDocument, icon = { Icon(Icons.Outlined.DocumentScanner, null) }, text = { Text(stringResource(R.string.scan)) })
            else ExtendedFloatingActionButton(onClick = ::scanCode, icon = { Icon(Icons.Outlined.QrCodeScanner, null) }, text = { Text(stringResource(R.string.scan_code)) })
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) DocumentsTab(
                vm, query, { query = it }, selection,
                onClick = { id -> if (selection.isEmpty()) openDoc(id) else if (id in selection) selection.remove(id) else selection.add(id) },
                onLongClick = { id -> if (id !in selection) selection.add(id) },
                scanDoc = ::scanDocument, scanCode = ::scanCode, scanId = ::scanIdCard,
                signPdf = { pickPdf(sign = true) }, openPdf = { pickPdf(sign = false) },
                showRate = rateAsk.shouldAsk,
                onRate = { Growth.openPlayListing(ctx); rateAsk = Growth.rateAsk(ctx) },
                onRateLater = { Growth.rateLater(ctx); rateAsk = Growth.rateAsk(ctx) },
            ) else QrTab(vm, openQrCreate) { shownQr = it }
            if (importing) Surface(Modifier.align(Alignment.Center), shape = RoundedCornerShape(24.dp), tonalElevation = 6.dp, shadowElevation = 6.dp) {
                Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp)); Spacer(Modifier.width(16.dp)); Text(stringResource(R.string.opening_pdf))
                }
            }
        }
    }

    shownQr?.let { QrDialog(it, onDismiss = { shownQr = null }, onDelete = { vm.removeQr(it); shownQr = null }) }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(pluralStringResource(R.plurals.delete_n_docs, selection.size, selection.size)) },
        text = { Text(stringResource(R.string.delete_docs_body)) },
        confirmButton = { TextButton(onClick = {
            vm.deleteMany(docs.filter { it.id in selection }); selection.clear(); confirmDelete = false
        }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentsTab(
    vm: AppViewModel,
    query: String,
    onQuery: (String) -> Unit,
    selection: List<String>,
    onClick: (String) -> Unit,
    onLongClick: (String) -> Unit,
    scanDoc: () -> Unit,
    scanCode: () -> Unit,
    scanId: () -> Unit,
    signPdf: () -> Unit,
    openPdf: () -> Unit,
    showRate: Boolean = false,
    onRate: () -> Unit = {},
    onRateLater: () -> Unit = {},
) {
    val all by vm.docs.collectAsStateWithLifecycle()
    val index by vm.index.collectAsStateWithLifecycle()
    vm.version.collectAsStateWithLifecycle().value // recompose when files change in place
    val words = query.lowercase().split(' ').filter { it.isNotBlank() }
    val docs = if (words.isEmpty()) all else all.filter { d -> words.all { w -> index[d.id]?.contains(w) == true } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selection.isEmpty() && query.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Hero(all.size, scanDoc, scanCode, scanId, signPdf, openPdf) }
        if (showRate && selection.isEmpty() && query.isEmpty() && all.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { RateCard(onRate, onRateLater) }
        if (all.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedTextField(
                query, onQuery, Modifier.fillMaxWidth().padding(top = 4.dp),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Outlined.Close, stringResource(R.string.clear_search)) } },
                singleLine = true, shape = RoundedCornerShape(50),
            )
        }
        if (all.isNotEmpty() && docs.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.search_none, query), stringResource(R.string.search_none_body))
        }
        if (all.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.padding(top = 24.dp)) {
                    EmptyState(Icons.Outlined.Inventory2, stringResource(R.string.empty_docs), stringResource(R.string.empty_docs_body))
                }
            }
        } else {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (query.isEmpty()) stringResource(R.string.recent) else pluralStringResource(R.plurals.n_results, docs.size, docs.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            }
        }
        items(docs, key = { it.id }) { doc ->
            val isSel = doc.id in selection
            Card(
                Modifier.combinedClickable(onClick = { onClick(doc.id) }, onLongClick = { onLongClick(doc.id) }),
                colors = CardDefaults.cardColors(containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                border = if (isSel) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                val pages = doc.pages
                Box {
                    pages.firstOrNull()?.let {
                        FileImage(it, 400, Modifier.fillMaxWidth().aspectRatio(0.78f).padding(8.dp).clip(RoundedCornerShape(10.dp)))
                    }
                    if (isSel) Icon(Icons.Outlined.CheckCircle, null, Modifier.align(Alignment.TopStart).padding(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Surface(
                        Modifier.align(Alignment.TopEnd).padding(14.dp),
                        shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.55f),
                    ) {
                        Text("${pages.size}", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(doc.createdAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Quiet, dismissible ask for a Play rating, shown only after Kagaz has helped a few times (see RateAsk). Never a pop-up. */
@Composable
private fun RateCard(onRate: () -> Unit, onLater: () -> Unit) {
    LaunchedEffect(Unit) { org.kagaz.scanner.Analytics.event("rate_card_shown") }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.StarOutline, null, Modifier.padding(top = 2.dp).size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.rate_card_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.rate_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onLater) { Text(stringResource(R.string.rate_card_later)) }
                    TextButton(onClick = onRate) { Text(stringResource(R.string.rate_card_now), fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun Hero(count: Int, scanDoc: () -> Unit, scanCode: () -> Unit, scanId: () -> Unit, signPdf: () -> Unit, openPdf: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(BrandDeep, Brand)))
                .clickable(onClick = scanDoc)
                .padding(20.dp)
        ) {
            Icon(Icons.Outlined.DocumentScanner, null, Modifier.align(Alignment.CenterEnd).size(96.dp).alpha(0.18f), tint = Color.White)
            Column {
                Text(if (count == 0) stringResource(R.string.first_scan) else pluralStringResource(R.plurals.n_docs_saved, count, count), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.scan_a_document), color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                Surface(shape = RoundedCornerShape(50), color = Color.White) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp), tint = BrandDeep)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.open_camera), color = BrandDeep, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile(Icons.Outlined.QrCodeScanner, stringResource(R.string.action_scan_qr), stringResource(R.string.tile_qr_sub), MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, Modifier.weight(1f), scanCode)
            QuickTile(Icons.Outlined.Badge, stringResource(R.string.tile_id), stringResource(R.string.tile_id_sub), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Modifier.weight(1f), scanId)
            QuickTile(Icons.Outlined.TextFields, stringResource(R.string.get_text), stringResource(R.string.tile_text_sub), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Modifier.weight(1f), scanDoc)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile(Icons.Outlined.Draw, stringResource(R.string.tile_sign_pdf), stringResource(R.string.tile_sign_pdf_sub), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Modifier.weight(1f), signPdf)
            QuickTile(Icons.Outlined.FileOpen, stringResource(R.string.tile_open_pdf), stringResource(R.string.tile_open_pdf_sub), MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f), openPdf)
        }
    }
}

@Composable
private fun QuickTile(icon: ImageVector, title: String, sub: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(bg).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 16.dp)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(fg.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = fg)
        }
        Spacer(Modifier.height(12.dp))
        ShrinkText(title, MaterialTheme.typography.titleSmall.copy(color = fg, fontWeight = FontWeight.SemiBold), lines = 2, min = 10)
        Text(sub, color = fg.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QrTab(vm: AppViewModel, onCreate: () -> Unit, onOpen: (QrEntry) -> Unit) {
    val items by vm.qrItems.collectAsStateWithLifecycle()
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(Icons.Outlined.QrCodeScanner, stringResource(R.string.qr_empty), stringResource(R.string.qr_empty_body))
            OutlinedButton(onClick = onCreate, Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp)) {
                Icon(Icons.Outlined.AddBox, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.qr_create_own))
            } }
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        items(items, key = { it.value + it.time }) { e ->
            ListItem(
                modifier = Modifier.clickable { onOpen(e) }.animateItem(),
                leadingContent = { Icon(iconFor(e.kind), null) },
                headlineContent = { Text(e.value, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${kindLabel(e.kind)} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(e.time))}") },
            )
        }
    }
}

@Composable
private fun QrDialog(e: QrEntry, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val wifiPass = if (e.kind == "Wi-Fi") Regex("""P:((?:\\.|[^;])*)""").find(e.value)?.groupValues?.get(1) else null
    val wifiName = if (e.kind == "Wi-Fi") Regex("""S:((?:\\.|[^;])*)""").find(e.value)?.groupValues?.get(1) else null
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(iconFor(e.kind), null) },
        title = { Text(kindLabel(e.kind)) },
        text = {
            Column {
                if (wifiName != null) {
                    Text(stringResource(R.string.wifi_network, wifiName))
                    if (!wifiPass.isNullOrEmpty()) Text(stringResource(R.string.wifi_password, wifiPass))
                } else {
                    Text(e.value)
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.delete_from_history)) }
            }
        },
        confirmButton = {
            when {
                e.kind == "Link" || e.value.startsWith("upi:", true) ->
                    TextButton(onClick = { ctx.openUrl(e.value); onDismiss() }) { Text(stringResource(R.string.open)) }
                e.kind == "Phone" -> TextButton(onClick = { ctx.openUrl("tel:" + e.value.removePrefix("tel:").removePrefix("TEL:")) }) { Text(stringResource(R.string.call)) }
                wifiPass != null -> TextButton(onClick = { ctx.copyText(wifiPass) }) { Text(stringResource(R.string.copy_password)) }
                else -> TextButton(onClick = { ctx.copyText(e.value) }) { Text(stringResource(R.string.copy)) }
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { ctx.shareText(e.value, Growth.caption(ctx)) }) { Text(stringResource(R.string.share)) }
                if (e.kind == "Link" || wifiPass != null) TextButton(onClick = { ctx.copyText(e.value) }) { Text(stringResource(R.string.copy)) }
            }
        },
    )
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Kinds are saved in the history and in backups in English; this is what people see. */
@Composable
private fun kindLabel(kind: String) = stringResource(when (kind) {
    "Link" -> R.string.kind_link
    "Wi-Fi" -> R.string.kind_wifi
    "Contact" -> R.string.kind_contact
    "Phone" -> R.string.kind_phone
    "Email" -> R.string.kind_email
    "SMS" -> R.string.kind_sms
    "Location" -> R.string.kind_location
    "Event" -> R.string.kind_event
    "Product" -> R.string.kind_product
    else -> R.string.kind_text
})

private fun kindOf(type: Int) = when (type) {
    Barcode.TYPE_URL -> "Link"
    Barcode.TYPE_WIFI -> "Wi-Fi"
    Barcode.TYPE_CONTACT_INFO -> "Contact"
    Barcode.TYPE_PHONE -> "Phone"
    Barcode.TYPE_EMAIL -> "Email"
    Barcode.TYPE_SMS -> "SMS"
    Barcode.TYPE_GEO -> "Location"
    Barcode.TYPE_CALENDAR_EVENT -> "Event"
    Barcode.TYPE_PRODUCT, Barcode.TYPE_ISBN -> "Product"
    else -> "Text"
}

private fun iconFor(kind: String) = when (kind) {
    "Link" -> Icons.Outlined.Link
    "Wi-Fi" -> Icons.Outlined.Wifi
    "Contact" -> Icons.Outlined.Person
    "Phone" -> Icons.Outlined.Call
    "Email" -> Icons.Outlined.Email
    "SMS" -> Icons.Outlined.Sms
    "Location" -> Icons.Outlined.Place
    "Event" -> Icons.Outlined.Event
    "Product" -> Icons.Outlined.ShoppingBag
    else -> Icons.Outlined.TextSnippet
}
