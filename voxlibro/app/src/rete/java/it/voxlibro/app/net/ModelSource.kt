package it.voxlibro.app.net

import android.content.Context
import it.voxlibro.app.engine.ModelFile
import it.voxlibro.app.engine.ModelPack
import it.voxlibro.app.engine.ModelStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Variante leggera: UNICO punto dell'app che apre connessioni. Scarica file pubblici, senza inviare dati dell'utente,
 * e solo quando si preme "Scarica". Con la modalità offline attiva rifiuta qualunque richiesta.
 */
object ModelSource {
    const val ONLINE = true
    fun available(context: Context, m: ModelPack) = m.files.all { it.url != null }

    fun fetch(context: Context, m: ModelPack, f: ModelFile, out: File, cancelled: () -> Boolean, onBytes: (Long) -> Unit) {
        if (context.getSharedPreferences("settings", 0).getBoolean("offline", false)) throw IOException("La modalità solo offline è attiva: disattivala nelle impostazioni per scaricare.")
        val url = f.url ?: throw IOException("File non disponibile per il download.")
        val have = out.length().takeIf { it < f.size } ?: 0L
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "VoxLibro")
        if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
        try {
            val resume = c.responseCode == 206
            if (c.responseCode !in 200..206) throw IOException("Il server ha risposto ${c.responseCode}. Riprova più tardi.")
            c.inputStream.use { i -> FileOutputStream(out, resume).use { o -> ModelStore.copy(i, o, if (resume) have else 0, cancelled, onBytes) } }
        } catch (e: java.net.UnknownHostException) { throw IOException("Nessuna connessione a Internet.") } finally { c.disconnect() }
    }
}
