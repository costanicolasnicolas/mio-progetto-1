package app.dettami

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
        if (state != State.IDLE || pendingStart) return false
        val app = context.applicationContext
        appContext = app
        val model = Models.byId(Prefs(app).modelId)
        if (!Models.isInstalled(app, model)) {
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
        val rec = AudioRecorder(MAX_SECONDS) { main.post { stop() } }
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
    }

    @Volatile private var pendingStart = false

    /** Ferma la registrazione e avvia trascrizione + correzione. */
    fun stop() {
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
        recorder?.stop(); recorder = null; sink = null; pendingStart = false
        appContext?.let { RecordingService.end(it) }
        if (state == State.TRANSCRIBING) WhisperNative.abort()
        setState(State.IDLE)
    }

    private suspend fun process(app: Context, audio: FloatArray): Outcome {
        // meno di mezzo secondo o solo silenzio: niente da trascrivere (evita le "allucinazioni")
        if (audio.size < AudioRecorder.SAMPLE_RATE / 2 || rms(audio) < 0.003f) return Outcome.Empty
        val ptr = ensureModel(app) ?: return Outcome.Error("Impossibile caricare il modello")
        val raw = modelMutex.withLock {
            WhisperNative.transcribe(ptr, padded(audio), "it", threads())
        } ?: return Outcome.Error("Trascrizione non riuscita")
        var text = TextCleaner.baseCleanup(String(raw, Charsets.UTF_8))
        if (text.isBlank()) return Outcome.Empty
        if (Prefs(app).aiCorrection) {
            text = TextCleaner.ruleFilter(text)
            GeminiProofreader.proofread(app, text)?.let { if (it.isNotBlank()) text = it }
        }
        return if (text.isBlank()) Outcome.Empty else Outcome.Text(text)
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
        val model = Models.byId(Prefs(app).modelId)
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
}
