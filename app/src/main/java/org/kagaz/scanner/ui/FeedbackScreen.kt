package org.kagaz.scanner.ui

import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import org.kagaz.scanner.Analytics
import org.kagaz.scanner.BuildConfig

/**
 * Feedback goes to an AgentMail inbox through the user's own email app.
 * Kagaz never uploads it: the user sees the whole message and taps Send themselves,
 * and no API key ships inside the APK.
 */
object Feedback {
    const val ADDRESS = "kagaz-feedback@agentmail.to"
    /** Sent to the team in English (the subject says which), shown to people in their language. */
    val kinds = listOf("Problem" to R.string.fb_problem, "Idea" to R.string.fb_idea, "Praise" to R.string.fb_praise, "Other" to R.string.fb_other)

    fun deviceLine(): String =
        "Kagaz ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"

    fun subject(kind: String) = "Kagaz feedback: $kind"

    fun body(message: String, includeDevice: Boolean): String = buildString {
        append(message.trim())
        if (includeDevice) append("\n\n—\n").append(deviceLine())
    }

    /** Opens the email app with everything filled in. Returns false if the phone has no email app. */
    fun send(ctx: Context, kind: String, message: String, includeDevice: Boolean): Boolean {
        val subject = subject(kind)
        val body = body(message, includeDevice)
        // Some mail apps read the mailto: query, others the extras, so set both.
        val uri = Uri.parse("mailto:$ADDRESS?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri)
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(ADDRESS))
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, body)
        return try {
            ctx.startActivity(Intent.createChooser(intent, ctx.getString(R.string.fb_send_with)))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeedbackScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var kind by rememberSaveable { mutableStateOf(Feedback.kinds.first().first) }
    var message by rememberSaveable { mutableStateOf("") }
    var includeDevice by rememberSaveable { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.send_feedback)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.fb_intro),
                style = MaterialTheme.typography.bodyLarge,
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Feedback.kinds.forEach { (k, label) ->
                    FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(stringResource(label)) })
                }
            }

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                label = { Text(stringResource(R.string.fb_message)) },
                placeholder = {
                    Text(
                        when (kind) {
                            "Problem" -> stringResource(R.string.fb_hint_problem)
                            "Idea" -> stringResource(R.string.fb_hint_idea)
                            "Praise" -> stringResource(R.string.fb_hint_praise)
                            else -> stringResource(R.string.fb_hint_other)
                        }
                    )
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            Row(
                Modifier.fillMaxWidth().clickable { includeDevice = !includeDevice },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(includeDevice, { includeDevice = it })
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.fb_device), style = MaterialTheme.typography.bodyLarge)
                    Text(Feedback.deviceLine(), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Button(
                onClick = {
                    Analytics.event("feedback_send", "kind" to kind.lowercase(), "device" to includeDevice)
                    if (!Feedback.send(ctx, kind, message, includeDevice)) {
                        ctx.getSystemService(android.content.ClipboardManager::class.java)
                            .setPrimaryClip(android.content.ClipData.newPlainText("Kagaz", Feedback.body(message, includeDevice)))
                        android.widget.Toast.makeText(ctx, ctx.getString(R.string.fb_no_email, Feedback.ADDRESS),
                            android.widget.Toast.LENGTH_LONG).show()
                    }
                },
                enabled = message.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.fb_send))
            }

            Text(
                stringResource(R.string.fb_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.fb_write, Feedback.ADDRESS),
                Modifier.clickable { ctx.copyText(Feedback.ADDRESS) },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
