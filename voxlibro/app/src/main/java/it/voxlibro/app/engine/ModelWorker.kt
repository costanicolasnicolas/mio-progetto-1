package it.voxlibro.app.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import it.voxlibro.app.App
import it.voxlibro.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Installa un modello anche se l'app passa in secondo piano; un'interruzione riprende da dove era arrivata. */
class ModelWorker(context: Context, p: WorkerParameters) : CoroutineWorker(context, p) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("models", "Modelli vocali", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(applicationContext, "models").setSmallIcon(R.drawable.ic_stat).setContentTitle("Installazione voci").setProgress(0, 0, true).setOngoing(true).build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(44, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(44, n)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching { setForeground(getForegroundInfo()) }
        val m = Catalog.models.firstOrNull { it.id == inputData.getString("id") } ?: return@withContext Result.failure()
        if ((applicationContext as App).models.install(m) { isStopped }) Result.success() else Result.failure()
    }

    companion object {
        fun start(c: Context, m: ModelPack) { WorkManager.getInstance(c).enqueueUniqueWork("model-${m.id}", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ModelWorker>().setInputData(workDataOf("id" to m.id)).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()) }
        fun cancel(c: Context, m: ModelPack) { WorkManager.getInstance(c).cancelUniqueWork("model-${m.id}") }
    }
}
