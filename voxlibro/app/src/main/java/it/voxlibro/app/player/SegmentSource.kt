package it.voxlibro.app.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import it.voxlibro.app.engine.AudioCache
import it.voxlibro.app.engine.ModelMissing
import it.voxlibro.app.engine.SynthesisCancelled
import it.voxlibro.app.engine.Voice
import it.voxlibro.app.engine.Wav
import it.voxlibro.app.text.Segment
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Un capitolo in riproduzione: testo diviso e durate, stimate finché il segmento non è stato generato. */
class ChapterAudio(val segments: List<Segment>, val voice: Voice) {
    val key = NEXT.incrementAndGet()
    val durations = LongArray(segments.size) { i -> (segments[i].text.length / voice.charsPerSecond * 1000).toLong() + segments[i].pauseMs }
    val known = BooleanArray(segments.size)
    val totalMs get() = durations.sum()
    fun startOf(i: Int): Long { var t = 0L; for (k in 0 until i) t += durations[k]; return t }
    /** Segmento e scarto interno corrispondenti a una posizione nel capitolo. */
    fun locate(ms: Long): Pair<Int, Long> {
        var t = ms.coerceAtLeast(0)
        for (i in durations.indices) { if (t < durations[i]) return i to t; t -= durations[i] }
        return durations.lastIndex to (durations.last() - 200).coerceAtLeast(0)
    }
    companion object { private val NEXT = AtomicInteger() }
}

/**
 * Sorgente dati "vox://capitolo/segmento": apre il file dalla cache o lo genera in quel momento.
 * ExoPlayer chiede da solo i segmenti successivi per riempire il buffer: è così che la voce viene prodotta in anticipo.
 */
@UnstableApi
class SegmentSource(private val cache: AudioCache, private val chapters: ConcurrentHashMap<Int, ChapterAudio>, private val onDuration: (ChapterAudio, Int, Long) -> Unit) : BaseDataSource(false) {
    private var file: RandomAccessFile? = null
    private var uri: Uri? = null
    private var left = 0L

    override fun open(spec: DataSpec): Long {
        transferInitializing(spec)
        uri = spec.uri
        val ch = chapters[spec.uri.host!!.toInt()] ?: throw InterruptedIOException("Capitolo chiuso")
        val i = spec.uri.lastPathSegment!!.toInt()
        val s = ch.segments[i]
        val f = try {
            cache.getOrCreate(s.text, ch.voice, s.pauseMs) { Thread.currentThread().isInterrupted }
        } catch (e: SynthesisCancelled) { throw InterruptedIOException() }
        catch (e: InterruptedException) { throw InterruptedIOException() }
        catch (e: ModelMissing) { throw NarrationException(e.message!!, e) }
        catch (e: IOException) { throw e }
        catch (e: Throwable) { throw NarrationException("La voce non è riuscita a leggere questo passaggio (${e.message ?: e.javaClass.simpleName}).", e) }
        onDuration(ch, i, Wav.durationMs(f))
        val r = RandomAccessFile(f, "r").also { file = it }
        r.seek(spec.position)
        left = if (spec.length != C.LENGTH_UNSET.toLong()) spec.length else r.length() - spec.position
        transferStarted(spec)
        return left
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val n = file!!.read(b, off, minOf(left, len.toLong()).toInt())
        if (n < 0) return C.RESULT_END_OF_INPUT
        left -= n; bytesTransferred(n)
        return n
    }

    override fun getUri() = uri
    override fun close() { file?.close(); file = null; if (uri != null) { uri = null; transferEnded() } }
}

class NarrationException(message: String, cause: Throwable) : IOException(message, cause)
