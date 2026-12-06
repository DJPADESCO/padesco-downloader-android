package com.padesco.downloader

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object TextSize {
    var mode by mutableStateOf("normal")
}

object Faves {
    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context): List<Hit> = try {
        val array = JSONArray(prefs(context).getString("faves", "[]"))
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            Hit(
                item.getString("title"),
                item.getString("url"),
                item.optString("note"),
                item.optString("image").ifEmpty { null },
                item.optString("embed"),
                item.optBoolean("audio"),
                item.optString("source"),
                item.optLong("views", -1),
                item.optString("date"),
                item.optBoolean("watch")
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    fun toggle(context: Context, hit: Hit): List<Hit> {
        val current = load(context)
        val next = if (current.any { it.url == hit.url }) current.filter { it.url != hit.url } else listOf(hit) + current
        val array = JSONArray()
        next.forEach { item ->
            array.put(
                JSONObject()
                    .put("title", item.title)
                    .put("url", item.url)
                    .put("note", item.note)
                    .put("image", item.image ?: "")
                    .put("embed", item.embed)
                    .put("audio", item.audio)
                    .put("source", item.source)
                    .put("views", item.views)
                    .put("date", item.date)
                    .put("watch", item.watch)
            )
        }
        prefs(context).edit().putString("faves", array.toString()).apply()
        return next
    }
}

fun formatViews(count: Long): String = when {
    count >= 1_000_000_000L -> "%.1f Md".format(count / 1e9)
    count >= 1_000_000L -> "%.1f M".format(count / 1e6)
    count >= 1_000L -> "%.1f k".format(count / 1e3)
    else -> count.toString()
}

fun hitStats(hit: Hit): String = listOfNotNull(
    hit.views.takeIf { it >= 0 }?.let { formatViews(it) + " vues" },
    hit.date.takeIf { it.isNotEmpty() }
).joinToString(" · ")

fun frAgo(text: String?): String {
    if (text.isNullOrEmpty()) return ""
    val found = Regex("""(\d+)\s+(second|minute|hour|day|week|month|year)s?\s+ago""").find(text) ?: return text
    val count = found.groupValues[1].toInt()
    val unit = when (found.groupValues[2]) {
        "second" -> "s"
        "minute" -> "min"
        "hour" -> "h"
        "day" -> if (count > 1) "jours" else "jour"
        "week" -> if (count > 1) "semaines" else "semaine"
        "month" -> "mois"
        else -> if (count > 1) "ans" else "an"
    }
    return "il y a $count $unit"
}

fun agoSince(seconds: Long): String {
    val days = (System.currentTimeMillis() / 1000 - seconds) / 86400
    return when {
        days < 1 -> "aujourd'hui"
        days < 30 -> "il y a $days jours"
        days < 365 -> "il y a ${days / 30} mois"
        else -> "il y a ${days / 365} " + (if (days / 365 > 1) "ans" else "an")
    }
}

fun agoIso(text: String): String = try {
    agoSince(java.time.Instant.parse(text).epochSecond)
} catch (e: Exception) {
    text.take(4)
}

object Discover {
    var rows by mutableStateOf<List<Pair<String, List<Hit>>>>(emptyList())
    private var started = false

    private val pools = listOf(
        "Films" to listOf("film complet en français", "film d'action complet vf", "film africain complet", "film complet comédie"),
        "Séries et dramas" to listOf("série complète en français", "drama coréen vostfr", "drama chinois complet"),
        "Animés" to listOf("animé épisode complet vf", "anime episode complet vostfr", "dessin animé complet"),
        "Nostalgie" to listOf("Charlie Chaplin film complet", "film classique noir et blanc complet", "vieux film western complet", "dessin animé rétro complet"),
        "Chansons" to listOf("clip officiel musique africaine", "afrobeats clip officiel", "musique togolaise clip"),
        "Humour" to listOf("sketch humour africain", "comédie africaine sketch")
    )

    suspend fun load() {
        if (started || Safe.on) return
        started = true
        val results = arrayOfNulls<List<Hit>>(pools.size)
        try {
            coroutineScope {
                pools.forEachIndexed { index, pool ->
                    launch {
                        val hits = withContext(Dispatchers.IO) {
                            try {
                                Tube.search("YouTube", pool.second.random()).take(12)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList()
                            } catch (e: LinkageError) {
                                emptyList()
                            }
                        }
                        results[index] = if (pool.first in listOf("Films", "Séries et dramas", "Animés")) hits.map { it.copy(watch = true) } else hits
                        rows = pools.indices.mapNotNull { i -> results[i]?.takeIf { it.isNotEmpty() }?.let { pools[i].first to it } }
                    }
                }
            }
        } finally {
            if (rows.isEmpty()) started = false
        }
    }
}

@Composable
private fun Shelf(title: String, hits: List<Hit>, model: AppModel) {
    Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(hits) { hit ->
            Column(
                Modifier.width(150.dp).clickable {
                    model.hit = hit
                    model.screen = "sample"
                },
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Thumbnail(hit.image, Modifier.fillMaxWidth().height(92.dp))
                Text(hit.title, color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = hitStats(hit)
                if (line.isNotEmpty()) Text(line, color = Sky, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun StatusNotice(model: AppModel) {
    val blocked = Status.info.blocked.contains(BuildConfig.VERSION_NAME)
    if (!Safe.on && !blocked) return
    Column(
        Modifier.fillMaxWidth().background(NavyLight, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            if (blocked) "Cette version a un problème connu. Mets à jour dès que possible." else "PDL a eu des problèmes au démarrage. Mode sécurisé : les rangées de l'accueil sont désactivées.",
            color = Color.White,
            fontSize = 14.sp
        )
        OutlinedButton(onClick = { model.recheck?.invoke() }) { Text("Chercher une mise à jour") }
    }
}

@Composable
fun DiscoverRows(model: AppModel) {
    StatusNotice(model)
    LaunchedEffect(Unit) { Discover.load() }
    if (model.faves.isNotEmpty()) Shelf("Mes favoris", model.faves, model)
    Discover.rows.forEach { (title, hits) -> Shelf(title, hits, model) }
}

@Composable
fun IdleDownloads() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Icon(Ic.download, contentDescription = null, tint = Sky, modifier = Modifier.size(48.dp))
        Text("Aucun téléchargement en cours", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Choisis une vidéo ou une musique sur l'accueil.", color = Sky)
    }
}
