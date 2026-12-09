package com.padesco.downloader

import android.content.Context
import org.json.JSONObject

object ShortsStats {
    private const val KEY = "shortsstats"
    private val sources = listOf("YouTube", "Dailymotion", "PeerTube")
    private val labels = listOf(
        "found" to "Récupérés",
        "shorts" to "Identifiés Shorts",
        "filtered" to "Filtrés",
        "valid" to "Validés",
        "invalid" to "Échecs de validation",
        "played" to "Lectures réussies",
        "failed" to "Lectures échouées"
    )
    private val waiting = HashMap<String, Long>()

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun read(context: Context): JSONObject = try {
        JSONObject(prefs(context).getString(KEY, "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    @Synchronized
    fun add(source: String, label: String, count: Int = 1) {
        if (source !in sources || count <= 0) return
        val key = "$source.$label"
        waiting[key] = (waiting[key] ?: 0L) + count
    }

    @Synchronized
    fun save(context: Context) {
        if (waiting.isEmpty()) return
        val data = read(context)
        waiting.forEach { (key, value) -> data.put(key, data.optLong(key) + value) }
        waiting.clear()
        prefs(context).edit().putString(KEY, data.toString()).apply()
    }

    @Synchronized
    fun report(context: Context): String {
        save(context)
        val data = read(context)
        return sources.joinToString("\n\n") { source ->
            source + "\n" + labels.joinToString("\n") { (key, label) -> label + " : " + data.optLong("$source.$key") }
        }
    }

    @Synchronized
    fun reset(context: Context) {
        waiting.clear()
        prefs(context).edit().remove(KEY).apply()
    }
}
