package it.voxlibro.app.player

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.wav.WavExtractor
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import it.voxlibro.app.App
import it.voxlibro.app.data.*
import it.voxlibro.app.engine.*
import it.voxlibro.app.text.Segmenter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.future
import java.util.concurrent.ConcurrentHashMap

data class NowPlaying(
    val book: Book? = null,
    val chapters: List<Chapter> = emptyList(),
    val chapter: Int = 0,
    val audio: ChapterAudio? = null,
    val segment: Int = 0,
    val playing: Boolean = false,
    val preparing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bookLeftMs: Long = 0,
    val voice: Voice = Catalog.voice(null),
    val speed: Float = 1f,
    val sleepLeftMs: Long? = null,
    val sleepAtChapterEnd: Boolean = false,
    val error: String? = null,
)

/** Regista della riproduzione: vive sul thread principale, indipendente dalla schermata. */
@OptIn(UnstableApi::class)
class Narrator(private val app: App) {
    private val open = ConcurrentHashMap<Int, ChapterAudio>()
    private val main = Handler(Looper.getMainLooper())
    private val state = MutableStateFlow(NowPlaying(voice = Catalog.voice(app.settings.now.voiceId), speed = app.settings.now.speed))
    val now = state.asStateFlow()

    private var book: Book? = null
    private var chapters: List<Chapter> = emptyList()
    private var chapter = 0
    private var audio: ChapterAudio? = null
    private var loading: Job? = null
    /** Volontà dell'utente durante un caricamento: play o pausa premuti nel frattempo valgono alla fine. */
    private var wantPlay = false
    private var prefetch: Job? = null
    private var error: String? = null
    private var sleepAt = 0L
    private var sleepAtEnd = false
    private var historyId = 0L
    private var listened = 0L
    private var lastTick = 0L
    private var ticks = 0

    private val sources = ProgressiveMediaSource.Factory(
        DataSource.Factory { SegmentSource(app.cache, open) { ch, i, ms -> main.post { ch.durations[i] = ms; ch.known[i] = true } } },
        ExtractorsFactory { arrayOf(WavExtractor()) },
    )

    private val exo = ExoPlayer.Builder(app)
        // Prepara da 45 s a 2 minuti di voce in anticipo: copre i rallentamenti senza generare ore inutili.
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(45_000, 120_000, 400, 3_000).setPrioritizeTimeOverSizeThresholds(true).build())
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build().apply {
            setPlaybackSpeed(app.settings.now.speed); volume = app.settings.now.volume
            addListener(object : Player.Listener {
                override fun onEvents(p: Player, e: Player.Events) { publish() }
                override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) startTicker() else save() }
                override fun onMediaItemTransition(i: MediaItem?, reason: Int) { save(); maybePrefetchNext() }
                override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) chapterEnded() }
                override fun onPlayerError(e: PlaybackException) {
                    var c: Throwable? = e; while (c != null && c !is NarrationException) c = c.cause
                    error = c?.message ?: "Riproduzione interrotta: ${e.cause?.message ?: e.errorCodeName}"
                    save(); publish()
                }
            })
        }

    // ---- comandi

    fun openBook(id: Long, play: Boolean = true, chapterIdx: Int? = null, charPos: Int = 0) {
        val same = book?.id == id && chapterIdx == null && audio != null
        if (same) { if (play) play(); return }
        save()
        loading?.cancel()
        wantPlay = play
        loading = app.scope.launch {
            val b = app.library.dao.get(id) ?: return@launch
            val list = app.library.dao.chapters(id)
            if (list.isEmpty()) return@launch
            if (book?.id != id) { historyId = 0; listened = 0 }
            book = b; chapters = list; error = null
            if (chapterIdx != null) load(chapterIdx, charPos, 0)
            else if (b.finished) load(0, 0, 0)
            else load(b.chapter, b.charPos, b.offsetMs)
        }
    }

    private suspend fun load(idx: Int, charPos: Int, offsetMs: Long) {
        val b = book ?: return
        val voice = Catalog.voice(app.settings.now.voiceId)
        val i = idx.coerceIn(chapters.indices)
        val ch = withContext(Dispatchers.IO) { ChapterAudio(Segmenter.segment(app.library.chapterText(b.id, i)), voice) }
        if (ch.segments.isEmpty()) { if (i < chapters.lastIndex) load(i + 1, 0, 0); return }
        chapter = i; audio = ch
        open.clear(); open[ch.key] = ch
        val seg = ch.segments.indexOfLast { it.start <= charPos }.coerceAtLeast(0)
        exo.setMediaSources(ch.segments.map { sources.createMediaSource(MediaItem.fromUri(Uri.parse("vox://${ch.key}/${it.index}"))) }, seg, offsetMs)
        exo.playWhenReady = wantPlay
        exo.prepare()
        save(); publish()
    }

    fun play() {
        if (loading?.isActive == true) { wantPlay = true; return }
        if (audio == null) { book?.let { openBook(it.id) }; return }
        error = null
        if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
        exo.play(); publish()
    }

    fun pause() { wantPlay = false; exo.pause() }
    fun toggle() = if (exo.playWhenReady && error == null) pause() else play()
    fun stop() { save(); exo.pause() }

    fun goTo(chapterIdx: Int, charPos: Int = 0, play: Boolean = exo.playWhenReady) {
        val b = book ?: return
        openBook(b.id, play, chapterIdx, charPos)
    }

    fun seekTo(ms: Long) { val a = audio ?: return; val (i, off) = a.locate(ms); error = null; exo.seekTo(i, off); if (exo.playbackState == Player.STATE_IDLE) exo.prepare(); save(); publish() }

    fun skip(deltaMs: Long) {
        val a = audio ?: return
        val t = position() + deltaMs
        when {
            t >= a.totalMs && chapter < chapters.lastIndex -> goTo(chapter + 1)
            t < 0 && chapter > 0 -> { val left = -t; val play = exo.playWhenReady; loading?.cancel(); loading = app.scope.launch { wantPlay = false; load(chapter - 1, 0, 0); audio?.let { seekTo((it.totalMs - left).coerceAtLeast(0)) }; if (play) exo.play() } }
            else -> seekTo(t)
        }
    }

    fun nextChapter() { if (chapter < chapters.lastIndex) goTo(chapter + 1) }
    fun previousChapter() { if (position() > 4000 || chapter == 0) seekTo(0) else goTo(chapter - 1) }

    fun setSpeed(v: Float) { val s = v.coerceIn(0.75f, 2f); app.settings.update { it.copy(speed = s) }; exo.setPlaybackSpeed(s); publish() }
    fun setVolume(v: Float) { app.settings.update { it.copy(volume = v.coerceIn(0f, 1f)) }; exo.volume = v.coerceIn(0f, 1f) }

    /** Cambio voce durante la lettura: si riparte dall'inizio della frase corrente. */
    fun setVoice(v: Voice) {
        app.settings.update { it.copy(voiceId = v.id) }
        val a = audio
        if (a != null && a.voice.id != v.id) { val pos = a.segments[segment()].start; val play = exo.playWhenReady; error = null; loading?.cancel(); wantPlay = play; loading = app.scope.launch { load(chapter, pos, 0) } } else publish()
    }

    fun sleepIn(minutes: Int?) { sleepAtEnd = false; sleepAt = if (minutes == null) 0 else SystemClock.elapsedRealtime() + minutes * 60_000L; exo.volume = app.settings.now.volume; publish() }
    fun sleepAtChapterEnd() { sleepAt = 0; sleepAtEnd = true; publish() }

    fun bookmark() = app.scope.launch {
        val b = book ?: return@launch; val s = audio?.segments?.getOrNull(segment()) ?: return@launch
        app.library.dao.addBookmark(Bookmark(bookId = b.id, chapter = chapter, charPos = s.start, snippet = s.text.take(120), createdAt = System.currentTimeMillis()))
    }

    /** Il libro è stato eliminato. */
    fun closeIf(bookId: Long) { if (book?.id == bookId) { loading?.cancel(); exo.stop(); exo.clearMediaItems(); open.clear(); book = null; audio = null; chapters = emptyList(); publish() } }

    fun refreshBook() { val id = book?.id ?: return; app.scope.launch { book = app.library.dao.get(id); publish() } }

    // ---- stato

    private fun segment() = exo.currentMediaItemIndex.coerceIn(0, (audio?.segments?.lastIndex ?: 0).coerceAtLeast(0))
    private fun position(): Long { val a = audio ?: return 0; val i = segment(); return a.startOf(i) + exo.currentPosition.coerceIn(0, a.durations[i]) }

    private fun publish() {
        val a = audio; val b = book; val pos = position()
        val left = if (a == null || b == null) 0L else {
            val after = chapters.drop(chapter + 1).sumOf { it.chars.toLong() }
            ((a.totalMs - pos + after / a.voice.charsPerSecond * 1000 * 1.12) / exo.playbackParameters.speed).toLong()
        }
        state.value = NowPlaying(b, chapters, chapter, a, segment(), exo.playWhenReady && error == null, exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING && error == null, pos, a?.totalMs ?: 0, left,
            Catalog.voice(app.settings.now.voiceId), exo.playbackParameters.speed, if (sleepAt > 0) (sleepAt - SystemClock.elapsedRealtime()).coerceAtLeast(0) else null, sleepAtEnd, error)
        session.refresh()
    }

    private var ticker: Job? = null
    private fun startTicker() {
        if (ticker?.isActive == true) return
        if (historyId == 0L) app.scope.launch { val b = book ?: return@launch; historyId = app.library.dao.addHistory(HistoryItem(bookId = b.id, startedAt = System.currentTimeMillis(), listenedMs = 0, chapterTitle = chapters[chapter].title)) }
        lastTick = SystemClock.elapsedRealtime()
        ticker = app.scope.launch {
            while (isActive && (exo.isPlaying || exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING)) {
                delay(500)
                val t = SystemClock.elapsedRealtime(); if (exo.isPlaying) listened += t - lastTick; lastTick = t
                if (sleepAt > 0) {
                    val left = sleepAt - t
                    if (left <= 0) { sleepAt = 0; pause(); exo.volume = app.settings.now.volume } else if (left < 8000) exo.volume = app.settings.now.volume * left / 8000f
                }
                if (++ticks % 10 == 0) save()      // ogni 5 secondi
                publish()
            }
            publish()
        }
    }

    private fun save(finished: Boolean = false) {
        val b = book ?: return; val a = audio ?: return; val s = a.segments[segment()]
        val c = chapters[chapter]; val h = historyId; val l = listened; val off = exo.currentPosition.coerceAtLeast(0); val ci = chapter
        app.scope.launch(NonCancellable) {
            app.library.dao.position(b.id, ci, s.start, off, if (finished) b.totalChars else c.startChars + s.start, System.currentTimeMillis(), finished)
            if (h != 0L) app.library.dao.listened(h, l)
        }
    }

    private fun chapterEnded() {
        if (sleepAtEnd) { sleepAtEnd = false; exo.pause(); if (chapter < chapters.lastIndex) goTo(chapter + 1, play = false); return }
        if (chapter < chapters.lastIndex) goTo(chapter + 1, play = exo.playWhenReady) else { exo.pause(); save(finished = true); publish() }
    }

    /** Verso la fine del capitolo prepara l'inizio del successivo, così il passaggio è immediato. */
    private fun maybePrefetchNext() {
        val a = audio ?: return; val b = book ?: return
        if (chapter >= chapters.lastIndex || segment() < a.segments.size - 3 || prefetch?.isActive == true) return
        val n = chapter + 1
        prefetch = app.scope.launch(Dispatchers.IO) {
            runCatching { Segmenter.segment(app.library.chapterText(b.id, n)).take(3).forEach { s -> ensureActive(); app.cache.getOrCreate(s.text, a.voice, s.pauseMs) { !isActive } } }
        }
    }

    // ---- lettore visto dal sistema (blocco schermo, cuffie, Android Auto): ogni capitolo è una traccia

    val session = SystemPlayer()

    inner class SystemPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        fun refresh() = invalidateState()
        private val done: ListenableFuture<*> = Futures.immediateVoidFuture()
        private val commands = Player.Commands.Builder().addAll(
            COMMAND_PLAY_PAUSE, COMMAND_PREPARE, COMMAND_STOP, COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, COMMAND_SEEK_TO_MEDIA_ITEM, COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS,
            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, COMMAND_SEEK_BACK, COMMAND_SEEK_FORWARD, COMMAND_SET_SPEED_AND_PITCH, COMMAND_GET_CURRENT_MEDIA_ITEM,
            COMMAND_GET_TIMELINE, COMMAND_GET_METADATA, COMMAND_GET_AUDIO_ATTRIBUTES, COMMAND_SET_MEDIA_ITEM, COMMAND_CHANGE_MEDIA_ITEMS, COMMAND_RELEASE,
        ).build()
        private var cachedKey: Any? = null
        private var cachedList: List<MediaItemData> = emptyList()

        private fun playlist(): List<MediaItemData> {
            val b = book ?: return emptyList(); val a = audio ?: return emptyList()
            val key = listOf(b, chapter, a.totalMs / 2000)
            if (key != cachedKey) {
                cachedKey = key
                cachedList = chapters.map { c ->
                    val md = MediaMetadata.Builder().setTitle(c.title).setArtist(b.author ?: b.title).setAlbumTitle(b.title).setIsPlayable(true).setIsBrowsable(false)
                        .setTrackNumber(c.idx + 1).setTotalTrackCount(chapters.size).setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER)
                        .apply { if (c.idx == chapter && b.cover != null) setArtworkUri(Uri.fromFile(java.io.File(b.cover))) }.build()
                    val ms = if (c.idx == chapter) a.totalMs else (c.chars / a.voice.charsPerSecond * 1000).toLong()
                    MediaItemData.Builder("${b.id}/${c.idx}").setMediaItem(MediaItem.Builder().setMediaId("chapter:${b.id}:${c.idx}").setMediaMetadata(md).build()).setMediaMetadata(md)
                        .setDurationUs(ms.coerceAtLeast(1) * 1000).setIsSeekable(true).build()
                }
            }
            return cachedList
        }

        override fun getState(): State {
            val list = playlist()
            return State.Builder().setAvailableCommands(commands).setPlaylist(list)
                .setPlayWhenReady(exo.playWhenReady && error == null, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(when { list.isEmpty() -> STATE_IDLE; error != null -> STATE_IDLE; exo.playbackState == STATE_BUFFERING || exo.playbackState == STATE_ENDED && chapter < chapters.lastIndex -> STATE_BUFFERING; exo.playbackState == STATE_IDLE -> STATE_IDLE; else -> exo.playbackState })
                .setPlayerError(if (error != null) PlaybackException(error, null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED) else null)
                .setCurrentMediaItemIndex(if (list.isEmpty()) C.INDEX_UNSET else chapter).setContentPositionMs { position() }
                .setPlaybackParameters(exo.playbackParameters).setAudioAttributes(exo.audioAttributes)
                .setSeekBackIncrementMs(15_000).setSeekForwardIncrementMs(30_000).build()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> { if (playWhenReady) this@Narrator.play() else this@Narrator.pause(); return done }
        override fun handlePrepare(): ListenableFuture<*> { if (audio != null && exo.playbackState == STATE_IDLE) { error = null; exo.prepare() }; return done }
        override fun handleStop(): ListenableFuture<*> { this@Narrator.stop(); return done }
        override fun handleSetPlaybackParameters(p: PlaybackParameters): ListenableFuture<*> { setSpeed(p.speed); return done }
        override fun handleRelease(): ListenableFuture<*> = done
        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            when (seekCommand) {
                COMMAND_SEEK_BACK -> skip(-15_000)
                COMMAND_SEEK_FORWARD -> skip(30_000)
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> nextChapter()
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> previousChapter()
                else -> if (mediaItemIndex == chapter || mediaItemIndex == C.INDEX_UNSET) seekTo(if (positionMs == C.TIME_UNSET) 0 else positionMs) else goTo(mediaItemIndex)
            }
            return done
        }
        override fun handleSetMediaItems(items: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
            items.firstOrNull()?.mediaId?.removePrefix("book:")?.toLongOrNull()?.let { openBook(it, play = exo.playWhenReady) }
            // Finché il libro non è aperto il sistema vede già il titolo scelto e non riprende per errore l'ultimo ascoltato.
            val job = loading
            return if (job?.isActive == true) app.scope.future { job.join() } else done
        }
    }
}
