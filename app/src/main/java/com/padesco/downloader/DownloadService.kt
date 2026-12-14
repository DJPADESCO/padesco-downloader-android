package com.padesco.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var watcher: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            DownloadHub.stopAll()
            if (watcher?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }
        val legacy = DownloadState.pending
        DownloadState.pending = null
        if (legacy != null) DownloadHub.submit(this, legacy, false)
        ensureChannels(this)
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, waiting(), type)
        if (wakeLock == null) acquireWakeLock()
        if (watcher?.isActive != true) {
            watcher = scope.launch {
                DownloadHub.items.collect { list -> change(list) }
            }
        }
        return START_NOT_STICKY
    }

    private fun change(list: List<DlItem>) {
        val active = list.filter { it.state == "running" || it.state == "queued" }
        if (active.isEmpty()) {
            wakeLock?.let { if (it.isHeld) it.release() }
            wakeLock = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
            watcher?.cancel()
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, progress(active))
    }

    private fun progress(active: List<DlItem>): Notification {
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, DownloadService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val running = active.filter { it.state == "running" }
        val queued = active.size - running.size
        val first = running.firstOrNull()
        val title = if (active.size == 1) active[0].request.media.title else "PDL · ${active.size} téléchargements"
        val text = if (active.size == 1) {
            if (first != null) describe(first.status()) else "En attente"
        } else {
            "${running.size} en cours" + (if (queued > 0) " · $queued en attente" else "")
        }
        val percent = if (running.isEmpty()) 0 else (running.sumOf { it.percent.toDouble() } / running.size).toInt()
        val unknown = running.isEmpty() || (active.size == 1 && (first?.percent ?: 0f) <= 0f)
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent(this, "download"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, unknown)
            .addAction(0, "Tout arrêter", stop)
            .build()
    }

    private fun waiting(): Notification =
        NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("PDL")
            .setContentText("Démarrage...")
            .setContentIntent(openIntent(this, "download"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, 0, true)
            .build()

    private fun acquireWakeLock() {
        val power = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "padesco:download").apply {
            acquire(24 * 60 * 60 * 1000L)
        }
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.padesco.downloader.STOP"
        const val CHANNEL_PROGRESS = "progress"
        const val CHANNEL_DONE = "done"
        const val NOTIFICATION_ID = 1

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, "Téléchargements", NotificationManager.IMPORTANCE_LOW)
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_DONE, "Téléchargement terminé", NotificationManager.IMPORTANCE_HIGH)
            )
        }

        fun openIntent(context: Context, target: String): PendingIntent =
            PendingIntent.getActivity(
                context,
                target.hashCode(),
                Intent(context, MainActivity::class.java)
                    .putExtra("open", target)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
    }
}
