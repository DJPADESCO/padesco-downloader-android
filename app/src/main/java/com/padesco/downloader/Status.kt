package com.padesco.downloader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class News(val id: String, val title: String, val text: String)

data class Info(
    val blocked: List<String>,
    val recommended: String,
    val watchOnly: List<String>,
    val news: List<News>,
    val disabledSources: List<String> = emptyList()
)

object Safe {
    var on by mutableStateOf(false)
}

object Status {
    private const val ADDRESS = "https://raw.githubusercontent.com/DJPADESCO/padesco-downloader-android/main/status.json"

    var info by mutableStateOf(Info(emptyList(), "", emptyList(), emptyList()))

    fun parse(text: String): Info {
        val json = JSONObject(text)
        fun list(name: String): List<String> {
            val array = json.optJSONArray(name) ?: return emptyList()
            return (0 until array.length()).map { array.getString(it) }
        }
        val array = json.optJSONArray("news")
        val news = try {
            if (array == null) emptyList() else (0 until minOf(array.length(), 10)).map {
                val item = array.getJSONObject(it)
                News(item.getString("id"), item.getString("title"), item.optString("text"))
            }
        } catch (e: Exception) {
            emptyList()
        }
        val disabled = try {
            val sources = json.optJSONArray("disabledSources")
            if (sources == null) emptyList() else (0 until sources.length()).map { sources.optString(it).trim().lowercase() }.filter { it.isNotEmpty() }.take(50)
        } catch (e: Exception) {
            emptyList()
        }
        return Info(list("blocked"), json.optString("recommended"), list("watchOnly"), news, disabled)
    }

    fun fetch(): String? {
        val connection = URL(ADDRESS).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "PDL/" + BuildConfig.VERSION_NAME)
        return try {
            if (connection.responseCode != 200) null else connection.inputStream.bufferedReader().use { it.readText() }.takeIf { it.length <= 65536 }
        } finally {
            connection.disconnect()
        }
    }

    fun load(context: Context) {
        try {
            info = parse(context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getString("status", "{}") ?: "{}")
        } catch (e: Exception) {
        }
    }

    suspend fun refresh(context: Context) {
        try {
            val text = withContext(Dispatchers.IO) { fetch() } ?: return
            val parsed = parse(text)
            context.getSharedPreferences("padesco", Context.MODE_PRIVATE).edit().putString("status", text).apply()
            info = parsed
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
    }
}
