package org.kagaz.scanner.ui

import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.kagaz.scanner.AppViewModel
import org.kagaz.scanner.data.Ocr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit, onShowIntro: () -> Unit, onFeedback: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val script by vm.ocrScript.collectAsStateWithLifecycle()
    val analyticsOn by vm.analyticsOn.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf<String?>(null) }

    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = "Backing up…"
            runCatching { vm.backup(uri) }
                .onSuccess { ctx.toast(ctx.getString(R.string.backup_saved)) }
                .onFailure { ctx.toast(ctx.getString(R.string.backup_failed, it.message.orEmpty())) }
            busy = null
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = "Restoring…"
            runCatching { vm.restore(uri) }
                .onSuccess { ctx.toast(ctx.resources.getQuantityString(R.plurals.restored_n_docs, it, it)) }
                .onFailure { ctx.toast(ctx.getString(R.string.restore_failed, it.message.orEmpty())) }
            busy = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth()) }

            Section(stringResource(R.string.your_marks))
            SavedMarksSection(vm)
            Text(
                stringResource(R.string.your_marks_note),
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section(stringResource(R.string.ocr_language))
            Ocr.scripts.forEach { s -> ScriptOption(stringResource(s.title), s.sample, script == s.id) { vm.setOcrScript(s.id) } }
            Text(
                stringResource(R.string.ocr_note),
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section(stringResource(R.string.quick_access))
            Row(icon = Icons.Outlined.Widgets, title = stringResource(R.string.widgets_title),
                sub = stringResource(R.string.widgets_body)) {}

            Section(stringResource(R.string.backup))
            Row(icon = Icons.Outlined.CloudUpload, title = stringResource(R.string.backup_all),
                sub = stringResource(R.string.backup_all_sub)) {
                backupLauncher.launch("kagaz-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".zip")
            }
            Row(icon = Icons.Outlined.SettingsBackupRestore, title = stringResource(R.string.restore),
                sub = stringResource(R.string.restore_sub)) {
                restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
            }

            Section(stringResource(R.string.privacy))
            ListItem(
                modifier = Modifier.clickable { vm.setAnalytics(!analyticsOn) },
                leadingContent = { Icon(Icons.Outlined.Insights, null) },
                headlineContent = { Text(stringResource(R.string.stats)) },
                supportingContent = { Text(stringResource(R.string.stats_sub)) },
                trailingContent = { Switch(analyticsOn, { vm.setAnalytics(it) }) },
            )
            Row(icon = Icons.Outlined.Shield, title = stringResource(R.string.private_title),
                sub = stringResource(R.string.private_sub)) {}

            Section(stringResource(R.string.share_section))
            Row(icon = Icons.Outlined.GroupAdd, title = stringResource(R.string.share_app_family),
                sub = stringResource(R.string.share_app_sub)) { org.kagaz.scanner.Growth.invite(ctx) }
            var credit by remember { mutableStateOf(org.kagaz.scanner.Growth.creditOn(ctx)) }
            ListItem(
                modifier = Modifier.clickable { credit = !credit; org.kagaz.scanner.Growth.setCredit(ctx, credit) },
                leadingContent = { Icon(Icons.Outlined.Campaign, null) },
                headlineContent = { Text(stringResource(R.string.mention)) },
                supportingContent = { Text(stringResource(R.string.mention_sub)) },
                trailingContent = { Switch(credit, { credit = it; org.kagaz.scanner.Growth.setCredit(ctx, it) }) },
            )

            Section(stringResource(R.string.feedback))
            Row(icon = Icons.Outlined.Feedback, title = stringResource(R.string.send_feedback),
                sub = stringResource(R.string.feedback_sub), onClick = onFeedback)
            Row(icon = Icons.Outlined.StarRate, title = stringResource(R.string.rate),
                sub = stringResource(R.string.rate_sub)) { org.kagaz.scanner.Growth.openPlayListing(ctx) }

            Section(stringResource(R.string.about))
            Row(icon = Icons.Outlined.WorkspacePremium, title = stringResource(R.string.all_free),
                sub = stringResource(R.string.all_free_sub)) {}
            DonateCard()
            Row(icon = Icons.Outlined.AutoAwesome, title = stringResource(R.string.show_intro), sub = null) { vm.resetOnboarding(); onShowIntro() }
            Text("${appName()} ${org.kagaz.scanner.BuildConfig.VERSION_NAME}", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DonateCard() {
    val ctx = LocalContext.current
    Card(
        onClick = {
            org.kagaz.scanner.Analytics.event("donate_click")
            ctx.openUrl("https://www.navgurukul.org/donate")
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Icon(Icons.Outlined.Favorite, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.donate_by), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.donate_body),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.donate_line),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(14.dp))
            Button(onClick = {
                org.kagaz.scanner.Analytics.event("donate_click")
                ctx.openUrl("https://www.navgurukul.org/donate")
            }) {
                Icon(Icons.Outlined.VolunteerActivism, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.donate))
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ScriptOption(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.selectable(selected, onClick = onClick),
        leadingContent = { RadioButton(selected, null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(sub) },
    )
}

@Composable
private fun Row(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(title) },
        supportingContent = sub?.let { { Text(it) } },
    )
}
