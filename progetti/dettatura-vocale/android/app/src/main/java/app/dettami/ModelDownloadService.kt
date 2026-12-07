package app.dettami

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Scarica il modello Whisper (senza il gestore download di sistema): riprende da dove si era fermato,
 * controlla lo SHA-256 e mostra l'avanzamento in una notifica. Non dipende da nessun servizio:
 * [ModelDownloadService] serve solo a tenerlo vivo in background quando Android lo consente.
 */
object ModelDownloader {
    data class Status(
        val modelId: String? = null,
        val running: Boolean = false,
        val done: Long = 0,
        val error: String? = null,
    )

    @Volatile var status = Status()
        private set

    private const val CHANNEL = "download"
    private const val ID = 2

    /** Avvia il download (se non è già in corso). Non lancia mai eccezioni. */
    private val finishListeners = mutableListOf<() -> Unit>()

    /** Se il download è già in corso, aggiunge solo [onFinish] da chiamare alla fine. */
    @Synchronized
    fun start(context: Context, m: WhisperModel, onFinish: () -> Unit = {}) {
        finishListeners.add(onFinish)
        if (status.running) return
        val app = context.applicationContext
        status = Status(m.id, running = true)
        thread(name = "dettami-download") {
            val err = try { download(app, m); null } catch (t: Throwable) {
                CrashLog.save(app, t)
                t.message ?: t.javaClass.simpleName
            }
            status = status.copy(running = false, error = err)
            try {
                nm(app).cancel(ID)
                notifyDone(app, if (err != null) "Download non riuscito: apri Dettami e riprova" else "Modello pronto")
            } catch (_: Throwable) {}
            val listeners = synchronized(this) { finishListeners.toList().also { finishListeners.clear() } }
            listeners.forEach { try { it() } catch (_: Throwable) {} }
        }
    }

    private fun download(app: Context, m: WhisperModel) {
        val target = Models.file(app, m)
        val part = File(target.parentFile, target.name + ".part")
        var attempt = 0
        while (true) {
            try {
                fetch(app, m, part)
                break
            } catch (e: java.io.IOException) {
                // rete instabile: ritenta fino a 5 volte riprendendo dal punto raggiunto
                if (++attempt >= 5) throw e
                Thread.sleep(3000L * attempt)
            }
        }
        status = status.copy(done = part.length())
        notifyProgress(app, m, 100, "Controllo integrità…")
        val hex = sha256(part)
        if (hex != m.sha256) {
            part.delete()
            throw IllegalStateException("file corrotto (impronta diversa)")
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) throw IllegalStateException("impossibile salvare il file")
        Models.markVerified(app, m, hex)
    }

    private fun fetch(app: Context, m: WhisperModel, part: File) {
        var offset = if (part.exists()) part.length() else 0L
        if (offset > m.sizeBytes) { part.delete(); offset = 0 }
        if (offset == m.sizeBytes) return
        val conn = (URL(m.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "Dettami/1.0")
            if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            val code = conn.responseCode
            val append = code == HttpURLConnection.HTTP_PARTIAL
            if (code != HttpURLConnection.HTTP_OK && !append) throw java.io.IOException("risposta del server $code")
            if (!append) offset = 0
            var done = offset
            var lastPct = -1
            conn.inputStream.use { ins ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        status = status.copy(done = done)
                        val pct = (done * 100 / m.sizeBytes).toInt()
                        if (pct != lastPct) {
                            lastPct = pct
                            notifyProgress(app, m, pct, "${done / 1_000_000} di ${m.sizeBytes / 1_000_000} MB")
                        }
                    }
                }
            }
            if (done < m.sizeBytes) throw java.io.IOException("download interrotto")
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().buffered(1 shl 20).use { ins ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ---------- notifiche (mai bloccanti: se falliscono, il download continua) ----------

    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)

    private fun channel(c: Context): String {
        nm(c).createNotificationChannel(NotificationChannel(CHANNEL, "Download modello", NotificationManager.IMPORTANCE_LOW))
        return CHANNEL
    }

    private fun openApp(c: Context) = PendingIntent.getActivity(
        c, 2, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    fun buildProgress(c: Context, m: WhisperModel, pct: Int, text: String): Notification =
        Notification.Builder(c, channel(c))
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle("Dettami: scarico il modello")
            .setContentText(text)
            .setProgress(100, pct, pct == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(c))
            .build()

    private fun notifyProgress(c: Context, m: WhisperModel, pct: Int, text: String) {
        try { nm(c).notify(ID, buildProgress(c, m, pct, text)) } catch (_: Throwable) {}
    }

    private fun notifyDone(c: Context, text: String) {
        nm(c).notify(
            ID + 1,
            Notification.Builder(c, channel(c))
                .setSmallIcon(R.drawable.ic_stat_mic)
                .setContentTitle("Dettami")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(openApp(c))
                .build()
        )
    }

    const val NOTIFICATION_ID = ID
}

/** Tiene vivo il download in background quando Android lo permette; se rifiuta, si chiude subito senza danni. */
class ModelDownloadService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val m = Models.byId(intent?.getStringExtra(EXTRA_MODEL) ?: "")
            val ok = try {
                startForeground(
                    ModelDownloader.NOTIFICATION_ID,
                    ModelDownloader.buildProgress(this, m, 0, "Avvio…"),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
                true
            } catch (t: Throwable) {
                CrashLog.save(this, t); false
            }
            if (!ok) { stopSelf(); return START_NOT_STICKY }
            ModelDownloader.start(this, m) {
                try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Throwable) {}
                stopSelf()
            }
        } catch (t: Throwable) {
            CrashLog.save(this, t)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_MODEL = "model"
    }
}
