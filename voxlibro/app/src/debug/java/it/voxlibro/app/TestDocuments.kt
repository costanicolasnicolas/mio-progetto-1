package it.voxlibro.app

import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import java.io.File

/** Provider minimo su una cartella interna, usato dai test strumentati. */
class TestDocuments : DocumentsProvider() {
    private val root get() = File(context!!.filesDir, "testdocs").apply { mkdirs() }
    private fun f(id: String) = if (id == "root") root else File(root, id)
    private val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_FLAGS, Document.COLUMN_LAST_MODIFIED)
    private fun MatrixCursor.add(id: String) { val x = f(id); addRow(arrayOf(id, if (id == "root") "root" else x.name, if (x.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream", x.length(), Document.FLAG_DIR_SUPPORTS_CREATE or Document.FLAG_SUPPORTS_WRITE, 0L)) }
    override fun onCreate() = true
    override fun queryRoots(p: Array<out String>?) = MatrixCursor(arrayOf("root_id"))
    override fun queryDocument(id: String, p: Array<out String>?) = MatrixCursor(cols).apply { add(id) }
    override fun queryChildDocuments(id: String, p: Array<out String>?, s: String?) = MatrixCursor(cols).apply { f(id).listFiles()?.forEach { add(it.relativeTo(root).path) } }
    override fun isChildDocument(parent: String, doc: String) = true
    override fun openDocument(id: String, mode: String, c: CancellationSignal?): ParcelFileDescriptor = ParcelFileDescriptor.open(f(id), ParcelFileDescriptor.parseMode(mode))
    override fun createDocument(parent: String, mime: String, name: String): String { val x = File(f(parent), name); if (mime == Document.MIME_TYPE_DIR) x.mkdirs() else x.createNewFile(); return x.relativeTo(root).path }
}
