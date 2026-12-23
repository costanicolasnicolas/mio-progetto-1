package it.voxlibro.app

import android.app.Application
import android.content.ComponentCallbacks2
import it.voxlibro.app.data.Db
import it.voxlibro.app.data.Library
import it.voxlibro.app.data.Settings
import it.voxlibro.app.engine.AudioCache
import it.voxlibro.app.engine.ModelStore
import it.voxlibro.app.engine.Speech
import it.voxlibro.app.player.Narrator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

open class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings by lazy { Settings(this) }
    val library by lazy { Library(this, Db.open(this).books()) }
    val models by lazy { ModelStore(this) }
    val speech by lazy { Speech(models) }
    val cache by lazy { AudioCache(this, speech).also { it.limitBytes = settings.now.cacheMb.toLong() shl 20 } }
    /** Creato al primo uso sul thread principale. */
    val narrator by lazy { Narrator(this) }

    override fun onCreate() {
        super.onCreate()
        scope.launch(Dispatchers.IO) { library.cleanup() }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) speech.release()   // non fa nulla se sta generando
    }
}
