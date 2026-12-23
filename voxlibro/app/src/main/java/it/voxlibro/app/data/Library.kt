package it.voxlibro.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import it.voxlibro.app.importer.*
import it.voxlibro.app.text.RawChapter
import kotlinx.coroutines.*
import java.io.File

data class SearchHit(val chapter: Int, val chapterTitle: String, val charPos: Int, val snippet: String, val matchStart: Int, val matchLen: Int)

/** Libri su disco: un file di testo per capitolo in files/books/<id>/. L'originale dell'utente non viene toccato. */
class Library(private val context: Context, val dao: BookDao) {
    private val root = File(context.filesDir, "books")
    fun dir(id: Long) = File(root, id.toString())
    fun chapterText(id: Long, idx: Int): String = File(dir(id), "$idx.txt").readText()

    /** Elimina i resti di importazioni interrotte (app chiusa a metà). */
    suspend fun cleanup() = dao.incomplete().forEach { delete(it.id) }

    suspend fun import(uri: Uri, onProgress: (Float) -> Unit): Long = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val tmp = File.createTempFile("import", null, context.cacheDir)
        try {
            (context.contentResolver.openInputStream(uri) ?: throw ImportException("Il file non è accessibile.")).use { i -> tmp.outputStream().use { i.copyTo(it) } }
            importFile(tmp, name, onProgress)
        } catch (e: java.io.FileNotFoundException) { throw ImportException("Il file non è accessibile o è stato spostato.")
        } catch (e: java.io.IOException) { throw ImportException(if (context.cacheDir.usableSpace < 20L shl 20) "Memoria del telefono piena." else "Lettura del file interrotta.")
        } finally { tmp.delete() }
    }

    suspend fun importFile(file: File, name: String, onProgress: (Float) -> Unit): Long = withContext(Dispatchers.IO) {
        if (file.length() == 0L) throw ImportException("Il file è vuoto.")
        val format = Parsers.forName(name, file.inputStream().use { i -> ByteArray(8).also { i.read(it) } })
        val parser = when (format) { "pdf" -> PdfParser(context); "epub" -> EpubParser(); "docx" -> DocxParser(); else -> TxtParser() }
        val fallback = name.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "Senza titolo" }
        val id = dao.insert(Book(title = fallback, author = null, format = format, cover = null, addedAt = System.currentTimeMillis()))
        try {
            val d = dir(id).apply { mkdirs() }
            var n = 0; var total = 0L
            val job = coroutineContext.job
            val meta = parser.parse(file, object : ImportSink {
                override fun chapter(c: RawChapter) {
                    job.ensureActive()
                    val text = c.text.replace("\r", "").replace(Regex("\n{2,}"), "\n")
                    if (text.none { it.isLetterOrDigit() }) return
                    File(d, "$n.txt").writeText(text)
                    runBlocking { dao.insertChapter(Chapter(id, n, c.title.take(140), text.length, total)) }
                    n++; total += text.length
                }
                override fun progress(fraction: Float) { job.ensureActive(); onProgress(fraction) }
            })
            if (n == 0) throw ImportException("Nel file non c'è testo da leggere.")
            val cover = meta.cover?.let { saveCover(it, File(d, "cover.jpg")) }
            dao.update(dao.get(id)!!.copy(title = meta.title?.ifBlank { null } ?: fallback, author = meta.author, cover = cover, totalChars = total, chapterCount = n, ready = true))
            id
        } catch (e: Throwable) {
            withContext(NonCancellable) { delete(id) }
            when (e) {
                is CancellationException, is ImportException -> throw e
                is OutOfMemoryError -> throw ImportException("Il file è troppo grande per la memoria di questo telefono.")
                else -> throw ImportException("Impossibile leggere il file: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    private fun saveCover(b: ByteArray, out: File): String? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        val opts = BitmapFactory.Options().apply { inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(1, o.outWidth / 500))) }
        val bmp = BitmapFactory.decodeByteArray(b, 0, b.size, opts) ?: return null
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        out.path
    }.getOrNull()

    private fun displayName(uri: Uri): String =
        runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: uri.lastPathSegment ?: "libro"

    suspend fun delete(id: Long) { dao.delete(id); dir(id).deleteRecursively() }

    suspend fun rename(id: Long, title: String, author: String?) { dao.get(id)?.let { dao.update(it.copy(title = title.trim(), author = author?.trim()?.ifEmpty { null })) } }

    /** Cerca capitolo per capitolo ignorando maiuscole e accenti. */
    suspend fun search(id: Long, query: String, limit: Int = 200): List<SearchHit> = withContext(Dispatchers.IO) {
        val q = fold(query.trim()); val out = ArrayList<SearchHit>()
        if (q.length < 2) return@withContext out
        for (c in dao.chapters(id)) {
            ensureActive()
            val t = chapterText(id, c.idx); val f = fold(t)
            var i = f.indexOf(q)
            while (i >= 0 && out.size < limit) {
                val a = (i - 40).coerceAtLeast(0).let { s -> if (s == 0) 0 else t.indexOf(' ', s).let { x -> if (x in s..i) x + 1 else s } }
                out += SearchHit(c.idx, c.title, i, t.substring(a, minOf(t.length, i + q.length + 70)).replace('\n', ' '), i - a, q.length)
                i = f.indexOf(q, i + q.length)
            }
            if (out.size >= limit) break
        }
        out
    }

    companion object {
        private const val FROM = "àáâäèéêëìíîïòóôöùúûüç’"
        private const val TO = "aaaaeeeeiiiioooouuuuc'"
        /** Stessa lunghezza dell'originale: gli indici restano validi. */
        fun fold(s: String) = CharArray(s.length) { i -> val c = s[i].lowercaseChar(); FROM.indexOf(c).let { k -> if (k < 0) c else TO[k] } }.concatToString()
    }
}
