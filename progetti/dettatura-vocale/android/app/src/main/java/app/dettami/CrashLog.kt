package app.dettami

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File

/** Salva l'ultimo errore in un file locale, così si può leggere e copiare dalla schermata principale. */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "ultimo-errore.txt")

    fun save(c: Context, t: Throwable) {
        try {
            file(c).writeText(
                "Dettami ${BuildConfig.VERSION_NAME} - ${Build.MODEL} Android ${Build.VERSION.RELEASE}\n" +
                    t.stackTraceToString().take(8000)
            )
        } catch (_: Exception) {}
    }

    fun read(c: Context): String? = file(c).takeIf { it.exists() }?.readText()
    fun clear(c: Context) { file(c).delete() }
}

class DettamiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            CrashLog.save(this, e)
            previous?.uncaughtException(thread, e)
        }
    }
}
