package app.dettami

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * Servizio in primo piano di tipo "microfono", attivo solo mentre si registra.
 * È il modo previsto da Android per usare il microfono mentre si è dentro un'altra app.
 * Se il sistema non lo consente, la registrazione parte comunque in modo diretto.
 */
class RecordingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Registrazione in corso", NotificationManager.IMPORTANCE_LOW)
            )
            val n = Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_mic)
                .setContentTitle("Dettami")
                .setContentText("Sto ascoltando…")
                .setOngoing(true)
                .build()
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            micForeground = "SÌ"
        } catch (e: Exception) {
            // il sistema ha rifiutato il primo piano: si registra lo stesso, senza servizio
            CrashLog.save(this, e)
            micForeground = "NO (rifiutato: ${e.javaClass.simpleName})"
            stopSelf()
        }
        DictationEngine.onServiceReady()
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "registrazione"
        private const val ID = 3

        /** True se il servizio è stato avviato (beginRecording arriverà da lui). */
        /** Esito dell'ultimo tentativo di mettere il microfono in primo piano (per la diagnosi). */
        @Volatile var micForeground = "non provato"

        fun begin(context: Context): Boolean = try {
            micForeground = "avvio…"
            // startService (non startForegroundService): se poi Android rifiuta il primo piano,
            // il servizio si chiude senza che il sistema chiuda l'app.
            context.startService(Intent(context, RecordingService::class.java))
            true
        } catch (e: Exception) {
            micForeground = "NO (servizio non avviato: ${e.javaClass.simpleName})"
            false
        }

        fun end(context: Context) {
            try { context.stopService(Intent(context, RecordingService::class.java)) } catch (_: Exception) {}
        }
    }
}
