package app.dettami

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.io.File
import java.security.MessageDigest

/** Modelli Whisper scaricabili (formato ggml di whisper.cpp, repository Hugging Face ufficiale). */
data class WhisperModel(
    val id: String,
    val label: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
) {
    val url: String
        get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/$REVISION/$fileName"

    companion object {
        /** Commit fissato del repository dei modelli: il file non può cambiare sotto i piedi. */
        const val REVISION = "5359861c739e955e79d9a303bcbc70fb988958b1"
    }
}

object Models {
    val LARGE_TURBO = WhisperModel(
        id = "large-v3-turbo-q5_0",
        label = "Large v3 Turbo (più preciso, circa 5 volte più lento)",
        fileName = "ggml-large-v3-turbo-q5_0.bin",
        sizeBytes = 574_041_195L,
        sha256 = "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2",
    )
    val SMALL = WhisperModel(
        id = "small-q5_1",
        label = "Small (veloce, consigliato)",
        fileName = "ggml-small-q5_1.bin",
        sizeBytes = 190_085_487L,
        sha256 = "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb",
    )
    val ALL = listOf(LARGE_TURBO, SMALL)

    /** Modello da usare: quello scelto se scaricato, altrimenti qualunque modello già scaricato. */
    fun active(context: Context): WhisperModel? {
        val chosen = byId(Prefs(context).modelId)
        if (isInstalled(context, chosen)) return chosen
        return ALL.firstOrNull { isInstalled(context, it) }
    }

    fun byId(id: String): WhisperModel = ALL.firstOrNull { it.id == id } ?: SMALL

    /** Tab S8 Ultra (SM-X90x) -> small; altri dispositivi con almeno 10 GB di RAM -> turbo. */
    fun defaultForDevice(context: Context? = null): WhisperModel {
        if (Build.MODEL.uppercase().startsWith("SM-X90")) return SMALL
        if (context != null) return SMALL   // velocità prima di tutto: Small è circa 5 volte più veloce
        val ram = context?.let {
            val mi = ActivityManager.MemoryInfo()
            (it.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            mi.totalMem
        } ?: Runtime.getRuntime().maxMemory()
        return if (ram >= 10L * 1024 * 1024 * 1024) LARGE_TURBO else SMALL
    }

    fun dir(context: Context): File =
        File(context.filesDir, "models").apply { mkdirs() }

    fun file(context: Context, m: WhisperModel) = File(dir(context), m.fileName)

    fun isInstalled(context: Context, m: WhisperModel): Boolean {
        val f = file(context, m)
        return f.exists() && f.length() == m.sizeBytes && verifiedMarker(context, m).exists()
    }

    private fun verifiedMarker(context: Context, m: WhisperModel) =
        File(context.filesDir, "verified-${m.id}")

    /**
     * Avvia il download dentro l'app (nessun servizio in primo piano: su Android 17 il rifiuto del
     * primo piano faceva chiudere l'app). Tenere Dettami aperta finché finisce.
     */
    fun startDownload(context: Context, m: WhisperModel): Long {
        verifiedMarker(context, m).delete()
        ModelDownloader.start(context, m)
        return 1
    }

    data class Progress(val running: Boolean, val done: Long, val total: Long, val failed: Boolean, val error: String?)

    fun downloadProgress(context: Context, m: WhisperModel): Progress? {
        val st = ModelDownloader.status
        if (st.modelId != m.id) return null
        return Progress(st.running, st.done, m.sizeBytes, st.error != null, st.error)
    }

    fun markVerified(context: Context, m: WhisperModel, hex: String) = verifiedMarker(context, m).writeText(hex)

    /** Controlla dimensione e SHA-256; se il file è corrotto lo elimina. Lento: chiamare fuori dal thread UI. */
    fun verify(context: Context, m: WhisperModel): Boolean {
        val f = file(context, m)
        if (!f.exists() || f.length() != m.sizeBytes) return false
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().buffered(1 shl 20).use { ins ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        return if (hex == m.sha256) {
            verifiedMarker(context, m).writeText(hex)
            true
        } else {
            f.delete()
            false
        }
    }

    fun delete(context: Context, m: WhisperModel) {
        file(context, m).delete()
        verifiedMarker(context, m).delete()
    }

    fun digestForTest(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
