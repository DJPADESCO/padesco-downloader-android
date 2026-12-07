package com.padesco.downloader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

class KidsGame(val id: String, val title: String, val emoji: String, val color: Color, val age: Int, val note: String)

object KidsGames {
    val all: List<KidsGame> = emptyList()

    var off by mutableStateOf<Set<String>>(emptySet())

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context) {
        off = (prefs(context).getString("kidsgamesoff", "") ?: "").split("|").filter { id -> all.any { it.id == id } }.toSet()
    }

    fun visible(): List<KidsGame> = all.filter { it.id !in off && it.age <= Kids.age }

    fun toggle(context: Context, id: String) {
        off = if (id in off) off - id else off + id
        prefs(context).edit().putString("kidsgamesoff", off.joinToString("|")).apply()
    }

    fun address(id: String): String = "file:///android_asset/kidsgames/$id/"
}
