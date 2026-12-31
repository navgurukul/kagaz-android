package org.kagaz.scanner.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.kagaz.scanner.AppViewModel
import java.io.File

/** Reorder / delete pages, or pull selected pages out into a new document (split). */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PageEditorScreen(vm: AppViewModel, id: String, onClose: () -> Unit, openDoc: (String) -> Unit) {
    val ctx = LocalContext.current
    val doc = remember(id) { vm.doc(id) } ?: run { LaunchedEffect(Unit) { onClose() }; return }
    val pages = remember { mutableStateListOf<File>().apply { addAll(doc.pages) } }
    val selected = remember { mutableStateListOf<File>() }
    var saving by remember { mutableStateOf(false) }
    val changed = pages.toList() != doc.pages

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selected.isEmpty()) stringResource(R.string.edit_pages) else pluralStringResource(R.plurals.n_selected, selected.size, selected.size)) },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, stringResource(R.string.cancel)) } },
                actions = {
                    TextButton(enabled = changed && pages.isNotEmpty() && !saving, onClick = {
                        saving = true
                        vm.setPages(doc, pages.toList()) { onClose() }
                    }) { Text(stringResource(R.string.save)) }
                },
            )
        },
        bottomBar = {
            if (selected.isNotEmpty()) BottomAppBar {
                TextButton(onClick = {
                    val ordered = pages.filter { it in selected }
                    vm.extractPages(doc, ordered) { ctx.toast(ctx.getString(R.string.new_doc_created)); openDoc(it.id) }
                }) { Icon(Icons.Outlined.CallSplit, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.extract_pages)) }
                Spacer(Modifier.weight(1f))
                TextButton(enabled = selected.size < pages.size, onClick = {
                    pages.removeAll(selected.toSet()); selected.clear()
                }) { Icon(Icons.Outlined.Delete, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.remove)) }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.edit_pages_hint),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(pages, key = { _, f -> f.path }) { i, file ->
                    val isSel = file in selected
                    Card(
                        onClick = { if (isSel) selected.remove(file) else selected.add(file) },
                        modifier = Modifier.animateItem(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            FileImage(file, 240, Modifier.width(64.dp).aspectRatio(0.75f).clip(RoundedCornerShape(8.dp)))
                            Spacer(Modifier.width(16.dp))
                            Text(stringResource(R.string.page_n, i + 1), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            if (isSel) Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            IconButton(enabled = i > 0, onClick = { pages.add(i - 1, pages.removeAt(i)) }) { Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.move_up)) }
                            IconButton(enabled = i < pages.lastIndex, onClick = { pages.add(i + 1, pages.removeAt(i)) }) { Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.move_down)) }
                        }
                    }
                }
            }
        }
    }
}
