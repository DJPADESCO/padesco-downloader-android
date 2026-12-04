package com.padesco.downloader

import android.app.ActivityManager
import android.content.Context

data class Tier(val name: String, val height: Int)

object Device {
    fun tier(context: Context): Tier {
        val manager = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        manager?.getMemoryInfo(info)
        val giga = info.totalMem / 1073741824.0
        val screen = context.resources.displayMetrics.let { minOf(it.widthPixels, it.heightPixels) }
        val base = when {
            manager?.isLowRamDevice == true || giga < 3.5 -> Tier("entrée de gamme", 480)
            giga < 6.5 -> Tier("milieu de gamme", 720)
            else -> Tier("haut de gamme", 1080)
        }
        return if (screen in 1 until 700) base.copy(height = minOf(base.height, 720)) else base
    }
}
