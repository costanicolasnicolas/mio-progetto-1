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

/** Legge da Android il motivo delle ultime chiusure dell'app (anche quelle forzate dal sistema). */
object ExitReasons {
    private val NAMES = mapOf(
        0 to "SCONOSCIUTO", 1 to "USCITA VOLONTARIA", 2 to "SEGNALE", 3 to "MEMORIA BASSA",
        4 to "CRASH JAVA", 5 to "CRASH NATIVO", 6 to "ANR (BLOCCO)", 7 to "ERRORE DI AVVIO",
        8 to "CAMBIO PERMESSI", 9 to "TROPPE RISORSE", 10 to "CHIUSA DALL'UTENTE",
        11 to "FERMATA DALL'UTENTE", 12 to "DIPENDENZA CHIUSA", 13 to "ALTRO", 14 to "CONGELATA",
        15 to "PACCHETTO CAMBIATO", 16 to "APP AGGIORNATA",
    )

    fun report(c: Context): String? = try {
        val am = c.getSystemService(android.app.ActivityManager::class.java)
        val list = am.getHistoricalProcessExitReasons(c.packageName, 0, 5)
        val seen = c.getSharedPreferences("dettami", Context.MODE_PRIVATE).getLong("exit_seen", 0)
        val fresh = list.filter { it.timestamp > seen && it.reason !in setOf(10, 11, 15, 16) }
        if (fresh.isEmpty()) null else buildString {
            for (e in fresh) {
                append(java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.ITALY).format(e.timestamp))
                append(" ").append(NAMES[e.reason] ?: "motivo ${e.reason}")
                append(" | ").append(e.description ?: "-")
                append(" | importanza ").append(e.importance).append("\n")
                if (e.reason == 5 || e.reason == 6) {
                    try {
                        e.traceInputStream?.use { ins ->
                            append(String(ins.readBytes().take(3000).toByteArray())).append("\n")
                        }
                    } catch (_: Throwable) {}
                }
            }
        }
    } catch (t: Throwable) { null }

    fun markSeen(c: Context) {
        c.getSharedPreferences("dettami", Context.MODE_PRIVATE).edit()
            .putLong("exit_seen", System.currentTimeMillis()).apply()
    }
}

/** Traccia degli ultimi passi eseguiti, scritta subito su file: dice dove si era arrivati prima di una chiusura. */
object Trace {
    private fun f(c: Context) = java.io.File(c.filesDir, "traccia.txt")
    fun step(c: Context, s: String) {
        try {
            val file = f(c)
            val old = if (file.exists()) file.readLines().takeLast(15) else emptyList()
            file.writeText((old + "${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ITALY).format(System.currentTimeMillis())} $s").joinToString("\n"))
        } catch (_: Throwable) {}
    }
    fun read(c: Context): String? = f(c).takeIf { it.exists() }?.readText()
    fun clear(c: Context) { f(c).delete() }
}
