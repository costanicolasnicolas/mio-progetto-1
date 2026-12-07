package app.dettami

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.media.AudioFormat
import android.os.ParcelFileDescriptor
import java.io.OutputStream

/**
 * Motore veloce: riconoscimento vocale di Google sul dispositivo (offline, nessun server).
 * Registra a sessioni consecutive: quando Google chiude una frase, se l'utente non ha ancora
 * toccato "stop", si riparte subito e il testo si accumula. Va usato dal thread principale.
 */
class GoogleEngine(
    private val context: Context,
    private val onFinished: (text: String?, error: String?) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private val pieces = mutableListOf<String>()
    private var lastPartial = ""
    @Volatile private var wantStop = false
    private var finished = false
    private var restarts = 0

    /** Canale verso Google: l'audio lo registra Dettami (Android 13+), così vale il suo microfono in primo piano. */
    @Volatile private var currentOut: OutputStream? = null
    private var currentRead: ParcelFileDescriptor? = null
    /** Google ha dato un errore: si continua a registrare e allo stop trascrive Whisper. */
    @Volatile private var failed = false
    private val useOwnAudio = Build.VERSION.SDK_INT >= 33

    /** Riceve l'audio registrato da Dettami e lo passa alla sessione di Google in corso. */
    fun feed(buf: ShortArray, n: Int) {
        val out = currentOut ?: return
        val bytes = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = buf[i].toInt()
            bytes[2 * i] = (v and 0xFF).toByte()
            bytes[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
        }
        try { out.write(bytes) } catch (_: Throwable) { if (currentOut === out) currentOut = null }
    }

    private fun closeOut() {
        val out = currentOut
        currentOut = null
        try { out?.close() } catch (_: Throwable) {}
    }

    private fun closeRead() {
        try { currentRead?.close() } catch (_: Throwable) {}
        currentRead = null
    }

    fun start(): Boolean {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return false
        recognizer = createRecognizer() ?: return false
        recognizer?.setRecognitionListener(listener)
        listen()
        return true
    }

    /** Tocco di stop: chiede a Google di chiudere la frase in corso e restituire il risultato. */
    fun stop() {
        wantStop = true
        if (failed) { pieces.clear(); lastPartial = ""; finish(null); return }  // tutto a Whisper, niente testo a metà
        closeOut()   // fine dell'audio: Google chiude la frase e restituisce il risultato
        try { recognizer?.stopListening() } catch (_: Throwable) { finish(null) }
        // rete di sicurezza: se Google non risponde entro 4 s, si consegna quello che c'è
        main.postDelayed({ finish(null) }, 4000)
    }

    fun cancel() {
        wantStop = true; finished = true
        closeOut()
        destroy()
    }

    private fun createRecognizer(): SpeechRecognizer? = try {
        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
    } catch (t: Throwable) {
        CrashLog.save(context, t); null
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT")
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000)
        if (Build.VERSION.SDK_INT >= 33) {
            // punteggiatura e maiuscole automatiche, dove supportate
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        }
    }

    private fun listen() {
        lastPartial = ""
        try {
            val i = intent()
            if (useOwnAudio) {
                closeOut()
                closeRead()
                val pipe = ParcelFileDescriptor.createPipe()
                currentRead = pipe[0]
                i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
                i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioRecorder.SAMPLE_RATE)
                currentOut = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
            }
            recognizer?.startListening(i)
        } catch (t: Throwable) {
            CrashLog.save(context, t); finish("Riconoscimento Google non avviato")
        }
    }

    private fun finish(error: String?) {
        if (finished) return
        finished = true
        closeOut()
        if (lastPartial.isNotBlank()) pieces.add(lastPartial)
        val text = pieces.joinToString(" ").trim()
        destroy()
        onFinished(text.ifBlank { null }, if (text.isBlank()) error else null)
    }

    private fun destroy() {
        closeRead()
        try { recognizer?.destroy() } catch (_: Throwable) {}
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.let { if (it.isNotBlank()) lastPartial = it }
        }

        override fun onResults(results: Bundle?) {
            val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!best.isNullOrBlank()) pieces.add(best)
            lastPartial = ""
            if (wantStop || finished) finish(null)
            else listen()   // l'utente sta ancora parlando: nuova frase
        }

        override fun onError(error: Int) {
            if (finished) return
            val fatal = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permesso microfono mancante"
                SpeechRecognizer.ERROR_AUDIO -> "Microfono non disponibile"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Il riconoscimento vocale è occupato da un'altra app"
                12, 13 -> "Lingua italiana offline non installata: Impostazioni > Gestione generale > " +
                    "Lingue > Riconoscimento vocale, oppure usa Whisper"
                else -> "Errore del riconoscimento Google ($error)"
            }
            if (fatal != null && !wantStop && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                // Google non va: si continua a registrare con Dettami, allo stop trascrive Whisper
                CrashLog.save(context, IllegalStateException("Google errore $error: $fatal"))
                failed = true
                closeOut()
                destroy()
                return
            }
            if (wantStop || fatal != null || restarts > 200) { finish(fatal); return }
            // silenzio o nessuna parola: si riascolta finché l'utente non tocca stop
            restarts++
            try { recognizer?.cancel() } catch (_: Throwable) {}
            main.postDelayed({ if (!finished) listen() }, 100)
        }
    }
}
