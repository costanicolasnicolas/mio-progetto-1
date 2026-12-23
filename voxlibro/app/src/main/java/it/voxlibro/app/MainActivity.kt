package it.voxlibro.app

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.navigation.compose.*
import com.google.common.util.concurrent.ListenableFuture
import it.voxlibro.app.engine.Catalog
import it.voxlibro.app.engine.ModelStore
import it.voxlibro.app.engine.ModelWorker
import it.voxlibro.app.importer.ImportException
import it.voxlibro.app.net.ModelSource
import it.voxlibro.app.player.PlaybackService
import it.voxlibro.app.ui.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Importazione in corso: sopravvive alla rotazione e al cambio di schermata. */
object ImportCenter {
    data class Status(val name: String, val fraction: Float, val error: String? = null)
    val status = MutableStateFlow<Status?>(null)
    private var job: Job? = null

    fun start(app: App, uris: List<Uri>) {
        if (job?.isActive == true) return
        job = app.scope.launch {
            for ((i, u) in uris.withIndex()) {
                val label = if (uris.size > 1) "Libro ${i + 1} di ${uris.size}" else "Importazione"
                status.value = Status(label, 0f)
                try { app.library.import(u) { f -> status.value = Status(label, f) } }
                catch (e: ImportException) { status.value = Status(label, 0f, e.message); return@launch }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { status.value = Status(label, 0f, "Il file non è accessibile."); return@launch }
            }
            status.value = null
        }
    }
    fun cancel() { job?.cancel(); status.value = null }
}

class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null
    private val openPlayer = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as App
        // Il modello incluso nell'APK si installa da solo al primo avvio.
        val first = Catalog.models.first()
        if (app.models.state(first).value is ModelStore.State.Missing && ModelSource.available(app, first)) ModelWorker.start(app, first)
        if (savedInstanceState == null) handle(intent)
        setContent { val prefs by app.settings.flow.collectAsStateWithLifecycle(); VoxTheme(prefs.theme) { Root(openPlayer) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent) {
        if (i.getBooleanExtra("player", false)) openPlayer.value = true
        if (i.action == Intent.ACTION_VIEW) i.data?.let { ImportCenter.start(application as App, listOf(it)) }
    }

    /** Il controller tiene collegato il servizio, che passa in primo piano da solo quando parte l'audio. */
    override fun onStart() { super.onStart(); controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync() }
    override fun onStop() { controller?.let { MediaController.releaseFuture(it) }; controller = null; super.onStop() }
}

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val tabs = listOf(Tab("home", "Home", Icons.Rounded.Home), Tab("library", "Libreria", Icons.AutoMirrored.Rounded.MenuBook), Tab("voices", "Voci", Icons.Rounded.RecordVoiceOver), Tab("settings", "Impostazioni", Icons.Rounded.Settings))

@Composable
private fun Root(openPlayer: MutableStateFlow<Boolean>) {
    val app = app(); val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val now by app.narrator.now.collectAsStateWithLifecycle()
    val import by ImportCenter.status.collectAsStateWithLifecycle()
    val open by openPlayer.collectAsStateWithLifecycle()
    LaunchedEffect(open) { if (open) { openPlayer.value = false; if (nav.currentDestination?.route != "player") nav.navigate("player") } }

    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun listen(id: Long) {
        // Serve a mostrare i controlli nella tendina; la lettura funziona anche se viene negato.
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        app.narrator.openBook(id); nav.navigate("player") { launchSingleTop = true }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) ImportCenter.start(app, it) }
    val pick = { picker.launch(arrayOf("application/pdf", "application/epub+zip", "text/plain", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/octet-stream")) }
    val main = route == null || tabs.any { it.route == route }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Column {
                if (now.book != null && route != "player") MiniPlayer(now, onOpen = { nav.navigate("player") { launchSingleTop = true } }, padBottom = !main)
                if (main) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    tabs.forEach { t -> NavigationBarItem(route == t.route, { nav.navigate(t.route) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } }, { Icon(t.icon, null) }, label = { Text(t.label) }) }
                }
            }
        },
    ) { pad ->
        NavHost(nav, "home", Modifier.padding(pad).consumeWindowInsets(pad),
            enterTransition = { fadeIn(tween(180)) }, exitTransition = { fadeOut(tween(120)) }, popEnterTransition = { fadeIn(tween(180)) }, popExitTransition = { fadeOut(tween(120)) }) {
            composable("home") { HomeScreen(::listen, pick, { nav.navigate("history") }, { nav.navigate("voices") { popUpTo("home") { saveState = true }; launchSingleTop = true } }) }
            composable("library") { LibraryScreen(::listen, pick) }
            composable("voices") { VoicesScreen({ nav.navigate("preview/$it") }, { nav.navigate("models") }) }
            composable("settings") { SettingsScreen({ nav.navigate("models") }, { nav.navigate("privacy") }, { nav.navigate("licenses") }, { nav.navigate("history") }) }
            composable("preview/{id}") { PreviewScreen(it.arguments?.getString("id"), nav::popBackStack) }
            composable("models") { ModelsScreen(nav::popBackStack) }
            composable("privacy") { PrivacyScreen(nav::popBackStack) }
            composable("licenses") { LicensesScreen(nav::popBackStack) }
            composable("history") { HistoryScreen(::listen, nav::popBackStack) }
            composable("player", enterTransition = { slideInVertically(tween(280)) { it } }, popExitTransition = { slideOutVertically(tween(240)) { it } }) { PlayerScreen(nav::popBackStack) }
        }
        import?.let { s -> ImportDialog(s) }
    }
}
