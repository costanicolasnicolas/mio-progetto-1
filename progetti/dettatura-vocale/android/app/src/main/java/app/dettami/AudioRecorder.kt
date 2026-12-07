package app.dettami

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.thread

/**
 * Registra a 16 kHz mono (formato richiesto da Whisper) solo in memoria: l'audio non viene
 * mai scritto su disco né inviato altrove. Si ferma da solo dopo [maxSeconds].
 */
class AudioRecorder(
    private val maxSeconds: Int = 300,
    private val onAutoStop: () -> Unit,
    /** Facoltativo: riceve ogni blocco di audio appena registrato (usato per passarlo a Google). */
    private val onChunk: ((ShortArray, Int) -> Unit)? = null,
) {
    @Volatile private var running = false
    private var worker: Thread? = null
    private var samples = FloatArray(SAMPLE_RATE * 30)
    private var count = 0
    private val lock = Object()

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 4
            )
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release(); return false
        }
        synchronized(lock) { count = 0 }
        try {
            rec.startRecording()
        } catch (e: Exception) {
            rec.release(); return false
        }
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            rec.release(); return false
        }
        running = true
        val maxSamples = SAMPLE_RATE * maxSeconds
        worker = thread(name = "dettami-rec") {
            val buf = ShortArray(minBuf)
            var auto = false
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                try { onChunk?.invoke(buf, n) } catch (_: Throwable) {}
                synchronized(lock) {
                    ensureCapacity(count + n)
                    for (i in 0 until n) samples[count + i] = buf[i] / 32768f
                    count += n
                    if (count >= maxSamples) auto = true
                }
                if (auto) { running = false }
            }
            try { rec.stop() } catch (_: Exception) {}
            rec.release()
            if (auto) onAutoStop()
        }
        return true
    }

    private fun ensureCapacity(n: Int) {
        if (n <= samples.size) return
        var cap = samples.size
        while (cap < n) cap *= 2
        samples = samples.copyOf(cap)
    }

    /** Ferma e restituisce l'audio registrato. */
    fun stop(): FloatArray {
        running = false
        if (Thread.currentThread() !== worker) worker?.join(2000)
        worker = null
        return synchronized(lock) {
            val out = samples.copyOf(count)
            samples = FloatArray(SAMPLE_RATE * 30) // libera la memoria della registrazione
            count = 0
            out
        }
    }

    val isRunning get() = running

    /** Numero di campioni registrati finora. */
    fun size(): Int = synchronized(lock) { count }

    /** Copia dei campioni [from, to) mentre la registrazione continua. */
    fun copyRange(from: Int, to: Int): FloatArray = synchronized(lock) {
        val end = minOf(to, count)
        if (from >= end) FloatArray(0) else samples.copyOfRange(from, end)
    }

    companion object {
        const val SAMPLE_RATE = 16000
    }
}
