package com.padesco.downloader

import android.content.Context
import java.io.File
import java.util.Locale

object Trace {
    private val lines = java.util.Collections.synchronizedList(ArrayList<String>())

    @Volatile
    private var origin = System.currentTimeMillis()

    fun reset(title: String) {
        lines.clear()
        origin = System.currentTimeMillis()
        lines.add("Journal PDL : $title")
    }

    fun mark(text: String) {
        val seconds = (System.currentTimeMillis() - origin) / 1000.0
        lines.add(String.format(Locale.US, "%7.1f s  %s", seconds, text))
    }

    fun dump(context: Context) {
        try {
            if (lines.size < 2) return
            val file = File(context.cacheDir, "pdl-journal.txt")
            file.writeText(synchronized(lines) { lines.joinToString("\n") })
            Saver.save(context, file, "Documents", "pdl-journal.txt")
        } catch (e: Exception) {
        }
    }
}
