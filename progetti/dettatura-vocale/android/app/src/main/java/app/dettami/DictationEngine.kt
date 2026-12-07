package app.dettami

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Cuore dell'app: registra (tocco on/off), trascrive con Whisper sul dispositivo,
 * applica la correzione e consegna il testo a chi l'ha chiesto.
 */
object DictationEngine {
    enum class State { IDLE, RECORDING, TRANSCRIBING }

    sealed class Outcome {
        data class Text(val text: String) : Outcome()
        data class Error(val message: String) : Outcome()
        object Empty : Outcome()
    }

    fun interface Listener { fun onStateChanged(state: State) }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val modelMutex = Mutex()
    private val listeners = mutableSetOf<Listener>()

    @Volatile var state: State = State.IDLE
        private set

    private var recorder: AudioRecorder? = null
    private var sink: ((Outcome) -> Unit)? = null
    private var appContext: Context? = null

    private var ctxPtr = 0L
    private var loadedModelId: String? = null
    private var releaseJob: Job? = null

    const val MAX_SECONDS = 300

    fun addListener(l: Listener) { listeners.add(l); l.onStateChanged(state) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    private fun setState(s: State) {
        state = s
        main.post { listeners.toList().forEach { it.onStateChanged(s) } }
    }

    /** Avvia la registrazione. [onResult] viene chiamato sul thread principale. */
    fun start(context: Context, onResult: (Outcome) -> Unit): Boolean {
        if (state != State.IDLE || pendingStart || pendingGoogle != null) return false
        val app = context.applicationContext
        appContext = app
        if (Prefs(app).engine == Prefs.ENGINE_GOOGLE) return startGoogle(app, onResult)
        if (Models.active(app) == null) {
            onResult(Outcome.Error("Modello non scaricato: apri Dettami e scaricalo"))
            return false
        }
        sink = onResult
        pendingStart = true
        // Android 14+ (e soprattutto 17) vogliono un servizio "microfono" in primo piano mentre si registra:
        // il servizio parte, si mette in primo piano e poi chiama beginRecording().
        if (!RecordingService.begin(app)) beginRecording()
        return true
    }

    /** Avvia davvero il microfono (chiamato da RecordingService, o direttamente se il servizio non parte). */
    fun beginRecording() {
        if (!pendingStart) return
        pendingStart = false
        val app = appContext ?: return
        val rec = AudioRecorder(MAX_SECONDS, onAutoStop = { main.post { stop() } })
        if (!rec.start()) {
            RecordingService.end(app)
            val deliver = sink
            sink = null
            deliver?.invoke(Outcome.Error("Microfono non disponibile (permesso o altra app in uso)"))
            return
        }
        recorder = rec
        releaseJob?.cancel()
        setState(State.RECORDING)
        // carica il modello mentre l'utente parla, così la trascrizione parte subito
        scope.launch { ensureModel(app) }
        startWatcher(app, rec)
    }

    @Volatile private var pendingStart = false

    // ---- trascrizione mentre si parla ----
    private val partials = mutableListOf<String>()
    @Volatile private var processedUpTo = 0
    private var chunkJob: Job? = null
    private var watcherJob: Job? = null

    /**
     * Mentre si registra, a ogni pausa (dopo almeno 6 s di parlato non ancora trascritto) si trascrive
     * il pezzo già detto. Allo stop resta da trascrivere solo l'ultimo pezzo: l'attesa si accorcia molto.
     */
    private fun startWatcher(app: Context, rec: AudioRecorder) {
        synchronized(partials) { partials.clear() }
        processedUpTo = 0
        watcherJob = scope.launch {
            val sr = AudioRecorder.SAMPLE_RATE
            while (state == State.RECORDING && recorder === rec) {
                delay(300)
                if (chunkJob?.isActive == true) continue
                val size = rec.size()
                val pending = size - processedUpTo
                if (pending < 6 * sr) continue
                val tail = rec.copyRange(size - sr * 4 / 10, size)
                val pause = tail.isNotEmpty() && rms(tail) < 0.01f
                if (!pause && pending < 25 * sr) continue
                val from = processedUpTo
                val chunk = rec.copyRange(from, size)
                processedUpTo = size
                chunkJob = scope.launch {
                    val txt = transcribeRaw(app, chunk)
                    if (!txt.isNullOrBlank()) synchronized(partials) { partials.add(txt.trim()) }
                }
            }
        }
    }

    private suspend fun transcribeRaw(app: Context, audio: FloatArray): String? {
        if (audio.size < AudioRecorder.SAMPLE_RATE * 3 / 10 || rms(audio) < 0.003f) return ""
        val ptr = ensureModel(app) ?: return null
        val raw = modelMutex.withLock { WhisperNative.transcribe(ptr, padded(audio), "it", threads()) } ?: return null
        return TextCleaner.baseCleanup(String(raw, Charsets.UTF_8))
    }

    // ---- motore Google sul dispositivo ----
    private var google: GoogleEngine? = null
    private val autoStop = Runnable { stop() }

    @Volatile private var pendingGoogle: GoogleEngine? = null
    private var googleRecorder: AudioRecorder? = null
    private var googleAudio: FloatArray? = null
    /** Livello del microfono dell'ultima dettatura vuota (per capire se il microfono era muto). */
    @Volatile var lastMicLevel = "-"

    private fun startGoogle(app: Context, onResult: (Outcome) -> Unit): Boolean {
        val t0 = System.currentTimeMillis()
        var tStop = 0L
        val g = GoogleEngine(app) { text, error ->
            main.removeCallbacks(autoStop)
            RecordingService.end(app)
            google = null
            val deliver = sink
            sink = null
            val audio = googleAudio ?: googleRecorder?.stop()
            googleRecorder = null; googleAudio = null
            if (text == null) {
                val speech = audio != null && audio.size > AudioRecorder.SAMPLE_RATE / 2 && rms(audio) >= 0.003f
                lastMicLevel = if (audio == null) "nessun audio" else "livello audio %.4f".format(if (audio.isEmpty()) 0f else rms(audio))
                if (speech && Models.active(app) != null) {
                    // Google non ha restituito niente ma l'audio c'è: su questo telefono Google non funziona.
                    // Si passa a Whisper per sempre (si può rimettere Google nelle impostazioni).
                    Prefs(app).engine = Prefs.ENGINE_WHISPER
                    setState(State.TRANSCRIBING)
                    scope.launch {
                        val o = try { process(app, audio!!) } catch (t: Throwable) { Outcome.Error("Errore: ${t.message}") }
                        lastTimings = "Google vuoto, usato Whisper · " + lastTimings
                        setState(State.IDLE)
                        main.post { deliver?.invoke(o) }
                        scheduleRelease()
                    }
                } else {
                    setState(State.IDLE)
                    deliver?.invoke(if (error != null) Outcome.Error(error) else Outcome.Empty)
                }
                return@GoogleEngine
            }
            scope.launch {
                val tGot = System.currentTimeMillis()
                var out = TextCleaner.capitalizeSentences(TextCleaner.baseCleanup(text))
                var gemini = "spenta"
                if (Prefs(app).aiCorrection) {
                    out = TextCleaner.ruleFilter(out)
                    val corrected = GeminiProofreader.proofread(app, out)
                    gemini = if (corrected != null) "Gemini" else "solo filtro"
                    corrected?.let { if (it.isNotBlank()) out = it }
                }
                val tEnd = System.currentTimeMillis()
                val ref = if (tStop > 0) tStop else tGot
                lastTimings = "motore Google · parlato %.1f s · attesa dopo lo stop %.1f s (di cui correzione %s %.1f s)"
                    .format((ref - t0) / 1000.0, (tEnd - ref) / 1000.0, gemini, (tEnd - tGot) / 1000.0)
                setState(State.IDLE)
                main.post { deliver?.invoke(if (out.isBlank()) Outcome.Empty else Outcome.Text(out)) }
            }
        }
        sink = onResult
        stopTimeMark = { tStop = System.currentTimeMillis() }
        pendingGoogle = g
        // Prima il servizio "microfono" in primo piano (senza, Android 17 dà solo silenzio alle app
        // in secondo piano), poi il riconoscimento: lo avvia il servizio con onServiceReady().
        if (!RecordingService.begin(app)) onServiceReady()
        return true
    }

    /** Chiamato da RecordingService appena è in primo piano (o subito, se il servizio non parte). */
    fun onServiceReady() {
        val g = pendingGoogle
        if (g == null) { beginRecording(); return }
        pendingGoogle = null
        val app = appContext
        if (app != null && android.os.Build.VERSION.SDK_INT >= 33) {
            // Dettami registra e passa l'audio a Google (e lo tiene per l'eventuale ripiego su Whisper)
            val rec = AudioRecorder(MAX_SECONDS, { main.post { stop() } }) { buf, n -> g.feed(buf, n) }
            if (!rec.start()) {
                RecordingService.end(app)
                val deliver = sink
                sink = null
                deliver?.invoke(Outcome.Error("Microfono non disponibile (permesso o altra app in uso)"))
                return
            }
            googleRecorder = rec
        }
        if (!g.start()) {
            googleRecorder?.stop(); googleRecorder = null
            appContext?.let { RecordingService.end(it) }
            val deliver = sink
            sink = null
            deliver?.invoke(Outcome.Error("Riconoscimento vocale di Google non disponibile: scegli Whisper nelle impostazioni"))
            return
        }
        google = g
        setState(State.RECORDING)
        main.postDelayed(autoStop, MAX_SECONDS * 1000L)
    }

    private var stopTimeMark: () -> Unit = {}

    /** Ferma la registrazione e avvia trascrizione + correzione. */
    fun stop() {
        google?.let { g ->
            if (state != State.RECORDING) return
            main.removeCallbacks(autoStop)
            stopTimeMark()
            setState(State.TRANSCRIBING)
            googleAudio = googleRecorder?.stop()
            g.stop()
            return
        }
        val rec = recorder ?: return
        if (state != State.RECORDING) return
        recorder = null
        val audio = rec.stop()
        val app = appContext ?: return
        RecordingService.end(app)
        val deliver = sink
        sink = null
        setState(State.TRANSCRIBING)
        scope.launch {
            val outcome = try {
                process(app, audio)
            } catch (e: Throwable) {
                Outcome.Error("Errore di trascrizione: ${e.message}")
            }
            setState(State.IDLE)
            main.post { deliver?.invoke(outcome) }
            scheduleRelease()
        }
    }

    fun toggle(context: Context, onResult: (Outcome) -> Unit) {
        when (state) {
            State.IDLE -> start(context, onResult)
            State.RECORDING -> stop()
            State.TRANSCRIBING -> {}
        }
    }

    /** Annulla una registrazione in corso senza trascrivere. */
    fun cancel() {
        main.removeCallbacks(autoStop)
        google?.cancel(); google = null; pendingGoogle = null
        googleRecorder?.stop(); googleRecorder = null; googleAudio = null
        watcherJob?.cancel(); chunkJob?.cancel()
        synchronized(partials) { partials.clear() }; processedUpTo = 0
        recorder?.stop(); recorder = null; sink = null; pendingStart = false
        appContext?.let { RecordingService.end(it) }
        if (state == State.TRANSCRIBING) WhisperNative.abort()
        setState(State.IDLE)
    }

    private suspend fun process(app: Context, audio: FloatArray): Outcome {
        // dopo cancelAndJoin il controllore è fermo: processedUpTo e chunkJob sono coerenti tra loro
        watcherJob?.cancelAndJoin()
        // meno di mezzo secondo o solo silenzio: niente da trascrivere (evita le "allucinazioni")
        if (audio.size < AudioRecorder.SAMPLE_RATE / 2 || rms(audio) < 0.003f) return Outcome.Empty
        val t0 = System.currentTimeMillis()
        ensureModel(app) ?: return Outcome.Error("Impossibile caricare il modello")
        val t1 = System.currentTimeMillis()
        chunkJob?.join()   // aspetta l'eventuale pezzo ancora in lavorazione
        val start = processedUpTo.coerceAtMost(audio.size)
        val last = transcribeRaw(app, audio.copyOfRange(start, audio.size))
            ?: return Outcome.Error("Trascrizione non riuscita")
        val t2 = System.currentTimeMillis()
        val pieces = synchronized(partials) { partials.toList().also { partials.clear() } } + last.trim()
        processedUpTo = 0
        var text = TextCleaner.baseCleanup(pieces.filter { it.isNotBlank() }.joinToString(" "))
        if (text.isBlank()) return Outcome.Empty
        var gemini = "spenta"
        if (Prefs(app).aiCorrection) {
            text = TextCleaner.ruleFilter(text)
            val g = GeminiProofreader.proofread(app, text)
            gemini = if (g != null) "Gemini" else "solo filtro"
            g?.let { if (it.isNotBlank()) text = it }
        }
        val t3 = System.currentTimeMillis()
        lastTimings = "audio %.1f s (%d pezzi già pronti) · attesa modello %.1f s · ultimo pezzo %.1f s · correzione (%s) %.1f s · %d thread"
            .format(audio.size / 16000.0, pieces.size - 1, (t1 - t0) / 1000.0, (t2 - t1) / 1000.0, gemini, (t3 - t2) / 1000.0, threads())
        return Outcome.Text(text)
    }

    /** Whisper lavora su finestre di 30 s: sotto 1 s aggiunge silenzio per stabilità. */
    private fun padded(a: FloatArray): FloatArray =
        if (a.size >= AudioRecorder.SAMPLE_RATE + 1600) a
        else a.copyOf(AudioRecorder.SAMPLE_RATE + 1600)

    private fun rms(a: FloatArray): Float {
        var s = 0.0
        for (v in a) s += v * v
        return kotlin.math.sqrt(s / a.size).toFloat()
    }

    private fun threads(): Int =
        (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6)

    private suspend fun ensureModel(app: Context): Long? = modelMutex.withLock {
        val model = Models.active(app) ?: return@withLock null
        if (ctxPtr != 0L && loadedModelId == model.id) return@withLock ctxPtr
        if (ctxPtr != 0L) { WhisperNative.freeContext(ctxPtr); ctxPtr = 0L; loadedModelId = null }
        if (!Models.isInstalled(app, model)) return@withLock null
        val p = withContext(Dispatchers.IO) { WhisperNative.initContext(Models.file(app, model).absolutePath) }
        if (p == 0L) return@withLock null
        ctxPtr = p; loadedModelId = model.id
        p
    }

    /** Libera la RAM del modello dopo 3 minuti di inattività. */
    private fun scheduleRelease() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(3 * 60_000L)
            if (state == State.IDLE) modelMutex.withLock {
                if (ctxPtr != 0L) { WhisperNative.freeContext(ctxPtr); ctxPtr = 0L; loadedModelId = null }
            }
        }
    }

    fun isModelLoaded() = ctxPtr != 0L

    /** Tempi dell'ultima dettatura, per capire dove si perde tempo. */
    @Volatile var lastTimings: String = "nessuna dettatura ancora"
        private set
}
