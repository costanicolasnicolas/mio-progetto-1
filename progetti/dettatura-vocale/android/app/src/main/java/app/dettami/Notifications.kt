package app.dettami

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Notifica fissa con il pulsante "Registra": riserva per le app dove il pallino non compare. */
object Notifications {
    private const val CHANNEL = "dettatura"
    private const val ID = 1
    const val ACTION_TOGGLE = "app.dettami.TOGGLE"

    fun update(context: Context, state: DictationEngine.State) {
        try { updateUnsafe(context, state) } catch (t: Throwable) { CrashLog.save(context, t) }
    }

    private fun updateUnsafe(context: Context, state: DictationEngine.State) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!Prefs(context).persistentNotification) { nm.cancel(ID); return }
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Dettatura", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Pulsante Registra sempre a portata di mano"
                setShowBadge(false)
            }
        )
        val toggle = PendingIntent.getBroadcast(
            context, 0, Intent(context, ToggleReceiver::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val (text, action) = when (state) {
            DictationEngine.State.IDLE -> "Pronto. Tocca Registra, poi scrivi nel campo." to "Registra"
            DictationEngine.State.RECORDING -> "Sto registrando…" to "Ferma"
            DictationEngine.State.TRANSCRIBING -> "Sto trascrivendo…" to "Attendi"
        }
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle("Dettami")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(null, action, toggle).build())
            .build()
        nm.notify(ID, n)
    }

    fun cancel(context: Context) =
        context.getSystemService(NotificationManager::class.java).cancel(ID)
}

class ToggleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Notifications.ACTION_TOGGLE) return
        val svc = DettamiAccessibilityService.instance
        if (svc != null) svc.toggleDictation()
        else {
            // senza accessibilità: si registra e il testo va negli appunti
            DictationEngine.toggle(context) { outcome ->
                if (outcome is DictationEngine.Outcome.Text) {
                    TextInserter.copyToClipboard(context, outcome.text)
                    android.widget.Toast.makeText(context, "Testo copiato negli appunti", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
