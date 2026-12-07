package app.dettami

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * Scarica il modello Whisper direttamente (senza il gestore download di sistema), in un servizio
 * in primo piano con notifica di avanzamento. Riprende da dove si era fermato e controlla lo SHA-256.
 */
class ModelDownloadService : Service() {

    data class Status(
        val modelId: String? = null,
        val running: Boolean = false,
        val done: Long = 0,
        val error: String? = null,
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val model = Models.byId(intent?.getStringExtra(EXTRA_MODEL) ?: return START_NOT_STICKY)
        if (status.running) return START_NOT_STICKY
        startInForeground(model, 0)
        status = Status(model.id, running = true)
        thread(name = "dettami-download") {
            val err = try { download(model); null } catch (e: Exception) {
                CrashLog.save(this, e)
                e.message ?: e.javaClass.simpleName
            }
            status = status.copy(running = false, error = err)
            stopForeground(STOP_FOREGROUND_REMOVE)
            if (err != null) notifyDone("Download non riuscito: apri Dettami e riprova")
            else notifyDone("Modello pronto")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun download(m: WhisperModel) {
        val target = Models.file(this, m)
        val part = File(target.parentFile, target.name + ".part")
        if (target.exists() && target.length() == m.sizeBytes) target.renameTo(part)

        var attempt = 0
        while (true) {
            try {
                fetch(m, part)
                break
            } catch (e: java.io.IOException) {
                // rete instabile: ritenta fino a 5 volte riprendendo dal punto raggiunto
                if (++attempt >= 5) throw e
                Thread.sleep(3000L * attempt)
            }
        }
        status = status.copy(done = part.length())
        updateNotification(m, 100, "Controllo integrità…")
        val hex = sha256(part)
        if (hex != m.sha256) {
            part.delete()
            throw IllegalStateException("file corrotto (impronta diversa)")
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) throw IllegalStateException("impossibile salvare il file")
        Models.markVerified(this, m, hex)
    }

    private fun fetch(m: WhisperModel, part: File) {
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
            if (code != HttpURLConnection.HTTP_OK && !append) {
                throw java.io.IOException("risposta del server $code")
            }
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
                            updateNotification(m, pct, "${done / 1_000_000} di ${m.sizeBytes / 1_000_000} MB")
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

    // ---------- notifiche ----------

    private fun channel(): String {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Download modello", NotificationManager.IMPORTANCE_LOW)
        )
        return CHANNEL
    }

    private fun build(m: WhisperModel, pct: Int, text: String): Notification =
        Notification.Builder(this, channel())
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle("Dettami: scarico il modello ${m.id}")
            .setContentText(text)
            .setProgress(100, pct, pct == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .build()

    private fun startInForeground(m: WhisperModel, pct: Int) {
        val n = build(m, pct, "Avvio…")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else startForeground(ID, n)
    }

    private fun updateNotification(m: WhisperModel, pct: Int, text: String) =
        getSystemService(NotificationManager::class.java).notify(ID, build(m, pct, text))

    private fun notifyDone(text: String) {
        getSystemService(NotificationManager::class.java).notify(
            ID + 1,
            Notification.Builder(this, channel())
                .setSmallIcon(R.drawable.ic_stat_mic)
                .setContentTitle("Dettami")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(openApp())
                .build()
        )
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        const val EXTRA_MODEL = "model"
        private const val CHANNEL = "download"
        private const val ID = 2
        @Volatile var status = Status()
    }
}
