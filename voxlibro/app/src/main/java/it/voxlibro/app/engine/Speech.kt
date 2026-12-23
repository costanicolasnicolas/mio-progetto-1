package it.voxlibro.app.engine

import android.content.Context
import it.voxlibro.app.text.ItalianNormalizer
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

object EngineFactory {
    fun create(m: ModelPack, dir: File): TtsEngine {
        // I core veloci di un telefono sono in genere 2-4: più thread rallentano e scaldano.
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        return when (m.engine) {
            EngineKind.POCKET -> PocketEngine(dir, { File(dir, "${it.file}.vox") }, threads)
            EngineKind.SUPERTONIC -> SupertonicEngine(dir, threads)
        }
    }
}

/**
 * Trasforma testo in audio pronto da riprodurre: normalizza, genera, controlla la durata, rifila i silenzi.
 * Un solo motore resta in memoria; le richieste sono in coda su un unico blocco.
 */
class Speech(private val load: (ModelPack) -> TtsEngine) {
    constructor(store: ModelStore) : this({ m -> if (!store.ready(m)) throw ModelMissing(m); EngineFactory.create(m, store.dir(m)) })

    private val lock = ReentrantLock(true)
    private var engine: TtsEngine? = null
    private var loaded: String? = null

    fun speak(text: String, voice: Voice, pauseMs: Int, cancelled: () -> Boolean = { false }): Pcm {
        lock.lockInterruptibly()                   // chi attende e viene annullato esce subito dalla coda
        try { return speakLocked(text, voice, pauseMs, cancelled) } finally { lock.unlock() }
    }

    private fun speakLocked(text: String, voice: Voice, pauseMs: Int, cancelled: () -> Boolean): Pcm {
        if (cancelled()) throw SynthesisCancelled()
        val e = engineFor(Catalog.model(voice))
        val spoken = ItalianNormalizer.normalize(text)
        if (spoken.none { it.isLetterOrDigit() }) return Pcm(FloatArray(e.sampleRate * max(pauseMs, 200) / 1000), e.sampleRate)
        return finish(guarded(e, spoken, voice, cancelled), pauseMs)
    }

    /**
     * I modelli neurali ogni tanto "derivano": ripetono o tagliano. La durata attesa smaschera quasi tutti i casi;
     * si ritenta con un altro seme e si tiene la versione più plausibile.
     */
    private fun guarded(e: TtsEngine, text: String, voice: Voice, cancelled: () -> Boolean): Pcm {
        var best: Pcm? = null; var bestScore = Double.MAX_VALUE
        val expected = text.length / voice.charsPerSecond + 0.25
        val seed = text.hashCode()
        for (attempt in 0 until ATTEMPTS) {
            val p = e.synthesize(text, voice, seed + attempt * 7919, cancelled)
            val ratio = trimmedSeconds(p) / expected
            val lo = if (text.length < 25) 0.3 else 0.6; val hi = if (text.length < 25) 3.2 else 1.75
            if (p.complete && ratio in lo..hi) return p
            val score = abs(ln(max(ratio, 0.01))) + if (p.complete) 0.0 else 1.0
            if (score < bestScore) { best = p; bestScore = score }
        }
        return best!!
    }

    private fun bounds(p: Pcm): IntRange {
        val w = p.sampleRate / 100; val s = p.samples
        val frames = s.size / w
        fun loud(i: Int): Boolean { var m = 0f; for (k in i * w until (i + 1) * w) m = max(m, abs(s[k])); return m > 0.012f }
        val a = (0 until frames).firstOrNull(::loud) ?: return 0 until 0
        val b = (frames - 1 downTo a).first(::loud)
        return max(0, a * w - p.sampleRate / 25)..min(s.size - 1, (b + 1) * w + p.sampleRate / 12)
    }

    private fun trimmedSeconds(p: Pcm) = bounds(p).let { if (it.isEmpty()) 0.0 else (it.last - it.first) / p.sampleRate.toDouble() }

    private fun finish(p: Pcm, pauseMs: Int): Pcm {
        val r = bounds(p); val n = if (r.isEmpty()) 0 else r.last - r.first + 1
        val out = FloatArray(n + p.sampleRate * pauseMs / 1000)
        if (n > 0) {
            p.samples.copyInto(out, 0, r.first, r.first + n)
            var peak = 0f; for (i in 0 until n) peak = max(peak, abs(out[i]))
            val g = if (peak > 0.97f) 0.97f / peak else 1f
            val fade = min(n / 4, p.sampleRate / 125)
            for (i in 0 until n) out[i] *= g
            for (i in 0 until fade) { val k = i / fade.toFloat(); out[i] *= k; out[n - 1 - i] *= k }
        }
        return Pcm(out, p.sampleRate)
    }

    private fun engineFor(m: ModelPack): TtsEngine {
        engine?.let { if (loaded == m.id) return it; it.close(); engine = null; loaded = null }
        return load(m).also { engine = it; loaded = m.id }
    }

    /** Libera la RAM del modello quando non serve; si ricarica da solo alla richiesta successiva. */
    fun release() { if (lock.tryLock()) try { engine?.close(); engine = null; loaded = null } finally { lock.unlock() } }

    companion object { private const val ATTEMPTS = 3 }
}

class ModelMissing(val model: ModelPack) : RuntimeException("Il modello ${model.name} non è installato.")

object Wav {
    fun header(dataBytes: Long, rate: Int): ByteArray = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt((36 + dataBytes).toInt()); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
        putInt(rate); putInt(rate * 2); putShort(2); putShort(16); put("data".toByteArray()); putInt(dataBytes.toInt())
    }.array()

    fun pcm16(s: FloatArray): ByteArray {
        val b = ByteBuffer.allocate(s.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (x in s) b.putShort((x.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        return b.array()
    }

    fun write(f: File, p: Pcm) { val d = pcm16(p.samples); f.outputStream().buffered().use { it.write(header(d.size.toLong(), p.sampleRate)); it.write(d) } }
    fun durationMs(f: File): Long = RandomAccessFile(f, "r").use { r -> r.seek(24); val rate = Integer.reverseBytes(r.readInt()); (f.length() - 44) * 1000 / (rate * 2) }
}

/** Cache su disco dell'audio generato: riascoltare o tornare indietro non rigenera nulla. */
class AudioCache(context: Context, private val speech: Speech) {
    private val dir = File(context.cacheDir, "audio").apply { mkdirs() }
    @Volatile var limitBytes = 600L shl 20

    fun file(text: String, voice: Voice, pauseMs: Int) = File(dir, key(text, voice, pauseMs))

    fun getOrCreate(text: String, voice: Voice, pauseMs: Int, cancelled: () -> Boolean): File {
        val f = file(text, voice, pauseMs)
        if (f.exists()) { f.setLastModified(System.currentTimeMillis()); return f }
        val p = speech.speak(text, voice, pauseMs, cancelled)
        val tmp = File.createTempFile("gen", null, dir)
        Wav.write(tmp, p)
        if (!tmp.renameTo(f)) { tmp.delete(); throw java.io.IOException("Memoria del telefono non scrivibile.") }
        trim()
        return f
    }

    private var writes = 0
    @Synchronized private fun trim() {
        if (++writes % 20 != 0) return
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        var tot = files.sumOf { it.length() }
        for (f in files.sortedBy { it.lastModified() }) { if (tot <= limitBytes) break; tot -= f.length(); f.delete() }
    }

    fun size() = dir.listFiles()?.sumOf { it.length() } ?: 0L
    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    companion object {
        private const val FORMAT = 1
        fun key(text: String, voice: Voice, pauseMs: Int): String {
            val m = Catalog.model(voice)
            val h = MessageDigest.getInstance("SHA-1").digest("${m.id}|${m.version}|${voice.id}|$pauseMs|$FORMAT|$text".toByteArray())
            return h.joinToString("") { "%02x".format(it) } + ".wav"
        }
    }
}
