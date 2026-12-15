package com.padesco.downloader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class PlayList(val id: String, val name: String, val hits: List<Hit>)

object Lists {
    var all by mutableStateOf<List<PlayList>>(emptyList())
    var pickFor by mutableStateOf<Hit?>(null)
    var openId by mutableStateOf<String?>(null)
    private var loaded = false

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        all = try {
            val array = JSONArray(prefs(context).getString("playlists", "[]"))
            (0 until array.length()).map {
                val item = array.getJSONObject(it)
                PlayList(item.getString("id"), item.getString("name"), HitJson.decode(item.getJSONArray("hits")))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun save(context: Context) {
        val array = JSONArray()
        all.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name).put("hits", HitJson.encode(it.hits))) }
        prefs(context).edit().putString("playlists", array.toString()).apply()
    }

    fun find(id: String?): PlayList? = all.firstOrNull { it.id == id }

    fun create(context: Context, name: String, hit: Hit?): PlayList {
        load(context)
        val clean = name.trim().take(60).ifEmpty { "Ma liste" }
        val made = PlayList(UUID.randomUUID().toString(), clean, if (hit != null) listOf(hit) else emptyList())
        all = listOf(made) + all
        save(context)
        return made
    }

    fun add(context: Context, id: String, hit: Hit): Boolean {
        load(context)
        val target = find(id) ?: return false
        if (target.hits.any { it.url == hit.url }) return false
        all = all.map { if (it.id == id) it.copy(hits = it.hits + hit) else it }
        save(context)
        return true
    }

    fun removeHit(context: Context, id: String, url: String) {
        all = all.map { if (it.id == id) it.copy(hits = it.hits.filter { hit -> hit.url != url }) else it }
        save(context)
    }

    fun rename(context: Context, id: String, name: String) {
        val clean = name.trim().take(60)
        if (clean.isEmpty()) return
        all = all.map { if (it.id == id) it.copy(name = clean) else it }
        save(context)
    }

    fun delete(context: Context, id: String) {
        all = all.filter { it.id != id }
        if (Listing.current == id) Listing.stop()
        save(context)
    }

    fun downloadAll(list: PlayList) {
        val todo = list.hits.filter { !(it.watch || it.source in Status.info.watchOnly) }
        if (todo.isEmpty()) {
            Quiet.say("Aucun titre de cette liste ne peut être téléchargé.")
            return
        }
        Quiet.say(todo.size.toString() + " analyses lancées · choisis ensuite le format")
        todo.forEach { Quiet.analyze(it.url, it.title) }
    }
}

object Listing {
    var current by mutableStateOf<String?>(null)
    var shuffle by mutableStateOf(false)
    var repeat by mutableStateOf("off")
    private val played = HashSet<String>()

    fun start(list: PlayList, first: Hit, shuffled: Boolean) {
        current = list.id
        shuffle = shuffled
        played.clear()
        played.add(first.url)
    }

    fun stop() {
        current = null
        played.clear()
    }

    fun next(after: Hit?): Hit? {
        val list = Lists.find(current)
        if (list == null) {
            current = null
            return null
        }
        if (list.hits.isEmpty()) return null
        if (after != null) played.add(after.url)
        if (shuffle) {
            val left = list.hits.filter { it.url !in played }
            if (left.isNotEmpty()) return left.random()
            if (repeat == "off") return null
            played.clear()
            if (after != null) played.add(after.url)
            return list.hits.filter { it.url != after?.url }.randomOrNull() ?: list.hits.first()
        }
        val index = list.hits.indexOfFirst { it.url == after?.url }
        val following = index + 1
        return when {
            following < list.hits.size -> list.hits[following]
            repeat != "off" -> list.hits.first()
            else -> null
        }
    }

    fun previous(before: Hit?): Hit? {
        val list = Lists.find(current) ?: return null
        val index = list.hits.indexOfFirst { it.url == before?.url }
        return if (index > 0) list.hits[index - 1] else null
    }
}
