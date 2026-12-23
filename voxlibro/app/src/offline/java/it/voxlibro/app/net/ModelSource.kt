package it.voxlibro.app.net

import android.content.Context
import it.voxlibro.app.engine.ModelFile
import it.voxlibro.app.engine.ModelPack
import it.voxlibro.app.engine.ModelStore
import java.io.File

/** Variante completa: i modelli sono dentro l'APK. Nel manifest non c'è il permesso INTERNET. */
object ModelSource {
    const val ONLINE = false
    fun available(context: Context, m: ModelPack) = context.assets.list("models/${m.id}")?.isNotEmpty() == true

    fun fetch(context: Context, m: ModelPack, f: ModelFile, out: File, cancelled: () -> Boolean, onBytes: (Long) -> Unit) {
        context.assets.open("models/${m.id}/${f.name}").use { i -> out.outputStream().use { o -> ModelStore.copy(i, o, 0, cancelled, onBytes) } }
    }
}
