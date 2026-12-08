package com.padesco.downloader

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

object DownloadState {
    val returns = kotlinx.coroutines.flow.MutableStateFlow(0)

    val flow = MutableStateFlow(DownloadStatus())

    @Volatile
    var pending: JobRequest? = null

    @Volatile
    var title = "PDL"

    val open = MutableStateFlow<String?>(null)

    val shared = MutableStateFlow<String?>(null)

    val queue = MutableStateFlow<List<JobRequest>>(emptyList())
}

object JobStore {
    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private const val DONE = "jobdone"

    private const val QUEUE = "jobqueue"

    fun begin(context: Context, request: JobRequest) {
        val raw = toJson(request).toString()
        val preferences = prefs(context)
        val editor = preferences.edit()
            .putBoolean("running", true)
            .putString("last", raw)
        if (preferences.getString("last", null) != raw) editor.remove(DONE)
        editor.apply()
    }

    fun end(context: Context, keepDone: Boolean = false) {
        val editor = prefs(context).edit().putBoolean("running", false)
        if (!keepDone) editor.remove(DONE)
        editor.apply()
    }

    fun saveQueue(context: Context, queue: List<JobRequest>) {
        val array = JSONArray()
        queue.forEach { array.put(toJson(it)) }
        prefs(context).edit().putString(QUEUE, array.toString()).apply()
    }

    fun loadQueue(context: Context): List<JobRequest> {
        val raw = prefs(context).getString(QUEUE, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { fromJson(array.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun markDone(context: Context, url: String) {
        val preferences = prefs(context)
        val current = preferences.getStringSet(DONE, null) ?: emptySet<String>()
        preferences.edit().putStringSet(DONE, current + url).commit()
    }

    fun doneUrls(context: Context): Set<String> =
        prefs(context).getStringSet(DONE, null)?.toSet() ?: emptySet()

    fun wasInterrupted(context: Context): Boolean = prefs(context).getBoolean("running", false)

    fun last(context: Context): JobRequest? {
        val raw = prefs(context).getString("last", null) ?: return null
        return try {
            fromJson(JSONObject(raw))
        } catch (e: Exception) {
            null
        }
    }

    private fun toJson(request: JobRequest): JSONObject {
        val media = request.media
        return JSONObject()
            .put("url", request.url)
            .put("kind", request.choice.kind)
            .put("quality", request.choice.quality ?: 0)
            .put("format", request.choice.format)
            .put("bitrate", request.choice.bitrate)
            .put("urls", request.urls?.let { JSONArray(it) } ?: JSONObject.NULL)
            .put("type", media.type)
            .put("title", media.title)
            .put("thumbnail", media.thumbnail ?: "")
            .put("mime", media.mime)
    }

    private fun fromJson(json: JSONObject): JobRequest {
        val urls = json.optJSONArray("urls")?.let { array ->
            (0 until array.length()).map { array.getString(it) }
        }
        val media = Media(
            type = json.getString("type"),
            title = json.getString("title"),
            thumbnail = json.optString("thumbnail").ifEmpty { null },
            mime = json.optString("mime")
        )
        val choice = Choice(
            kind = json.getString("kind"),
            quality = json.optInt("quality", 0).takeIf { it > 0 },
            format = json.getString("format"),
            bitrate = json.getString("bitrate")
        )
        return JobRequest(json.getString("url"), media, choice, urls)
    }
}
