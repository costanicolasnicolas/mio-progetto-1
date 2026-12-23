package it.voxlibro.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import it.voxlibro.app.data.Book
import it.voxlibro.app.data.SearchHit
import it.voxlibro.app.engine.Catalog
import it.voxlibro.app.export.ExportWorker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Sheet { CHAPTERS, BOOKMARKS, VOICE, SPEED, SLEEP, SEARCH, EXPORT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(back: () -> Unit) {
    val app = app(); val nar = app.narrator; val n by nar.now.collectAsStateWithLifecycle(); val prefs by app.settings.flow.collectAsStateWithLifecycle()
    var sheet by remember { mutableStateOf<Sheet?>(null) }; val snack = remember { SnackbarHostState() }; val scope = rememberCoroutineScope()
    val book = n.book
    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = { TopAppBar({ Column { Text(book?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium); book?.author?.let { Text(it, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } },
            navigationIcon = { IconButton(back) { Icon(Icons.Rounded.KeyboardArrowDown, "Chiudi il lettore") } },
            actions = {
                IconButton({ sheet = Sheet.SEARCH }) { Icon(Icons.Rounded.Search, "Cerca nel testo") }
                IconButton({ nar.bookmark(); scope.launch { snack.showSnackbar("Segnalibro aggiunto") } }) { Icon(Icons.Rounded.BookmarkAdd, "Aggiungi segnalibro") }
                IconButton({ sheet = Sheet.BOOKMARKS }) { Icon(Icons.Rounded.Bookmarks, "Segnalibri") }
            }) },
    ) { pad ->
        if (book == null) { Box(Modifier.padding(pad).fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }; return@Scaffold }
        Column(Modifier.padding(pad).fillMaxSize()) {
            ReadingText(n.audio, n.segment, prefs.textSize, Modifier.weight(1f)) { s -> n.audio?.let { nar.seekTo(it.startOf(s)); nar.play() } }
            n.error?.let { Text(it, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error) }
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(0.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(0.dp))) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Elenco dei capitoli") { sheet = Sheet.CHAPTERS }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(n.chapters.getOrNull(n.chapter)?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Text("Capitolo ${n.chapter + 1} di ${n.chapters.size} · ${span(n.bookLeftMs)} alla fine del libro", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, null)
                    }
                    var drag by remember { mutableStateOf<Float?>(null) }
                    val dur = n.durationMs.coerceAtLeast(1)
                    Slider(drag ?: (n.positionMs.toFloat() / dur).coerceIn(0f, 1f), { drag = it }, Modifier.semantics { contentDescription = "Posizione nel capitolo" }, onValueChangeFinished = { drag?.let { nar.seekTo((it * dur).toLong()) }; drag = null },
                        colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.secondary, activeTrackColor = MaterialTheme.colorScheme.secondary))
                    val shown = drag?.let { (it * dur).toLong() } ?: n.positionMs
                    Row { Text(clock(shown), style = MaterialTheme.typography.labelMedium); Spacer(Modifier.weight(1f)); Text("-" + clock(((dur - shown) / n.speed).toLong()), style = MaterialTheme.typography.labelMedium) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        IconButton({ nar.previousChapter() }) { Icon(Icons.Rounded.SkipPrevious, "Capitolo precedente", Modifier.size(28.dp)) }
                        Jump("−30", "Indietro di 30 secondi") { nar.skip(-30_000) }; Jump("−15", "Indietro di 15 secondi") { nar.skip(-15_000) }
                        FilledIconButton({ nar.toggle() }, Modifier.size(64.dp)) { if (n.preparing) CircularProgressIndicator(Modifier.size(30.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 3.dp) else Icon(if (n.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (n.playing) "Pausa" else "Ascolta", Modifier.size(38.dp)) }
                        Jump("+15", "Avanti di 15 secondi") { nar.skip(15_000) }; Jump("+30", "Avanti di 30 secondi") { nar.skip(30_000) }
                        IconButton({ nar.nextChapter() }, enabled = n.chapter < n.chapters.lastIndex) { Icon(Icons.Rounded.SkipNext, "Capitolo successivo", Modifier.size(28.dp)) }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        AssistChip({ sheet = Sheet.SPEED }, { Text(speedLabel(n.speed)) }, leadingIcon = { Icon(Icons.Rounded.Speed, "Velocità e volume", Modifier.size(18.dp)) })
                        AssistChip({ sheet = Sheet.VOICE }, { Text(n.voice.name) }, leadingIcon = { Icon(Icons.Rounded.RecordVoiceOver, "Voce", Modifier.size(18.dp)) })
                        AssistChip({ sheet = Sheet.SLEEP }, { Text(n.sleepLeftMs?.let { clock(it) } ?: if (n.sleepAtChapterEnd) "Fine capitolo" else "Timer") }, leadingIcon = { Icon(Icons.Rounded.Bedtime, null, Modifier.size(18.dp)) })
                        AssistChip({ sheet = Sheet.EXPORT }, { Text("Esporta") }, leadingIcon = { Icon(Icons.Rounded.SaveAlt, null, Modifier.size(18.dp)) })
                    }
                }
            }
        }
    }
    val close = { sheet = null }
    when (sheet) {
        Sheet.CHAPTERS -> ModalBottomSheet(close) { LazyColumn(state = rememberLazyListState((n.chapter - 2).coerceAtLeast(0))) { items(n.chapters, key = { it.idx }) { c -> ListItem({ Text(c.title) }, Modifier.clickable { nar.goTo(c.idx, play = true); close() }, supportingContent = { Text(span((c.chars / n.voice.charsPerSecond * 1120).toLong())) }, leadingContent = { Text("${c.idx + 1}", color = if (c.idx == n.chapter) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (c.idx == n.chapter) FontWeight.Bold else null) }) } } }
        Sheet.BOOKMARKS -> { val l by app.library.dao.bookmarks(book!!.id).collectAsStateWithLifecycle(emptyList()); ModalBottomSheet(close) {
            if (l.isEmpty()) Empty(Icons.Rounded.Bookmarks, "Nessun segnalibro", "Tocca l'icona con il + mentre ascolti.")
            else LazyColumn { items(l, key = { it.id }) { b -> ListItem({ Text(b.snippet, maxLines = 2, overflow = TextOverflow.Ellipsis) }, Modifier.clickable { nar.goTo(b.chapter, b.charPos, true); close() }, supportingContent = { Text(n.chapters.getOrNull(b.chapter)?.title.orEmpty()) }, trailingContent = { IconButton({ scope.launch { app.library.dao.deleteBookmark(b.id) } }) { Icon(Icons.Rounded.Delete, "Elimina segnalibro") } }) } }
        } }
        Sheet.VOICE -> ModalBottomSheet(close) { val ready = readyVoices(); LazyColumn { items(ready, key = { it.id }) { v -> ListItem({ Text(v.name) }, Modifier.clickable { nar.setVoice(v); close() }, supportingContent = { Text(v.tags.joinToString(" · ")) }, leadingContent = { RadioButton(v.id == n.voice.id, null) }) } } }
        Sheet.SPEED -> ModalBottomSheet(close) { Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text("Velocità ${speedLabel(n.speed)}", style = MaterialTheme.typography.titleMedium)
            Slider(n.speed, { nar.setSpeed((it * 20).toInt() / 20f) }, valueRange = .75f..2f, steps = 24, modifier = Modifier.semantics { contentDescription = "Velocità" })
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf(.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { FilterChip(n.speed == it, { nar.setSpeed(it) }, { Text(speedLabel(it)) }) } }
            Spacer(Modifier.height(20.dp)); Text("Volume della voce", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.AutoMirrored.Rounded.VolumeUp, null); Slider(prefs.volume, { nar.setVolume(it) }, Modifier.padding(start = 12.dp).semantics { contentDescription = "Volume" }) }
        } }
        Sheet.SLEEP -> ModalBottomSheet(close) { Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Text("Ferma la lettura tra", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            listOf(10, 15, 30, 45, 60, 90).forEach { m -> SheetRow(Icons.Rounded.Timer, "$m minuti") { nar.sleepIn(m); close() } }
            SheetRow(Icons.Rounded.LastPage, "Alla fine del capitolo") { nar.sleepAtChapterEnd(); close() }
            if (n.sleepLeftMs != null || n.sleepAtChapterEnd) SheetRow(Icons.Rounded.Close, "Disattiva il timer") { nar.sleepIn(null); close() }
        } }
        Sheet.SEARCH -> SearchSheet(book!!, close)
        Sheet.EXPORT -> ExportSheet(book!!, n.chapter, close)
        null -> {}
    }
}

@Composable
fun readyVoices(): List<it.voxlibro.app.engine.Voice> { val app = app(); return Catalog.models.filter { app.models.state(it).collectAsStateWithLifecycle().value is it.voxlibro.app.engine.ModelStore.State.Ready }.let { m -> Catalog.voices.filter { v -> m.any { it.id == v.modelId } } } }

@Composable
private fun Jump(t: String, label: String, onClick: () -> Unit) { Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) { Text(t, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium) } }

/** Testo del capitolo con la frase in lettura evidenziata; toccare una frase riparte da lì. */
@Composable
private fun ReadingText(a: it.voxlibro.app.player.ChapterAudio?, current: Int, size: Int, modifier: Modifier, onTap: (Int) -> Unit) {
    if (a == null) { Box(modifier.fillMaxWidth(), Alignment.Center) { CircularProgressIndicator() }; return }
    val paragraphs = remember(a) { val out = ArrayList<IntRange>(); var s = 0; a.segments.forEachIndexed { i, x -> if (x.paragraphEnd || i == a.segments.lastIndex) { out += s..i; s = i + 1 } }; out }
    val at = paragraphs.indexOfFirst { current in it }.coerceAtLeast(0)
    val state = rememberLazyListState(at)
    LaunchedEffect(at, a) { if (!state.isScrollInProgress) state.animateScrollToItem(at, -160) }
    LazyColumn(modifier.fillMaxWidth(), state, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        itemsIndexed(paragraphs) { _, r ->
            val here = current in r
            val base by animateColorAsState(MaterialTheme.colorScheme.onSurface.copy(alpha = if (here) .82f else .68f), label = "testo")
            val hi = MaterialTheme.colorScheme.onSurface; val mark = MaterialTheme.colorScheme.secondaryContainer
            var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
            val starts = remember(r) { var p = 0; r.map { i -> p.also { p += a.segments[i].text.length + 1 } } }
            val text = buildAnnotatedString { r.forEach { i -> if (i == current) withStyle(SpanStyle(color = hi, background = mark.copy(alpha = .55f))) { append(a.segments[i].text) } else append(a.segments[i].text); append(' ') } }
            Text(text, Modifier.fillMaxWidth().pointerTap(a, r) { o -> layout?.getOffsetForPosition(o)?.let { c -> onTap(r.first + starts.indexOfLast { it <= c }.coerceAtLeast(0)) } }, color = base, fontFamily = Literata, fontSize = size.sp, lineHeight = (size * 1.55f).sp, onTextLayout = { layout = it })
        }
    }
}

private fun Modifier.pointerTap(k1: Any, k2: Any, f: (Offset) -> Unit) = pointerInput(k1, k2) { detectTapGestures(onTap = f) }

@Composable
private fun SearchSheet(book: Book, close: () -> Unit) {
    val app = app(); var q by remember { mutableStateOf("") }; var hits by remember { mutableStateOf<List<SearchHit>?>(null) }
    LaunchedEffect(q) { hits = null; if (q.trim().length >= 2) { delay(250); hits = app.library.search(book.id, q) } }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), placeholder = { Text("Cerca nel libro") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true)
        val l = hits
        if (l != null) Text(if (l.isEmpty()) "Nessun risultato per “${q.trim()}”." else if (l.size >= 200) "Primi 200 risultati" else if (l.size == 1) "1 risultato" else "${l.size} risultati", Modifier.padding(20.dp, 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn { items(l.orEmpty()) { h -> ListItem({ Text(buildAnnotatedString { append(h.snippet.take(h.matchStart)); withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)) { append(h.snippet.drop(h.matchStart).take(h.matchLen)) }; append(h.snippet.drop(h.matchStart + h.matchLen)) }) }, Modifier.clickable { app.narrator.goTo(h.chapter, h.charPos, true); close() }, supportingContent = { Text(h.chapterTitle) }) } }
    }
}

@Composable
fun ExportSheet(book: Book, chapter: Int?, close: () -> Unit) {
    val app = app(); val prefs by app.settings.flow.collectAsStateWithLifecycle()
    var whole by remember { mutableStateOf(chapter == null) }; var mp3 by remember { mutableStateOf(true) }; var voice by remember { mutableStateOf(Catalog.voice(prefs.voiceId)) }; var speed by remember { mutableFloatStateOf(1f) }
    val work by WorkManager.getInstance(app).getWorkInfosByTagFlow(ExportWorker.TAG).collectAsStateWithLifecycle(emptyList())
    val run = work.firstOrNull { it.state == WorkInfo.State.RUNNING }; val queued = work.count { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
    val dir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u: Uri? ->
        if (u != null) { app.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION); ExportWorker.start(app, book.id, if (whole) null else chapter, voice, speed, mp3, u) }
    }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Esporta audiolibro", style = MaterialTheme.typography.titleLarge)
            if (run != null) {
                val f = run.progress.getFloat(ExportWorker.PROGRESS, 0f)
                Text("In corso: ${(f * 100).toInt()}%" + (run.progress.getString("chapter")?.let { " · $it" } ?: "")); LinearProgressIndicator({ f }, Modifier.fillMaxWidth())
                Text("Puoi chiudere l'app: continua in secondo piano.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton({ WorkManager.getInstance(app).cancelAllWorkByTag(ExportWorker.TAG) }) { Text("Annulla esportazione") }
                HorizontalDivider()
            } else if (queued > 0) Text("Esportazione in attesa di partire.")
            if (chapter != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(!whole, { whole = false }, { Text("Solo questo capitolo") }); FilterChip(whole, { whole = true }, { Text("Libro intero") }) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(mp3, { mp3 = true }, { Text("MP3") }); FilterChip(!mp3, { mp3 = false }, { Text("WAV") }) }
            Text("Voce", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { readyVoices().forEach { v -> FilterChip(v.id == voice.id, { voice = v }, { Text(v.name) }) } }
            Text("Velocità", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf(.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s -> FilterChip(s == speed, { speed = s }, { Text(speedLabel(s)) }) } }
            val chars = if (whole) book.totalChars else 0L
            if (chars > 0) { val sec = chars / voice.charsPerSecond * 1.12 / speed; Text("Circa ${span((sec * 1000).toLong())} di audio, ${mb((sec * if (mp3) 12_000 else 48_000).toLong())}. Un file per capitolo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Button({ dir.launch(null) }, Modifier.fillMaxWidth()) { Text("Scegli la cartella ed esporta") }
        }
    }
}
