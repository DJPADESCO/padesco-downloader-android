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
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var ticker: Job? = null

    @Volatile
    private var label = "Démarrage..."

    @Volatile
    private var stopped = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            DownloadState.queue.value = emptyList()
            JobStore.saveQueue(this, emptyList())
            stopped = true
            Worker.cancelCurrent()
            return START_NOT_STICKY
        }
        val request = DownloadState.pending
        DownloadState.pending = null
        if (request != null) DownloadState.title = request.media.title
        if (request == null) {
            if (job?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }
        if (job?.isActive == true) return START_NOT_STICKY
        createChannels()
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification("Démarrage..."), type)
        acquireWakeLock()
        Voice.enabled = getSharedPreferences("padesco", MODE_PRIVATE).getBoolean("voice", true)
        Voice.say(this, "debut")
        begin(request)
        return START_NOT_STICKY
    }

    private fun begin(request: JobRequest) {
        DownloadState.title = request.media.title
        stopped = false
        JobStore.begin(this, request)
        DownloadState.flow.value = DownloadStatus("running", 0f, "Démarrage...")
        Meter.reset()
        label = "Démarrage..."
        ticker?.cancel()
        ticker = scope.launch { tick() }
        Trace.mark("--- Telechargement lance")
        job = scope.launch { work(request) }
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
            message = Errors.explain(applicationContext, e)
        }
        finish(outcome, message)
    }

    private fun publish(percent: Float, text: String) {
        label = text
        if (percent > 0f && Meter.total == 0L) Meter.percent = percent
    }

    private suspend fun tick() {
        var last = 0L
        var lastPercent = 0f
        var quiet = 0
        var speed = 0L
        while (true) {
            delay(1000)
            val received = Meter.received
            val percent = Meter.percent
            val moved = received != last || percent != lastPercent
            speed = if (received > last) received - last else if (moved) speed else 0L
            quiet = if (moved || !label.startsWith("Téléchargement")) 0 else quiet + 1
            last = received
            lastPercent = percent
            val shown = if (label == "Démarrage..." && (percent > 0f || received > 0L)) "Téléchargement" else label
            val status = DownloadStatus("running", percent, shown, received, Meter.total, speed, quiet, Meter.parts)
            DownloadState.flow.value = status
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, progress(status))
        }
    }

    private fun progress(status: DownloadStatus): Notification {
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, DownloadService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val text = describe(status)
        val builder = NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(DownloadState.title)
            .setContentText(text)
            .setContentIntent(openIntent("download"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, status.percent.toInt(), status.percent <= 0f)
            .addAction(0, "Arrêter", stop)
        if (status.parts.isNotEmpty()) {
            val view = RemoteViews(packageName, R.layout.notification_parts)
            view.setTextViewText(R.id.parts_title, DownloadState.title)
            view.setTextViewText(R.id.parts_text, text)
            listOf(R.id.part0, R.id.part1, R.id.part2, R.id.part3, R.id.part4, R.id.part5).forEachIndexed { index, id ->
                view.setProgressBar(id, 1000, ((status.parts.getOrElse(index) { 0f }) * 1000).toInt(), false)
            }
            builder.setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomBigContentView(view)
        }
        return builder.build()
    }

    private fun finish(outcome: String, message: String) {
        runBlocking { ticker?.cancelAndJoin() }
        Trace.mark("Fin : " + outcome + " " + message.take(80))
        Trace.dump(this)
        JobStore.end(this, outcome == "error")
        val percent = if (outcome == "done") 100f else DownloadState.flow.value.percent
        DownloadState.flow.value = DownloadStatus(outcome, percent, message)
        val next = if (outcome == "stopped") null else DownloadState.queue.value.firstOrNull()
        if (next != null) {
            DownloadState.queue.value = DownloadState.queue.value.drop(1)
            JobStore.saveQueue(this, DownloadState.queue.value)
            notifyResult(outcome == "done", message)
            begin(next)
            return
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        if (outcome != "stopped") {
            notifyResult(outcome == "done", message)
            Voice.say(this, if (outcome == "done") "fin" else "echec")
        }
        stopSelf()
    }

    private fun openIntent(target: String): PendingIntent =
        PendingIntent.getActivity(
            this,
            target.hashCode(),
            Intent(this, MainActivity::class.java)
                .putExtra("open", target)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("PDL")
            .setContentText(text)
            .setContentIntent(openIntent("download"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, 0, true)
            .build()

    private fun notifyResult(success: Boolean, message: String) {
        val text = if (success) DownloadState.title else "$message Appuie pour reprendre."
        val built = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (success) "Téléchargement terminé" else "Échec du téléchargement")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent(if (success) "library" else "download"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java).notify((System.currentTimeMillis() % 100000).toInt() + 10, built)
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Téléchargements", NotificationManager.IMPORTANCE_LOW)
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, "Téléchargement terminé", NotificationManager.IMPORTANCE_HIGH)
        )
    }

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
        private const val CHANNEL_PROGRESS = "progress"
        private const val CHANNEL_DONE = "done"
        private const val NOTIFICATION_ID = 1
    }
}
