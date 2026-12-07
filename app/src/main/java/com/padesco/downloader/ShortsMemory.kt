package com.padesco.downloader

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ShortsMemory {
    private const val SEEN = "shortsseen"
    private const val TASTE = "shortstaste"
    private const val MAX_SEEN = 400
    private const val MAX_TASTE = 120

    private val stop = setOf(
        "avec", "dans", "pour", "plus", "tout", "tous", "cette", "comme", "mais", "sans", "very", "with", "from", "that",
        "this", "have", "what", "your", "short", "shorts", "video", "vidéo", "videos", "vidéos", "officiel", "official",
        "part", "live", "full", "best", "les", "des", "une", "est", "pas", "sur", "que", "qui"
    )

    private var seenCache: LinkedHashSet<String>? = null

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun seenSet(context: Context): LinkedHashSet<String> {
        seenCache?.let { return it }
        val out = LinkedHashSet<String>()
        try {
            val array = JSONArray(prefs(context).getString(SEEN, "[]"))
            for (index in 0 until array.length()) out.add(array.getString(index))
        } catch (e: Exception) {
        }
        seenCache = out
        return out
    }

    private fun taste(context: Context): LinkedHashMap<String, Double> {
        val out = LinkedHashMap<String, Double>()
        try {
            val data = JSONObject(prefs(context).getString(TASTE, "{}"))
            data.keys().forEach { key -> out[key] = data.optDouble(key, 0.0) }
        } catch (e: Exception) {
        }
        return out
    }

    private fun words(title: String): List<String> =
        title.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 4 && it !in stop && !it.all { c -> c.isDigit() } }
            .distinct()
            .take(8)

    private fun creator(hit: Hit): String? =
        hit.note.split(" · ").drop(2).joinToString(" · ").trim().lowercase().takeIf { it.length >= 2 }

    @Synchronized
    fun hasSeen(context: Context, url: String): Boolean = seenSet(context).contains(url)

    @Synchronized
    fun markSeen(context: Context, hit: Hit) {
        if (Kids.active(context)) return
        val set = seenSet(context)
        set.remove(hit.url)
        set.add(hit.url)
        while (set.size > MAX_SEEN) set.remove(set.iterator().next())
        val array = JSONArray()
        set.forEach { array.put(it) }
        prefs(context).edit().putString(SEEN, array.toString()).apply()
    }

    @Synchronized
    fun record(context: Context, hit: Hit, points: Double) {
        if (Kids.active(context)) return
        val map = taste(context)
        words(hit.title).forEach { word ->
            map["w:$word"] = (map["w:$word"] ?: 0.0) + points
        }
        creator(hit)?.let { name ->
            map["c:$name"] = (map["c:$name"] ?: 0.0) + points * 1.5
        }
        map.entries.removeAll { Math.abs(it.value) < 0.01 }
        if (map.size > MAX_TASTE) {
            val keep = map.entries.sortedByDescending { Math.abs(it.value) }.take(MAX_TASTE).map { it.key }.toSet()
            map.keys.retainAll(keep)
        }
        val data = JSONObject()
        map.forEach { (key, value) -> data.put(key, value) }
        prefs(context).edit().putString(TASTE, data.toString()).apply()
        if (points >= 2.0) Taste.add(context, hit.title)
    }

    @Synchronized
    fun queries(context: Context, count: Int): List<String> {
        if (Kids.active(context)) return emptyList()
        val map = taste(context).filter { it.value > 0.0 }
        if (map.isEmpty()) return emptyList()
        val creators = map.filterKeys { it.startsWith("c:") }.entries.sortedByDescending { it.value }.take(3).map { it.key.removePrefix("c:") }
        val terms = map.filterKeys { it.startsWith("w:") }.entries.sortedByDescending { it.value }.take(5).map { it.key.removePrefix("w:") }
        return (creators + terms).shuffled().take(count)
    }

    @Synchronized
    fun clear(context: Context) {
        seenCache = null
        prefs(context).edit().remove(SEEN).remove(TASTE).apply()
    }
}
