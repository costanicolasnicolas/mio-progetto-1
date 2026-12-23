package it.voxlibro.app.engine

import android.content.Context
import it.voxlibro.app.net.ModelSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Installazione e rimozione dei modelli in files/models/<id>. Un modello è valido solo se tutti gli SHA-256 coincidono. */
class ModelStore(private val context: Context) {
    sealed interface State {
        data object Missing : State
        data class Installing(val fraction: Float) : State
        data object Ready : State
        data class Failed(val reason: String) : State
    }

    private val root = File(context.filesDir, "models")
    private val states = Catalog.models.associate { it.id to MutableStateFlow<State>(if (marker(it).exists()) State.Ready else State.Missing) }

    fun dir(m: ModelPack) = File(root, m.id)
    private fun marker(m: ModelPack) = File(dir(m), ".ok-${m.version}")
    fun state(m: ModelPack): StateFlow<State> = states.getValue(m.id)
    fun ready(m: ModelPack) = states.getValue(m.id).value is State.Ready
    fun size(m: ModelPack) = dir(m).walk().filter { it.isFile }.sumOf { it.length() }

    /** Bloccante. Copia dall'APK oppure scarica, secondo la variante installata. */
    @Synchronized
    fun install(m: ModelPack, cancelled: () -> Boolean = { false }): Boolean {
        val st = states.getValue(m.id)
        if (marker(m).exists()) { st.value = State.Ready; return true }
        val d = dir(m).apply { mkdirs() }
        if (context.filesDir.usableSpace < m.bytes + (50L shl 20)) { st.value = State.Failed("Spazio insufficiente: servono ${(m.bytes shr 20) + 50} MB liberi."); return false }
        try {
            var done = 0L
            st.value = State.Installing(0f)
            for (f in m.files) {
                val out = File(d, f.name)
                if (!(out.length() == f.size && sha(out) == f.sha256)) {
                    val part = File(d, f.name + ".part")
                    ModelSource.fetch(context, m, f, part, cancelled) { n -> st.value = State.Installing((done + n).toFloat() / m.bytes) }
                    if (sha(part) != f.sha256) { part.delete(); throw java.io.IOException("Il file ${f.name} non supera il controllo di integrità.") }
                    out.delete()
                    if (!part.renameTo(out)) throw java.io.IOException("Impossibile salvare ${f.name}.")
                }
                done += f.size
            }
            d.listFiles()?.filter { it.name.startsWith(".ok") }?.forEach { it.delete() }
            marker(m).writeText("ok")
            st.value = State.Ready
            return true
        } catch (e: Exception) {
            st.value = if (cancelled()) State.Missing else State.Failed(e.message ?: "Installazione non riuscita.")
            return false
        }
    }

    fun remove(m: ModelPack) { marker(m).delete(); dir(m).deleteRecursively(); states.getValue(m.id).value = State.Missing }

    companion object {
        fun sha(f: File): String = f.inputStream().use { sha(it) }
        fun sha(i: InputStream): String {
            val md = MessageDigest.getInstance("SHA-256"); val b = ByteArray(1 shl 16)
            while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
        inline fun copy(i: InputStream, o: java.io.OutputStream, start: Long, cancelled: () -> Boolean, onBytes: (Long) -> Unit) {
            val b = ByteArray(1 shl 16); var t = start; var last = 0L
            while (true) {
                if (cancelled()) throw java.io.IOException("Annullato")
                val n = i.read(b); if (n < 0) break
                o.write(b, 0, n); t += n
                if (t - last > 1 shl 20) { last = t; onBytes(t) }
            }
            onBytes(t)
        }
    }
}
