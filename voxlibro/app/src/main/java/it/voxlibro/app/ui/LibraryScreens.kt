package it.voxlibro.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.voxlibro.app.ImportCenter
import it.voxlibro.app.data.Book
import it.voxlibro.app.engine.Catalog
import it.voxlibro.app.engine.ModelStore
import it.voxlibro.app.player.NowPlaying
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private fun left(b: Book) = if (b.finished) "Finito" else if (b.readChars == 0L) span((b.totalChars / 13.3 * 1120).toLong()) else "${(b.progress * 100).toInt()}% · restano ${span(((b.totalChars - b.readChars) / 13.3 * 1120).toLong())}"

@Composable
fun HomeScreen(listen: (Long) -> Unit, pick: () -> Unit, history: () -> Unit, voices: () -> Unit) {
    val app = app(); val books by app.library.dao.all().collectAsStateWithLifecycle(null); val prefs by app.settings.flow.collectAsStateWithLifecycle()
    val model = Catalog.models.first(); val ms by app.models.state(model).collectAsStateWithLifecycle()
    val list = books ?: return
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("VoxLibro", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
            IconButton(history) { Icon(Icons.Rounded.History, "Cronologia") }; IconButton(pick) { Icon(Icons.Rounded.Add, "Importa un libro") }
        } }
        item { ModelBanner(ms, model) }
        if (list.isEmpty()) item { Spacer(Modifier.height(48.dp)); Empty(Icons.AutoMirrored.Rounded.MenuBook, "Il tuo primo audiolibro", "Scegli un PDF, un EPUB, un documento Word o un testo. Resta sul telefono, sempre.", "Scegli un file", pick) }
        list.firstOrNull { !it.finished && it.lastPlayedAt > 0 }?.let { b -> item {
            Card(Modifier.padding(20.dp).fillMaxWidth().clickable { listen(b.id) }, colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(b, 92.dp); Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Continua ad ascoltare", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp)); Text(b.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(12.dp)); LinearProgressIndicator({ b.progress }, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondary, trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .15f))
                        Spacer(Modifier.height(6.dp)); Text(left(b), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } }
        if (list.isNotEmpty()) {
            item { Text("Aggiunti di recente", Modifier.padding(start = 20.dp, top = 12.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge) }
            item { LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(list.sortedByDescending { it.addedAt }.take(12), key = { it.id }) { b -> Column(Modifier.width(116.dp).clickable { listen(b.id) }) { Cover(b, 116.dp); Spacer(Modifier.height(8.dp)); Text(b.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) } }
            } }
            val v = Catalog.voice(prefs.voiceId)
            item { ListItem({ Text("Voce: ${v.name}") }, Modifier.padding(top = 20.dp).clickable(onClick = voices), supportingContent = { Text(v.description) }, leadingContent = { Icon(Icons.Rounded.RecordVoiceOver, null, tint = MaterialTheme.colorScheme.secondary) }, trailingContent = { Icon(Icons.Rounded.ChevronRight, null) }) }
        }
    }
}

@Composable
private fun ModelBanner(s: ModelStore.State, m: it.voxlibro.app.engine.ModelPack) {
    val ctx = app()
    when (s) {
        is ModelStore.State.Installing -> Column(Modifier.padding(20.dp)) { Text("Preparo le voci. Succede solo la prima volta.", style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(8.dp)); LinearProgressIndicator({ s.fraction }, Modifier.fillMaxWidth()) }
        is ModelStore.State.Failed -> Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) { Text(s.reason, Modifier.weight(1f), color = MaterialTheme.colorScheme.error); TextButton({ it.voxlibro.app.engine.ModelWorker.start(ctx, m) }) { Text("Riprova") } }
        is ModelStore.State.Missing -> Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) { Text("Le voci non sono installate.", Modifier.weight(1f)); TextButton({ it.voxlibro.app.engine.ModelWorker.start(ctx, m) }) { Text("Installa") } }
        else -> {}
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(listen: (Long) -> Unit, pick: () -> Unit) {
    val app = app(); val scope = rememberCoroutineScope(); val books by app.library.dao.all().collectAsStateWithLifecycle(null)
    var query by remember { mutableStateOf("") }; var menu by remember { mutableStateOf<Book?>(null) }; var delete by remember { mutableStateOf<Book?>(null) }; var edit by remember { mutableStateOf<Book?>(null) }; var export by remember { mutableStateOf<Book?>(null) }
    Page("Libreria", actions = { IconButton(pick) { Icon(Icons.Rounded.Add, "Importa un libro") } }) { pad ->
        val list = books ?: return@Page
        if (list.isEmpty()) { Box(Modifier.padding(pad).fillMaxSize(), Alignment.Center) { Empty(Icons.AutoMirrored.Rounded.MenuBook, "Libreria vuota", "Formati: PDF, EPUB, DOCX e TXT.", "Scegli un file", pick) }; return@Page }
        val shown = list.filter { query.isBlank() || it.title.contains(query, true) || it.author?.contains(query, true) == true }
        Column(Modifier.padding(pad)) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), placeholder = { Text("Titolo o autore") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true)
            LazyVerticalGrid(GridCells.Adaptive(104.dp), contentPadding = PaddingValues(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(shown, key = { it.id }) { b ->
                    Column(Modifier.combinedClickable(onLongClick = { menu = b }, onLongClickLabel = "Opzioni") { listen(b.id) }) {
                        BoxWithConstraints { Cover(b, maxWidth); IconButton({ menu = b }, Modifier.align(Alignment.BottomEnd).padding(4.dp).size(36.dp), colors = IconButtonDefaults.iconButtonColors(MaterialTheme.colorScheme.scrim.copy(alpha = .45f), androidx.compose.ui.graphics.Color.White)) { Icon(Icons.Rounded.MoreVert, "Opzioni di ${b.title}", Modifier.size(18.dp)) } }
                        if (b.readChars > 0 || b.finished) LinearProgressIndicator({ b.progress }, Modifier.fillMaxWidth().padding(top = 6.dp), color = MaterialTheme.colorScheme.secondary)
                        Text(b.title, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Text(left(b), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    menu?.let { b -> ModalBottomSheet({ menu = null }) {
        Text(b.title, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        SheetRow(Icons.Rounded.Edit, "Modifica titolo e autore") { edit = b; menu = null }
        SheetRow(Icons.Rounded.SaveAlt, "Esporta come audiolibro") { export = b; menu = null }
        SheetRow(Icons.Rounded.Delete, "Elimina dalla libreria") { delete = b; menu = null }
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    } }
    delete?.let { b -> AlertDialog({ delete = null }, { TextButton({ delete = null; app.narrator.closeIf(b.id); scope.launch { app.library.delete(b.id) } }) { Text("Elimina") } }, dismissButton = { TextButton({ delete = null }) { Text("Annulla") } },
        title = { Text("Eliminare il libro?") }, text = { Text("Vengono rimossi il testo importato, i segnalibri e la posizione di “${b.title}”. Il file originale resta dov'è.") }) }
    edit?.let { b ->
        var t by remember(b) { mutableStateOf(b.title) }; var a by remember(b) { mutableStateOf(b.author.orEmpty()) }
        AlertDialog({ edit = null }, { TextButton({ edit = null; scope.launch { app.library.rename(b.id, t, a); app.narrator.refreshBook() } }, enabled = t.isNotBlank()) { Text("Salva") } }, dismissButton = { TextButton({ edit = null }) { Text("Annulla") } }, title = { Text("Titolo e autore") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { OutlinedTextField(t, { t = it }, label = { Text("Titolo") }); OutlinedTextField(a, { a = it }, label = { Text("Autore") }) } })
    }
    export?.let { b -> ExportSheet(b, null) { export = null } }
}

@Composable
fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null); Spacer(Modifier.width(16.dp)); Text(text) }
}

@Composable
fun ImportDialog(s: ImportCenter.Status) {
    AlertDialog({ if (s.error != null) ImportCenter.cancel() }, { TextButton({ ImportCenter.cancel() }) { Text(if (s.error != null) "Chiudi" else "Annulla") } },
        title = { Text(if (s.error != null) "Importazione non riuscita" else s.name) },
        text = { if (s.error != null) Text(s.error) else Column { Text("Leggo il testo e riconosco i capitoli."); Spacer(Modifier.height(16.dp)); if (s.fraction > 0f) LinearProgressIndicator({ s.fraction }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()) } })
}

@Composable
fun MiniPlayer(n: NowPlaying, onOpen: () -> Unit, padBottom: Boolean) {
    val app = app(); val b = n.book ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) { Column(if (padBottom) Modifier.navigationBarsPadding() else Modifier) {
        LinearProgressIndicator({ if (n.durationMs > 0) n.positionMs.toFloat() / n.durationMs else 0f }, Modifier.fillMaxWidth().height(2.dp), color = MaterialTheme.colorScheme.secondary)
        Row(Modifier.clickable(onClick = onOpen).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(b, 34.dp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge); Text(n.error ?: n.chapters.getOrNull(n.chapter)?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton({ app.narrator.toggle() }) { if (n.preparing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(if (n.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (n.playing) "Pausa" else "Ascolta") }
        }
    } }
}

@Composable
fun HistoryScreen(listen: (Long) -> Unit, back: () -> Unit) {
    val app = app(); val scope = rememberCoroutineScope(); val rows by app.library.dao.history().collectAsStateWithLifecycle(null)
    Page("Cronologia", back, { if (!rows.isNullOrEmpty()) TextButton({ scope.launch { app.library.dao.clearHistory() } }) { Text("Cancella") } }) { pad ->
        val l = rows ?: return@Page
        if (l.isEmpty()) Box(Modifier.padding(pad).fillMaxSize(), Alignment.Center) { Empty(Icons.Rounded.History, "Nessun ascolto", "Qui trovi le tue sessioni di ascolto. Restano solo sul telefono.") }
        else LazyColumn(Modifier.padding(pad)) { items(l, key = { it.id }) { h -> ListItem({ Text(h.title) }, Modifier.clickable { listen(h.bookId) }, supportingContent = { Text("${h.chapterTitle}\n${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(h.startedAt))}") }, trailingContent = { Text(span(h.listenedMs)) }) } }
    }
}
