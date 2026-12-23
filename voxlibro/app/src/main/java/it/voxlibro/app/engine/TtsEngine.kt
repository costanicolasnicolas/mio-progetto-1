package it.voxlibro.app.engine

import java.io.Closeable

/** Audio mono in virgola mobile, campioni fra -1 e 1. [complete] è falso se il motore non ha raggiunto la fine della frase. */
class Pcm(val samples: FloatArray, val sampleRate: Int, val complete: Boolean = true) {
    val seconds get() = samples.size / sampleRate.toFloat()
}

/**
 * Contratto di un motore vocale. Per aggiungerne uno: implementare questa interfaccia,
 * dichiarare il pacchetto in [Catalog] e collegarlo in [EngineFactory].
 */
interface TtsEngine : Closeable {
    val sampleRate: Int

    /** [text] è già normalizzato. [seed] rende il risultato ripetibile. [cancelled] interrompe la generazione. */
    fun synthesize(text: String, voice: Voice, seed: Int, cancelled: () -> Boolean = { false }): Pcm
}

class SynthesisCancelled : RuntimeException("Generazione interrotta")
