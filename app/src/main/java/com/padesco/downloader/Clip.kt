package com.padesco.downloader

import android.content.ClipboardManager
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

object ClipState {
    val link = MutableStateFlow<String?>(null)

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun check(context: Context) {
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return
        if (!manager.hasPrimaryClip()) return
        val clip = manager.primaryClip ?: return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim() ?: return
        if (!text.startsWith("http://") && !text.startsWith("https://")) return
        if (text.any { it.isWhitespace() }) return
        if (text == prefs(context).getString("clip_handled", null)) return
        link.value = text
    }

    fun handle(context: Context, text: String) {
        prefs(context).edit().putString("clip_handled", text).apply()
        link.value = null
    }
}
