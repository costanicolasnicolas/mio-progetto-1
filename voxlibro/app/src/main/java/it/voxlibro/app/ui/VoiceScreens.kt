package it.voxlibro.app.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import it.voxlibro.app.App
import it.voxlibro.app.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Riproduce campioni e anteprime fuori dal lettore principale. */
class Sampler(private val app: App) {
    private var mp: MediaPlayer? = null
    var playing by mutableStateOf<String?>(null); private set
    fun toggle(v: Voice) { if (playing == v.id) { stop(); return }; start(v.id) { m -> app.assets.openFd(v.sample).use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) } } }
    fun play(key: String, f: File) = start(key) { it.setDataSource(f.path) }
    private fun start(key: String, src: (MediaPlayer) -> Unit) {
        stop(); app.narrator.pause()
        mp = MediaPlayer().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()); src(this); setOnCompletionListener { stop() }; prepare(); start() }
        playing = key
    }
    fun stop() { mp?.release(); mp = null; playing = null }
}
@Composable fun rememberSampler(): Sampler { val app = app(); val s = remember { Sampler(app) }; DisposableEffect(s) { onDispose { s.stop() } }; return s }

@Composable
fun VoicesScreen(preview: (String) -> Unit, models: () -> Unit) {
    val app = app(); val prefs by app.settings.flow.collectAsStateWithLifecycle(); val sampler = rememberSampler(); val packs = availableModels(); var tag by remember { mutableStateOf<String?>(null) }
    val voices = Catalog.voices.filter { v -> packs.any { it.id == v.modelId } }; val current = Catalog.voice(prefs.voiceId)
    Page("Voci", actions = { TextButton(models) { Text("Modelli") } }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) { FilterChip(tag == null, { tag = null }, { Text("Tutte") }); voices.flatMap { it.tags }.distinct().forEach { t -> FilterChip(tag == t, { tag = if (tag == t) null else t }, { Text(t) }) } } }
            items(voices.filter { tag == null || tag in it.tags }, key = { it.id }) { v ->
                val m = Catalog.model(v); val st by app.models.state(m).collectAsStateWithLifecycle(); val sel = v.id == current.id
                Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clickable { preview(v.id) }, colors = CardDefaults.cardColors(if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)) {
                    Row(Modifier.padding(start = 6.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ sampler.toggle(v) }) { Icon(if (sampler.playing == v.id) Icons.Rounded.StopCircle else Icons.Rounded.PlayCircle, if (sampler.playing == v.id) "Ferma" else "Ascolta un campione di ${v.name}", Modifier.size(36.dp), tint = MaterialTheme.colorScheme.secondary) }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.name, style = MaterialTheme.typography.titleLarge); Text(v.description, style = MaterialTheme.typography.bodyMedium)
                            Text("${v.language} · ${v.tags.joinToString(" · ")}\n${m.name}, ${mb(m.bytes)} · ${v.license}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when { sel -> Icon(Icons.Rounded.CheckCircle, "Voce in uso", tint = MaterialTheme.colorScheme.primary); st is ModelStore.State.Ready -> TextButton({ app.narrator.setVoice(v) }) { Text("Usa") }; st is ModelStore.State.Installing -> CircularProgressIndicator({ (st as ModelStore.State.Installing).fraction }, Modifier.size(24.dp)); else -> TextButton({ ModelWorker.start(app, m) }) { Text("Scarica") } }
                    }
                }
            }
        }
    }
}

@Composable
fun PreviewScreen(id: String?, back: () -> Unit) {
    val app = app(); val v = Catalog.voice(id); val m = Catalog.model(v); val st by app.models.state(m).collectAsStateWithLifecycle(); val sampler = rememberSampler(); val scope = rememberCoroutineScope(); val prefs by app.settings.flow.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("Era una notte buia e tempestosa. «Chi va là?», gridò il vecchio marinaio, ma nessuno rispose.") }; var job by remember { mutableStateOf<Job?>(null) }; var error by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    Page(v.name, back) { pad -> Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(v.description, style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(text, { if (it.length <= 400) text = it }, Modifier.fillMaxWidth(), label = { Text("Testo di prova") }, minLines = 4, supportingText = { Text("${text.length}/400") })
        Button({
            if (sampler.playing != null) { sampler.stop(); return@Button }
            busy = true; error = null
            job = scope.launch {
                val f = File(app.cacheDir, "anteprima.wav"); val self = coroutineContext[Job]
                runCatching { withContext(Dispatchers.IO) {
                    val parts = it.voxlibro.app.text.Segmenter.segment(text).map { s -> app.speech.speak(s.text, v, s.pauseMs) { self?.isActive == false } }
                    val all = FloatArray(parts.sumOf { it.samples.size }); var p = 0; parts.forEach { it.samples.copyInto(all, p); p += it.samples.size }
                    Wav.write(f, Pcm(all, parts.first().sampleRate))
                } }.onSuccess { sampler.play("anteprima", f) }.onFailure { if (self?.isActive != false) error = it.message ?: "Anteprima non riuscita." }
                busy = false
            }
        }, Modifier.fillMaxWidth(), enabled = st is ModelStore.State.Ready && !busy && text.any { it.isLetterOrDigit() }) {
            if (busy) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Genero la voce") } else Text(if (sampler.playing != null) "Ferma" else "Ascolta questo testo")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (st !is ModelStore.State.Ready) OutlinedButton({ ModelWorker.start(app, m) }, Modifier.fillMaxWidth()) { Text("Installa il modello (${mb(m.bytes)})") }
        else OutlinedButton({ app.narrator.setVoice(v); back() }, Modifier.fillMaxWidth(), enabled = Catalog.voice(prefs.voiceId).id != v.id) { Text(if (Catalog.voice(prefs.voiceId).id == v.id) "Voce in uso" else "Usa questa voce") }
        Text("Modello: ${m.summary}\nLicenza della voce: ${v.license}\nLicenza del modello: ${m.license}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
}

@Composable
fun ModelsScreen(back: () -> Unit) {
    val app = app(); val scope = rememberCoroutineScope(); val packs = availableModels(); var confirm by remember { mutableStateOf<ModelPack?>(null) }
    Page("Modelli vocali", back) { pad -> Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        packs.forEach { m ->
            val s by app.models.state(m).collectAsStateWithLifecycle()
            Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) { Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(m.name, style = MaterialTheme.typography.titleLarge); Text(m.summary); Text("${mb(m.bytes)} · ${m.license} · ${Catalog.voices.count { it.modelId == m.id }} voci", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (val x = s) {
                    is ModelStore.State.Ready -> OutlinedButton({ confirm = m }) { Text("Rimuovi") }
                    is ModelStore.State.Installing -> { LinearProgressIndicator({ x.fraction }, Modifier.fillMaxWidth()); TextButton({ ModelWorker.cancel(app, m) }) { Text("Annulla") } }
                    is ModelStore.State.Failed -> { Text(x.reason, color = MaterialTheme.colorScheme.error); Button({ ModelWorker.start(app, m) }) { Text("Riprova") } }
                    is ModelStore.State.Missing -> Button({ ModelWorker.start(app, m) }) { Text(if (m.files.first().url == null) "Installa" else "Scarica") }
                }
            } }
        }
        Text("Ogni file è controllato con la sua impronta SHA-256 prima di essere usato.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } }
    confirm?.let { m -> AlertDialog({ confirm = null }, { TextButton({ confirm = null; app.narrator.pause(); scope.launch(Dispatchers.IO) { app.speech.release(); app.models.remove(m) } }) { Text("Rimuovi") } }, dismissButton = { TextButton({ confirm = null }) { Text("Annulla") } }, title = { Text("Rimuovere ${m.name}?") }, text = { Text("Liberi ${mb(m.bytes)}. Puoi reinstallarlo quando vuoi.") }) }
}
