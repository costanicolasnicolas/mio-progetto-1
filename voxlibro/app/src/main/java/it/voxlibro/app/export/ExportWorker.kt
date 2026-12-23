package it.voxlibro.app.export

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.work.*
import it.voxlibro.app.App
import it.voxlibro.app.R
import it.voxlibro.app.data.Book
import it.voxlibro.app.data.Chapter
import it.voxlibro.app.engine.*
import it.voxlibro.app.text.Segmenter
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Genera i file audio nella cartella scelta dall'utente, uno per capitolo.
 * Il lavoro è ripartibile: l'audio grezzo del capitolo in corso è salvato segmento per segmento,
 * i capitoli già finiti sono annotati in un registro.
 */
class ExportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = context.applicationContext as App

    override suspend fun getForegroundInfo() = info("Preparazione…", 0f)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val bookId = inputData.getLong(BOOK, -1); val only = inputData.getInt(CHAPTER, -1)
        val voice = Catalog.voice(inputData.getString(VOICE)); val speed = inputData.getFloat(SPEED, 1f)
        val mp3 = inputData.getString(FORMAT) == "mp3"; val tree = Uri.parse(inputData.getString(TREE))
        val work = File(applicationContext.filesDir, "export/$id").apply { mkdirs() }
        // Le esportazioni sono in fila una alla volta: le altre cartelle sono resti di lavori annullati.
        work.parentFile?.listFiles()?.filter { it != work }?.forEach { it.deleteRecursively() }
        try {
            runCatching { setForeground(info("Preparazione…", 0f)) }
            val book = app.library.dao.get(bookId) ?: return@withContext fail("Il libro non è più in libreria.")
            val chapters = app.library.dao.chapters(bookId).filter { only < 0 || it.idx == only }
            val total = chapters.sumOf { it.chars.toLong() }.coerceAtLeast(1)
            val log = File(work, "fatti.txt"); val done = if (log.exists()) log.readLines().mapNotNull { it.toIntOrNull() }.toMutableSet() else mutableSetOf()
            var before = 0L
            for (c in chapters) {
                if (c.idx !in done) {
                    chapter(book, c, voice, speed, mp3, tree, work) { chars -> report(c.title, (before + chars).toFloat() / total) }
                    log.appendText("${c.idx}\n")
                }
                before += c.chars
            }
            work.deleteRecursively()
            notifyEnd("Esportazione completata", "${book.title}: ${chapters.size} file nella cartella scelta.")
            Result.success(workDataOf("files" to chapters.size))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ModelMissing) { fail(e.message!!) }
        catch (e: SecurityException) { fail("La cartella scelta non è più accessibile. Riavvia l'esportazione scegliendone un'altra.") }
        catch (e: IOException) { fail(if (applicationContext.filesDir.usableSpace < 30L shl 20) "Memoria del telefono piena." else e.message ?: "Errore di scrittura.") }
        catch (e: SynthesisCancelled) { throw CancellationException("annullata") }
        catch (e: Exception) { fail("Errore imprevisto: ${e.message ?: e.javaClass.simpleName}") }

    }

    private suspend fun chapter(book: Book, c: Chapter, voice: Voice, speed: Float, mp3: Boolean, tree: Uri, work: File, progress: suspend (Long) -> Unit) {
        val raw = File(work, "${c.idx}.pcm"); val mark = File(work, "${c.idx}.pos")
        val segments = Segmenter.segment(app.library.chapterText(book.id, c.idx))
        var (next, bytes, rate) = mark.takeIf { it.exists() }?.readText()?.split(' ')?.map { it.toLong() }?.takeIf { it.size == 3 && raw.length() >= it[1] } ?: listOf(0L, 0L, 0L)
        RandomAccessFile(raw, "rw").use { it.setLength(bytes) }
        FileOutputStream(raw, true).use { out ->
            for (i in next.toInt() until segments.size) {
                currentCoroutineContext().ensureActive()
                val s = segments[i]
                val cached = app.cache.file(s.text, voice, s.pauseMs)
                val data = if (cached.exists()) cached.readBytes().let { b -> rate = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(24).toLong(); b.copyOfRange(44, b.size) }
                else app.speech.speak(s.text, voice, s.pauseMs) { isStopped }.let { p -> rate = p.sampleRate.toLong(); Wav.pcm16(p.samples) }
                out.write(data); out.flush(); bytes += data.size
                mark.writeText("${i + 1} $bytes $rate")
                progress((s.start + s.text.length).toLong())
            }
        }
        val name = "%03d - %s".format(c.idx + 1, safe(c.title)); val folder = folder(tree, safe(book.title))
        encode(raw, rate.toInt(), speed, mp3, folder, name, book, c)
        raw.delete(); mark.delete()
    }

    private fun encode(raw: File, rate: Int, speed: Float, mp3: Boolean, folder: Uri, name: String, book: Book, c: Chapter) {
        // Prima su file locale (serve riscrivere l'intestazione WAV), poi copia nella cartella dell'utente.
        val tmp = File(raw.path + ".out")
        val sonic = if (speed == 1f) null else SonicAudioProcessor().apply { setSpeed(speed); configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT)); flush(AudioProcessor.StreamMetadata.DEFAULT) }
        val enc = if (mp3) Mp3Encoder(rate, if (rate > 32000) 128 else 96) else null
        var written = 0L
        try {
            tmp.outputStream().buffered(1 shl 16).use { out ->
                if (mp3) out.write(id3(name.substringAfter(" - "), book, c)) else out.write(ByteArray(44))
                fun sink(b: ByteArray, n: Int) {
                    if (n == 0) return
                    if (enc != null) { val s = ShortArray(n / 2); ByteBuffer.wrap(b, 0, n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s); out.write(enc.encode(s, s.size)) } else out.write(b, 0, n)
                    written += n
                }
                fun drain() { while (true) { val o = sonic!!.output; if (!o.hasRemaining()) break; val b = ByteArray(o.remaining()); o.get(b); sink(b, b.size) } }
                raw.inputStream().use { i ->
                    val b = ByteArray(1 shl 16)
                    while (true) {
                        val n = i.readNBytesCompat(b); if (n <= 0) break
                        if (sonic == null) sink(b, n) else { val d = ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder()); d.put(b, 0, n); d.flip(); sonic.queueInput(d); drain() }
                    }
                }
                sonic?.let { it.queueEndOfStream(); drain() }
                enc?.let { out.write(it.flush()) }
            }
            if (!mp3) RandomAccessFile(tmp, "rw").use { it.write(Wav.header(written, rate)) }
            val cr = applicationContext.contentResolver
            val mime = if (mp3) "audio/mpeg" else "audio/x-wav"
            val uri = DocumentsContract.createDocument(cr, folder, mime, "$name.${if (mp3) "mp3" else "wav"}") ?: throw IOException("Impossibile creare il file nella cartella scelta.")
            (cr.openOutputStream(uri, "w") ?: throw IOException("Impossibile scrivere nella cartella scelta.")).use { o: OutputStream -> tmp.inputStream().use { it.copyTo(o, 1 shl 16) } }
        } finally { enc?.close(); tmp.delete() }
    }

    private fun java.io.InputStream.readNBytesCompat(b: ByteArray): Int { var t = 0; while (t < b.size) { val n = read(b, t, b.size - t); if (n < 0) break; t += n }; return t }

    /** Cartella con il titolo del libro, riusata se esiste. */
    private fun folder(tree: Uri, title: String): Uri {
        val cr = applicationContext.contentResolver; val rootId = DocumentsContract.getTreeDocumentId(tree)
        cr.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { q ->
            while (q.moveToNext()) if (q.getString(1) == title && q.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) return DocumentsContract.buildDocumentUriUsingTree(tree, q.getString(0))
        }
        return DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, rootId), DocumentsContract.Document.MIME_TYPE_DIR, title) ?: throw IOException("Impossibile creare la cartella del libro.")
    }

    private fun safe(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trim('.').take(80).ifEmpty { "Audiolibro" }

    private fun id3(title: String, b: Book, c: Chapter): ByteArray {
        fun frame(id: String, v: String): ByteArray { val t = byteArrayOf(1) + v.toByteArray(Charsets.UTF_16LE).let { byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + it }
            return id.toByteArray() + ByteBuffer.allocate(4).putInt(t.size).array() + byteArrayOf(0, 0) + t }
        val f = frame("TIT2", title) + frame("TALB", b.title) + frame("TPE1", b.author ?: "VoxLibro") + frame("TRCK", "${c.idx + 1}/${b.chapterCount}") + frame("TCON", "Audiobook")
        val n = f.size
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0, (n shr 21 and 127).toByte(), (n shr 14 and 127).toByte(), (n shr 7 and 127).toByte(), (n and 127).toByte()) + f
    }

    private var lastReport = 0L
    private suspend fun report(chapter: String, f: Float) {
        val now = System.currentTimeMillis(); if (now - lastReport < 700) return
        lastReport = now
        setProgress(workDataOf(PROGRESS to f, "chapter" to chapter))
        runCatching { setForeground(info(chapter, f)) }
    }

    private fun fail(m: String): Result { notifyEnd("Esportazione non riuscita", m); return Result.failure(workDataOf("error" to m)) }
    private val nm = context.getSystemService(NotificationManager::class.java)

    private fun builder(): NotificationCompat.Builder {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Esportazione audiolibri", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_stat)
    }

    private fun info(text: String, f: Float): ForegroundInfo {
        val n: Notification = builder().setContentTitle("Esportazione audiolibro").setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100, (f * 100).toInt(), f == 0f).addAction(0, "Annulla", WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)).build()
        return if (Build.VERSION.SDK_INT >= 35) ForegroundInfo(42, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        else if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(42, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(42, n)
    }

    private fun notifyEnd(t: String, m: String) { runCatching { nm.notify(43, builder().setContentTitle(t).setContentText(m).setStyle(NotificationCompat.BigTextStyle().bigText(m)).setAutoCancel(true).build()) } }

    companion object {
        const val PROGRESS = "progress"; const val TAG = "export"
        private const val CHANNEL = "export"; private const val BOOK = "book"; private const val CHAPTER = "chapter"; private const val VOICE = "voice"
        private const val SPEED = "speed"; private const val FORMAT = "format"; private const val TREE = "tree"

        fun start(context: Context, bookId: Long, chapter: Int?, voice: Voice, speed: Float, mp3: Boolean, tree: Uri) {
            val r = OneTimeWorkRequestBuilder<ExportWorker>().addTag(TAG)
                .setInputData(workDataOf(BOOK to bookId, CHAPTER to (chapter ?: -1), VOICE to voice.id, SPEED to speed, FORMAT to if (mp3) "mp3" else "wav", TREE to tree.toString()))
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()
            WorkManager.getInstance(context).enqueueUniqueWork(TAG, ExistingWorkPolicy.APPEND_OR_REPLACE, r)
        }
    }
}
