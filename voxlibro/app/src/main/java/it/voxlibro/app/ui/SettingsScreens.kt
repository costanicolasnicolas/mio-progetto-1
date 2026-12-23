package it.voxlibro.app.ui

import android.content.pm.PackageManager
import android.net.TrafficStats
import android.os.Process
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.voxlibro.app.BuildConfig
import it.voxlibro.app.data.ThemeMode
import it.voxlibro.app.engine.Catalog
import it.voxlibro.app.net.ModelSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(models: () -> Unit, privacy: () -> Unit, licenses: () -> Unit, history: () -> Unit) {
    val app = app(); val p by app.settings.flow.collectAsStateWithLifecycle(); val scope = rememberCoroutineScope(); var cache by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { cache = withContext(Dispatchers.IO) { app.cache.size() } }
    Page("Impostazioni") { pad -> Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Head("Aspetto")
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) { ThemeMode.entries.forEach { m -> FilterChip(p.theme == m, { app.settings.update { it.copy(theme = m) } }, { Text(m.label) }) } }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { Text("Dimensione del testo: ${p.textSize}"); Slider(p.textSize.toFloat(), { v -> app.settings.update { it.copy(textSize = v.toInt()) } }, valueRange = 14f..30f, steps = 15) }
        Head("Ascolto")
        Column(Modifier.padding(horizontal = 20.dp)) { Text("Velocità predefinita: ${speedLabel(p.speed)}"); Slider(p.speed, { app.narrator.setSpeed((it * 20).toInt() / 20f) }, valueRange = .75f..2f, steps = 24) }
        Link(Icons.Rounded.History, "Cronologia", "Sessioni di ascolto", history)
        Head("Memoria")
        Link(Icons.Rounded.Storage, "Modelli vocali", "Installa o rimuovi", models)
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Text("Audio già generato: ${mb(cache)} su ${p.cacheMb} MB"); Slider(p.cacheMb.toFloat(), { v -> val m = (v / 100).toInt() * 100; app.settings.update { it.copy(cacheMb = m) }; app.cache.limitBytes = m.toLong() shl 20 }, valueRange = 200f..3000f)
            OutlinedButton({ scope.launch { withContext(Dispatchers.IO) { app.cache.clear() }; cache = 0 } }, enabled = cache > 0) { Text("Svuota") } }
        Head("Privacy")
        if (ModelSource.ONLINE) ListItem({ Text("Solo offline") }, supportingContent = { Text("Blocca anche il download dei modelli") }, trailingContent = { Switch(p.offline, { v -> app.settings.update { it.copy(offline = v) } }) })
        Link(Icons.Rounded.VerifiedUser, "Verifica la privacy", "Permessi e traffico di rete reali", privacy)
        Link(Icons.Rounded.Description, "Licenze", "Voci, modelli e librerie", licenses)
        Text("VoxLibro ${BuildConfig.VERSION_NAME}", Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}

@Composable private fun Head(t: String) = Text(t, Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
@Composable private fun Link(i: androidx.compose.ui.graphics.vector.ImageVector, t: String, s: String, f: () -> Unit) = ListItem({ Text(t) }, Modifier.clickable(onClick = f), supportingContent = { Text(s) }, leadingContent = { Icon(i, null) }, trailingContent = { Icon(Icons.Rounded.ChevronRight, null) })

@Composable
fun PrivacyScreen(back: () -> Unit) {
    val app = app(); var bytes by remember { mutableLongStateOf(0L) }; val uid = Process.myUid()
    LaunchedEffect(Unit) { while (true) { bytes = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0) + TrafficStats.getUidTxBytes(uid).coerceAtLeast(0); delay(1000) } }
    val perms = remember { app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().map { it.substringAfterLast('.') }.filter { !it.startsWith("DYNAMIC") } }
    val names = mapOf("INTERNET" to "Internet (solo per scaricare modelli)", "WAKE_LOCK" to "Tenere attiva la lettura a schermo spento", "FOREGROUND_SERVICE" to "Lavorare in secondo piano", "FOREGROUND_SERVICE_MEDIA_PLAYBACK" to "Riproduzione in secondo piano", "FOREGROUND_SERVICE_DATA_SYNC" to "Installazione ed esportazione in secondo piano", "FOREGROUND_SERVICE_MEDIA_PROCESSING" to "Esportazione audio in secondo piano", "POST_NOTIFICATIONS" to "Mostrare i controlli nella tendina")
    Page("Verifica la privacy", back) { pad -> Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val net = "INTERNET" in perms
        Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) { Column(Modifier.padding(16.dp).fillMaxWidth()) {
            Text(if (net) "Può scaricare modelli, nient'altro" else "Non può collegarsi a Internet", style = MaterialTheme.typography.titleLarge)
            Text(if (net) "La rete si usa solo quando premi Scarica." else "Questa versione non ha il permesso di rete: è Android a impedire ogni connessione.")
        } }
        Column { Text("Traffico di rete dell'app dall'accensione del telefono", style = MaterialTheme.typography.titleSmall); Text(if (bytes == 0L) "0 byte" else mb(bytes), style = MaterialTheme.typography.headlineLarge); Text("Il dato arriva da Android e si aggiorna ogni secondo.", style = MaterialTheme.typography.bodySmall) }
        Text("Permessi richiesti", style = MaterialTheme.typography.titleMedium)
        perms.forEach { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)); Text(names[it] ?: it) } }
        Text("Nessun accesso a contatti, SMS, notifiche altrui, posizione, microfono o accessibilità. I libri restano nella memoria privata dell'app.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}

@Composable
fun LicensesScreen(back: () -> Unit) {
    Page("Licenze", back) { pad -> Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        availableModels().forEach { m -> Text(m.name, style = MaterialTheme.typography.titleMedium); Text("${m.credit}\nLicenza ${m.license}: ${m.licenseUrl}", style = MaterialTheme.typography.bodyMedium) }
        Text("Voci", style = MaterialTheme.typography.titleMedium)
        Catalog.voices.filter { v -> availableModels().any { it.id == v.modelId } }.forEach { Text("${it.name}: ${it.license}" + if (it.file != it.id) ", voce “${it.file}” del catalogo Kyutai" else "", style = MaterialTheme.typography.bodyMedium) }
        Text("Librerie", style = MaterialTheme.typography.titleMedium)
        Text("ONNX Runtime (MIT)\nLAME 3.100 (LGPL 2.0 o successiva), libreria separata libvoxmp3.so\nPDFBox-Android (Apache 2.0)\nAndroidX, Media3, Room, WorkManager, Compose, Kotlin (Apache 2.0)\nLiterata (SIL Open Font License 1.1)", style = MaterialTheme.typography.bodyMedium)
        Text("Le voci sono sintetiche. Non usare l'app per far credere che un testo sia stato letto da una persona reale.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}
