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
    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)
        if (!BuildConfig.SELF_UPDATE || !prefs.getBoolean("updatealerts", true)) return Result.success()
        val found = try {
            withContext(Dispatchers.IO) { Updater.check(context) }
        } catch (e: Exception) {
            return Result.success()
        } ?: return Result.success()
        if (prefs.getString("alerted", "") == found.version) return Result.success()
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return Result.success()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(UpdateAlert.CHANNEL, "Nouvelle version", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            context,
            7,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, UpdateAlert.CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("PDL " + found.version + " est disponible")
            .setContentText("Ouvre PDL pour mettre à jour.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        manager.notify(7, notification)
        prefs.edit().putString("alerted", found.version).apply()
        return Result.success()
    }
}
