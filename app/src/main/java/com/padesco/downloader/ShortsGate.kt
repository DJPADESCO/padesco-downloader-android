package com.padesco.downloader

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

object ShortsGate {
    private const val BAD = "shortsbad"
    private const val HEALTH = "shortshealth"
    private const val BAN_MS = 7L * 24L * 3600L * 1000L
    private const val MAX_BAD = 300
    private const val WINDOW = 20
    private const val MIN_SAMPLES = 5
    private const val LIMIT = 0.4
    private const val TIMEOUT_MS = 8000L

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun readBad(context: Context): LinkedHashMap<String, Long> {
        val out = LinkedHashMap<String, Long>()
        val now = System.currentTimeMillis()
        try {
            val data = JSONObject(prefs(context).getString(BAD, "{}"))
            data.keys().forEach { key ->
                val time = data.optLong(key, 0L)
                if (now - time < BAN_MS) out[key] = time
            }
        } catch (e: Exception) {
        }
        return out
    }

    @Synchronized
    fun isBad(context: Context, url: String): Boolean = readBad(context).containsKey(url)

    @Synchronized
    fun ban(context: Context, url: String) {
        val map = readBad(context)
        map.remove(url)
        map[url] = System.currentTimeMillis()
        while (map.size > MAX_BAD) map.remove(map.keys.iterator().next())
        val data = JSONObject()
        map.forEach { (key, value) -> data.put(key, value) }
        prefs(context).edit().putString(BAD, data.toString()).apply()
    }

    @Synchronized
    fun record(context: Context, source: String, good: Boolean) {
        if (source.isEmpty()) return
        try {
            val data = JSONObject(prefs(context).getString(HEALTH, "{}"))
            val next = (data.optString(source, "") + if (good) "1" else "0").takeLast(WINDOW)
            data.put(source, next)
            prefs(context).edit().putString(HEALTH, data.toString()).apply()
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun rate(context: Context, source: String): Double = try {
        val text = JSONObject(prefs(context).getString(HEALTH, "{}")).optString(source, "")
        if (text.length < MIN_SAMPLES) 1.0 else text.count { it == '1' }.toDouble() / text.length
    } catch (e: Exception) {
        1.0
    }

    fun weak(context: Context, names: List<String>): List<String> = names.filter { rate(context, it) < LIMIT }

    fun fail(context: Context, hit: Hit) {
        ban(context, hit.url)
        record(context, hit.source, false)
        ShortsStats.add(hit.source, "failed")
        ShortsStats.save(context)
    }

    suspend fun validate(context: Context, hit: Hit): Boolean {
        if (isBad(context, hit.url)) {
            ShortsStats.add(hit.source, "filtered")
            return false
        }
        if (!Errors.online(context)) return true
        var definitive = false
        val good = withTimeoutOrNull(TIMEOUT_MS) {
            try {
                val address = ShortsFeed.resolve(context, hit)
                if (address == null) {
                    definitive = true
                    false
                } else {
                    withContext(Dispatchers.IO) { Sources.probe(address.video) }
                    true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SourceException) {
                definitive = e.kind == "missing"
                false
            } catch (e: Exception) {
                false
            } catch (e: LinkageError) {
                false
            }
        } ?: false
        record(context, hit.source, good)
        ShortsStats.add(hit.source, if (good) "valid" else "invalid")
        ShortsStats.save(context)
        if (!good && definitive) ban(context, hit.url)
        return good
    }
}
