package org.kagaz.scanner

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.kagaz.scanner.ui.DocumentScreen
import org.kagaz.scanner.ui.FeedbackScreen
import org.kagaz.scanner.ui.HomeScreen
import org.kagaz.scanner.ui.KagazTheme
import org.kagaz.scanner.ui.OnboardingScreen
import org.kagaz.scanner.ui.PageEditorScreen
import org.kagaz.scanner.ui.QrCreateScreen
import org.kagaz.scanner.ui.SettingsScreen
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    /** Set by the widget / tile / shortcut; consumed by HomeScreen. */
    private var pendingAction by mutableStateOf<String?>(null)

    /** A PDF another app opened or shared with us; consumed by HomeScreen. */
    private var pendingPdf by mutableStateOf<android.net.Uri?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pendingAction = intent.action?.takeIf { it == QuickActions.SCAN_DOC || it == QuickActions.SCAN_QR }
        pendingAction?.let { Analytics.event("quick_action", "action" to it.substringAfterLast('.')) }
        pdfIn(intent)?.let { pendingPdf = it }
    }

    /** A PDF in [intent]. Some file managers send VIEW without a type, so then the type comes from the file itself. */
    private fun pdfIn(intent: Intent): android.net.Uri? {
        val type = intent.type ?: intent.data?.let { runCatching { contentResolver.getType(it) }.getOrNull() }
        return if (type?.equals("application/pdf", true) != true) null else when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        else -> null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Analytics.init(this, getSharedPreferences("app", MODE_PRIVATE).getBoolean("analytics", true))
        if (savedInstanceState == null) onNewIntent(intent)
        if (savedInstanceState == null) Growth.onOpened(this) // counts app starts for the quiet Rate card
        setContent {
            KagazTheme {
                val prefs = remember { getSharedPreferences("app", MODE_PRIVATE) }
                // Skip the intro when the user came in through a quick action.
                var onboarded by remember { mutableStateOf(prefs.getBoolean("onboarded", false) || pendingAction != null || pendingPdf != null) }
                if (!onboarded) {
                    OnboardingScreen(onDone = {
                        prefs.edit().putBoolean("onboarded", true).apply()
                        Analytics.event("onboarding_complete")
                        onboarded = true
                    })
                    return@KagazTheme
                }
                val nav = rememberNavController()
                LaunchedEffect(pendingAction) {
                    if (pendingAction != null) nav.popBackStack("home", inclusive = false)
                }
                LaunchedEffect(pendingPdf) {
                    if (pendingPdf != null) nav.popBackStack("home", inclusive = false)
                }
                DisposableEffect(nav) {
                    val l = androidx.navigation.NavController.OnDestinationChangedListener { _, dest, _ ->
                        Analytics.screen(dest.route?.substringBefore("/{") ?: "unknown")
                    }
                    nav.addOnDestinationChangedListener(l)
                    onDispose { nav.removeOnDestinationChangedListener(l) }
                }
                NavHost(nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            vm,
                            openDoc = { nav.navigate("doc/$it") },
                            openSettings = { nav.navigate("settings") },
                            openQrCreate = { nav.navigate("qr/create") },
                            pendingAction = pendingAction,
                            consumeAction = { pendingAction = null },
                            pendingPdf = pendingPdf,
                            consumePdf = { pendingPdf = null },
                        )
                    }
                    composable("doc/{id}") { entry ->
                        val id = entry.arguments?.getString("id").orEmpty()
                        DocumentScreen(vm, id, onBack = { nav.popBackStack() }, onEditPages = { nav.navigate("doc/$id/pages") }, onOpenDoc = { nav.navigate("doc/$it") })
                    }
                    composable("doc/{id}/pages") { entry ->
                        PageEditorScreen(
                            vm, entry.arguments?.getString("id").orEmpty(),
                            onClose = { nav.popBackStack() },
                            openDoc = { newId -> nav.navigate("doc/$newId") { popUpTo("home") } },
                        )
                    }
                    composable("settings") {
                        SettingsScreen(vm, onBack = { nav.popBackStack() }, onShowIntro = { onboarded = false },
                            onFeedback = { nav.navigate("feedback") })
                    }
                    composable("feedback") { FeedbackScreen(onBack = { nav.popBackStack() }) }
                    composable("qr/create") { QrCreateScreen(onBack = { nav.popBackStack() }) }
                }
            }
        }
    }
}
