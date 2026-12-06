package com.padesco.downloader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object UpdateAlert {
    private const val NAME = "pdl-update-alert"
    const val CHANNEL = "updates"
    const val NEWS = "news"

    fun schedule(context: Context, on: Boolean) {
        val manager = WorkManager.getInstance(context.applicationContext)
        if (!on) {
            manager.cancelUniqueWork(NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private fun alert(id: Int, channel: String, name: String, title: String, text: String) {
        val context = applicationContext
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(channel, name, NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        manager.notify(id, notification)
    }

    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return Result.success()
        if (BuildConfig.SELF_UPDATE && prefs.getBoolean("updatealerts", true)) {
            val found = try {
                withContext(Dispatchers.IO) { Updater.check(context) }
            } catch (e: Exception) {
                null
            }
            if (found != null && prefs.getString("alerted", "") != found.version) {
                alert(7, UpdateAlert.CHANNEL, "Nouvelle version", "PDL " + found.version + " est disponible", "Ouvre PDL pour mettre à jour.")
                prefs.edit().putString("alerted", found.version).apply()
            }
        }
        if (prefs.getBoolean("newsalerts", true)) {
            val latest = try {
                withContext(Dispatchers.IO) { Status.fetch() }?.let { Status.parse(it) }?.news?.lastOrNull()
            } catch (e: Exception) {
                null
            }
            val now = System.currentTimeMillis()
            if (latest != null && prefs.getString("newsseen", "") != latest.id && now - prefs.getLong("newsat", 0L) > 20L * 3600L * 1000L) {
                alert(8, UpdateAlert.NEWS, "Nouveautés", latest.title, latest.text)
                prefs.edit().putString("newsseen", latest.id).putLong("newsat", now).apply()
            }
        }
        return Result.success()
    }
}
