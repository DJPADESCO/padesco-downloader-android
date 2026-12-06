package com.padesco.downloader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object WatchPrefs {
    var related by mutableStateOf(true)
        private set
    var autoPip by mutableStateOf(true)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val saved = prefs(context)
        related = saved.getBoolean("related_on", true)
        autoPip = saved.getBoolean("auto_pip", true)
    }

    fun setRelated(context: Context, value: Boolean) {
        related = value
        prefs(context).edit().putBoolean("related_on", value).apply()
    }

    fun setAutoPip(context: Context, value: Boolean) {
        autoPip = value
        prefs(context).edit().putBoolean("auto_pip", value).apply()
    }
}
