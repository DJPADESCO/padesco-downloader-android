package com.padesco.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastNotify = 0L

    @Volatile
    private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopped = true
            Worker.cancelCurrent()
            return START_NOT_STICKY
        }
        val request = DownloadState.pending
        DownloadState.pending = null
        if (request == null) {
            if (job?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }
        if (job?.isActive == true) return START_NOT_STICKY
        createChannels()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification("Démarrage...", 0f, true), type)
        stopped = false
        JobStore.begin(this, request)
        DownloadState.flow.value = DownloadStatus("running", 0f, "Démarrage...")
        acquireWakeLock()
        job = scope.launch { work(request) }
        return START_NOT_STICKY
    }

    private fun work(request: JobRequest) {
        var outcome = "error"
        var message: String
        try {
            message = Worker.perform(applicationContext, request, { stopped }, { percent, label -> publish(percent, label) })
            outcome = "done"
        } catch (e: CancellationException) {
            outcome = "stopped"
            message = "Téléchargement arrêté."
        } catch (e: Exception) {
            message = explain(e)
        }
        finish(outcome, message)
    }

    private fun explain(error: Exception): String {
        val detail = (error.message ?: "").lineSequence().firstOrNull { it.isNotBlank() }?.take(140) ?: ""
        return if (detail.isEmpty()) "Le téléchargement a échoué." else "Le téléchargement a échoué : $detail"
    }

    private fun publish(percent: Float, label: String) {
        DownloadState.flow.value = DownloadStatus("running", percent, label)
        val now = System.currentTimeMillis()
        if (now - lastNotify > 800) {
            lastNotify = now
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(label, percent, false))
        }
    }

    private fun finish(outcome: String, message: String) {
        JobStore.end(this)
        val percent = if (outcome == "done") 100f else DownloadState.flow.value.percent
        DownloadState.flow.value = DownloadStatus(outcome, percent, message)
        wakeLock?.let { if (it.isHeld) it.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (outcome != "stopped") notifyResult(outcome == "done", message)
        stopSelf()
    }

    private fun openIntent(): PendingIntent =
        PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(text: String, percent: Float, indeterminate: Boolean): Notification {
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, DownloadService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("PADESCO Downloader")
            .setContentText(text)
            .setContentIntent(openIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent.toInt(), indeterminate)
            .addAction(0, "Arrêter", stop)
            .build()
    }

    private fun notifyResult(success: Boolean, message: String) {
        val text = if (success) message else "$message Appuie pour reprendre."
        val built = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (success) "Téléchargement terminé" else "Échec du téléchargement")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent())
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify(RESULT_ID, built)
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Téléchargements", NotificationManager.IMPORTANCE_LOW)
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Alertes", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    private fun acquireWakeLock() {
        val power = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "padesco:download").apply {
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.padesco.downloader.STOP"
        private const val CHANNEL_PROGRESS = "progress"
        private const val CHANNEL_ALERTS = "alerts"
        private const val NOTIFICATION_ID = 1
        private const val RESULT_ID = 2
    }
}
