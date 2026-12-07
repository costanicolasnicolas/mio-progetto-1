package app.dettami

import android.content.Context
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.proofreading.Proofreader
import com.google.mlkit.genai.proofreading.ProofreaderOptions
import com.google.mlkit.genai.proofreading.Proofreading
import com.google.mlkit.genai.proofreading.ProofreadingRequest
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Livello 2 della correzione: ML Kit GenAI Proofreading (Gemini Nano, sul dispositivo, tramite AICore).
 * Libreria in beta: ogni errore porta a "non disponibile" e si usa solo il filtro a regole.
 */
object GeminiProofreader {
    enum class Status { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE, ERROR }

    @Volatile private var client: Proofreader? = null

    private fun client(context: Context): Proofreader =
        client ?: synchronized(this) {
            client ?: Proofreading.getClient(
                ProofreaderOptions.builder(context.applicationContext)
                    .setInputType(ProofreaderOptions.InputType.VOICE)
                    .setLanguage(ProofreaderOptions.Language.ITALIAN)
                    .build()
            ).also { client = it }
        }

    suspend fun status(context: Context): Status = try {
        when (client(context).checkFeatureStatus().await()) {
            FeatureStatus.AVAILABLE -> Status.AVAILABLE
            FeatureStatus.DOWNLOADABLE -> Status.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> Status.DOWNLOADING
            else -> Status.UNAVAILABLE
        }
    } catch (e: Throwable) {
        Status.ERROR
    }

    /** Chiede ad AICore di scaricare Gemini Nano (gestito dal sistema, non dall'app). */
    suspend fun download(context: Context, onDone: (Boolean) -> Unit) {
        try {
            client(context).downloadFeature(object : DownloadCallback {
                override fun onDownloadStarted(bytesToDownload: Long) {}
                override fun onDownloadProgress(totalBytesDownloaded: Long) {}
                override fun onDownloadCompleted() = onDone(true)
                override fun onDownloadFailed(e: GenAiException) = onDone(false)
            }).await()
        } catch (e: Throwable) {
            onDone(false)
        }
    }

    /** Corregge il testo a blocchi (circa 60 parole) per stare nei limiti del modello. Null se non riesce. */
    suspend fun proofread(context: Context, text: String, timeoutMs: Long = 20_000): String? {
        if (status(context) != Status.AVAILABLE) return null
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        val out = StringBuilder()
        return withTimeoutOrNull(timeoutMs) {
            try {
                for (chunk in chunks(words)) {
                    val res = client(context).runInference(ProofreadingRequest.builder(chunk).build()).await()
                    val best = res.results.firstOrNull()?.text?.trim()
                    // se il modello stravolge il testo (lunghezza molto diversa) si tiene l'originale
                    val accepted = if (best != null && best.length in (chunk.length * 6 / 10)..(chunk.length * 15 / 10)) best else chunk
                    if (out.isNotEmpty()) out.append(' ')
                    out.append(accepted)
                }
                out.toString()
            } catch (e: Throwable) {
                null
            }
        }
    }

    /** Divide in blocchi chiudendo preferibilmente a fine frase. */
    fun chunks(words: List<String>, target: Int = 60): List<String> {
        val res = mutableListOf<String>()
        var cur = mutableListOf<String>()
        for (w in words) {
            cur.add(w)
            val endOfSentence = w.endsWith('.') || w.endsWith('!') || w.endsWith('?')
            if ((cur.size >= target && endOfSentence) || cur.size >= target * 2) {
                res.add(cur.joinToString(" ")); cur = mutableListOf()
            }
        }
        if (cur.isNotEmpty()) res.add(cur.joinToString(" "))
        return res
    }
}
