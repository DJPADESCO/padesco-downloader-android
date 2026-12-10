package com.padesco.downloader

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build

object Stopped {
    fun why(context: Context): String {
        if (Build.VERSION.SDK_INT < 30) return ""
        return try {
            val manager = context.getSystemService(ActivityManager::class.java)
            val last = manager.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() ?: return ""
            when (last.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> "Ton téléphone manquait de mémoire."
                ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "PDL a rencontré un problème."
                ApplicationExitInfo.REASON_USER_REQUESTED -> "PDL a été fermé."
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Le système a arrêté PDL."
                else -> ""
            }
        } catch (e: Exception) {
            ""
        }
    }
}
