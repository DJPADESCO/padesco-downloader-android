package com.padesco.downloader

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

// Jeux de PDL Kids : bibliothèque TOTALEMENT SÉPARÉE des Jeux de l'application principale (GameStore).
// Uniquement des jeux adaptés aux enfants, fournis dans l'application (assets/kidsgames/<id>/), sans réseau.
// Ils respectent le contrôle parental : l'âge choisi par le parent et un interrupteur par jeu.
class KidsGame(val id: String, val title: String, val emoji: String, val color: Color, val age: Int, val note: String)

object KidsGames {
    // age = tranche minimale (0 = 3-6 ans, 1 = 7-10 ans, 2 = 11-14 ans), comme pour les autres contenus Kids.
    val all = listOf(
        KidsGame("memory", "Memory des animaux", "🐶", Color(0xFF7B61FF), 0, "Retrouve les paires d'animaux."),
        KidsGame("coloriage", "Coloriage", "🎨", Color(0xFF38C172), 0, "Dessine avec plein de couleurs."),
        KidsGame("calcul", "Calcul malin", "🔢", Color(0xFFF76808), 1, "Additions et soustractions.")
    )

    var off by mutableStateOf<Set<String>>(emptySet())

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context) {
        off = (prefs(context).getString("kidsgamesoff", "") ?: "").split("|").filter { id -> all.any { it.id == id } }.toSet()
    }

    // Jeux montrés à l'enfant : adaptés à son âge et non désactivés par un parent.
    fun visible(): List<KidsGame> = all.filter { it.id !in off && it.age <= Kids.age }

    fun toggle(context: Context, id: String) {
        off = if (id in off) off - id else off + id
        prefs(context).edit().putString("kidsgamesoff", off.joinToString("|")).apply()
    }

    fun address(id: String): String = "file:///android_asset/kidsgames/$id/"
}
