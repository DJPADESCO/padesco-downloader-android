package com.padesco.downloader

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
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

object HitJson {
    fun encode(hits: List<Hit>): JSONArray {
        val array = JSONArray()
        hits.forEach { item ->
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
        return array
    }

    fun decode(array: JSONArray): List<Hit> = (0 until array.length()).map { index ->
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
}

object Taste {
    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun all(context: Context): List<String> =
        (prefs(context).getString("taste", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun add(context: Context, text: String) {
        val clean = text.replace(Regex("\\s+"), " ").trim().take(60)
        if (clean.length < 3 || clean.startsWith("http")) return
        val list = listOf(clean) + all(context).filter { it != clean }
        prefs(context).edit().putString("taste", list.take(8).joinToString("\n")).apply()
    }

    fun pick(context: Context): String? = all(context).randomOrNull()
}

object Discover {
    var rows by mutableStateOf<List<Pair<String, List<Hit>>>>(emptyList())
    var category by mutableStateOf("Tout")
    private var started = false

    private class Row(val title: String, val queries: List<String>, val fetch: (String) -> List<Hit>, val shorts: Boolean = false, val watch: Boolean = false, val source: String = "youtube")

    private val youtube: (String) -> List<Hit> = { query -> Tube.search("YouTube", query) }

    private val pools = listOf(
        Row("Films", listOf("film complet en français", "film d'action complet vf", "film africain complet", "film complet comédie"), youtube, watch = true),
        Row("Domaine public", listOf("classic film", "silent film", "western", "comedy classic", "cartoon"), { query -> Finder.archive(query).filter { !it.audio } }, source = "archive"),
        Row("Séries et dramas", listOf("série complète en français", "drama coréen vostfr", "drama chinois complet"), youtube, watch = true),
        Row("Animés", listOf("animé épisode complet vf", "anime episode complet vostfr", "dessin animé complet"), youtube, watch = true),
        Row("Nostalgie", listOf("Charlie Chaplin film complet", "film classique noir et blanc complet", "vieux film western complet", "dessin animé rétro complet"), youtube),
        Row("Chansons", listOf("clip officiel musique africaine", "afrobeats clip officiel", "musique togolaise clip"), youtube),
        Row("Sur PeerTube", listOf("documentaire", "musique", "humour", "animation", "voyage"), { query -> Finder.peertube(query) }, source = "peertube"),
        Row("Humour", listOf("sketch humour africain", "comédie africaine sketch"), youtube),
        Row("Documentaires", listOf("documentaire complet en français", "documentaire nature complet", "documentaire histoire afrique"), youtube, watch = true),
        Row("Podcasts", listOf("actualité afrique", "humour", "développement personnel", "football", "histoire"), { query -> Extra.podcasts(query) }, source = "podcasts"),
        Row("Musique libre", listOf("afrobeats", "chill", "jazz", "hip hop", "gospel"), { query -> Extra.audius(query) }, watch = true, source = "audius"),
        Row("Musique Creative Commons", listOf("jazz", "ambient", "piano", "chill", "acoustic", "classical"), { query -> Extra.openverse(query, true) }, source = "openverse"),
        Row("Espace", listOf("apollo", "mars", "earth from space", "astronaut", "moon"), { query -> Extra.nasa(query) }, source = "nasa"),
        Row("Football", listOf("résumé match football", "meilleurs buts football"), youtube, watch = true),
        Row("Sur Dailymotion", listOf("clip musique", "humour", "actualité", "football"), { query -> Finder.dailymotion(query) }, watch = true, source = "dailymotion")
    )

    suspend fun refresh(context: Context) {
        started = false
        context.getSharedPreferences("padesco", Context.MODE_PRIVATE).edit().remove("discover").apply()
        load(context)
    }

    private fun local(context: Context): List<Row> {
        val country = Countries.name(context)
        val month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)
        val list = ArrayList<Row>()
        if (month == 11) list.add(Row("Noël", listOf("chants de Noël", "musique de Noël", "film de Noël complet en français"), youtube))
        if (month == 11 || month == 0) list.add(Row("Nouvel an", listOf("ambiance fête nouvel an", "meilleurs voeux nouvel an", "countdown nouvel an"), youtube))
        list.add(Row("Chansons · $country", listOf("clip officiel musique $country", "top musique $country", "nouveauté chanson $country"), youtube))
        list.add(Row("Humour · $country", listOf("humour $country sketch", "comédie $country"), youtube))
        list.add(Row("Actualité · $country", listOf("actualité $country", "journal télévisé $country"), youtube, watch = true))
        return list
    }

    suspend fun load(context: Context) {
        if (started || Safe.on) return
        started = true
        val prefs = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)
        var recent = false
        try {
            val saved = JSONObject(prefs.getString("discover", "{}") ?: "{}")
            val array = saved.optJSONArray("rows")
            if (array != null && array.length() > 0) {
                rows = (0 until array.length()).map {
                    val item = array.getJSONObject(it)
                    item.getString("title") to HitJson.decode(item.getJSONArray("hits"))
                }.filter { it.first != "Shorts" }
                recent = System.currentTimeMillis() - saved.optLong("t") < 3L * 3600L * 1000L
            }
        } catch (e: Exception) {
        }
        if (recent) return
        val wanted = ((Taste.pick(context)?.let { listOf(Row("Pour toi", listOf(it), youtube)) } ?: emptyList()) + local(context) + pools).filter { !Sources.off(it.source) }
        val results = arrayOfNulls<List<Hit>>(wanted.size)
        try {
            coroutineScope {
                wanted.forEachIndexed { index, pool ->
                    launch {
                        val hits = withContext(Dispatchers.IO) {
                            try {
                                val queries = if (pool.shorts) pool.queries.shuffled().take(2) else listOf(pool.queries.random())
                                queries.flatMap { pool.fetch(it) }.distinctBy { it.url }.take(14)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList()
                            } catch (e: LinkageError) {
                                emptyList()
                            }
                        }
                        val kept = hits.filter { !it.source.equals("YouTube", true) || it.views < 0 || it.views >= 2000 }
                        results[index] = if (pool.watch) kept.map { it.copy(watch = true) } else kept
                        rows = wanted.indices.mapNotNull { i -> results[i]?.takeIf { it.isNotEmpty() }?.let { wanted[i].title to it } }
                        hits.take(6).forEach { hit -> hit.image?.let { address -> launch { loadThumb(address) } } }
                    }
                }
            }
            if (rows.isNotEmpty()) {
                val array = JSONArray()
                rows.forEach { (title, hits) -> array.put(JSONObject().put("title", title).put("hits", HitJson.encode(hits))) }
                prefs.edit().putString("discover", JSONObject().put("t", System.currentTimeMillis()).put("rows", array).toString()).apply()
            }
        } finally {
            if (rows.isEmpty()) started = false
        }
    }
}

@Composable
fun Shelf(title: String, hits: List<Hit>, model: AppModel, from: String = "home") {
    Text(title, color = InkMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(hits) { hit ->
            Column(Modifier.width(270.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                Modifier.clickable {
                    model.hit = hit
                    model.sampleFrom = from
                    model.screen = "sample"
                },
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Thumbnail(hit.image, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                Text(hit.title, color = InkMain, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = hitStats(hit)
                if (line.isNotEmpty()) Text(line, color = InkSoft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (hit.source == "Openverse" || hit.source == "Podcasts" || hit.source == "Audius") Text(hit.note, color = InkSoft, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!(hit.watch || hit.source in Status.info.watchOnly)) {
                OutlinedButton(onClick = { DownloadState.shared.value = hit.url }, modifier = Modifier.fillMaxWidth()) {
                    Text("Télécharger", color = InkMain, maxLines = 1, softWrap = false)
                }
            }
            }
        }
    }
}

@Composable
fun StatusNotice(model: AppModel) {
    val blocked = Status.info.blocked.contains(BuildConfig.VERSION_NAME)
    if (!Safe.on && !blocked) return
    Column(
        Modifier.fillMaxWidth().background(InkTile, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            if (blocked) "Cette version a un problème connu. Mets à jour dès que possible." else "PDL a eu des problèmes au démarrage. Mode sécurisé : les rangées de l'accueil sont désactivées.",
            color = InkMain,
            fontSize = 14.sp
        )
        OutlinedButton(onClick = { model.recheck?.invoke() }) { Text("Chercher une mise à jour", color = InkMain) }
    }
}

@Composable
fun DiscoverRows(model: AppModel) {
    StatusNotice(model)
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Features.discover) { if (Features.discover) Discover.load(context) }
    if (Features.discover) Discover.rows.filter { Discover.category == "Tout" || it.first == Discover.category }.forEachIndexed { position, (title, hits) ->
        val shown = hits.filter { !Sources.disabled(it.source) }
        if (shown.isNotEmpty()) Rise(minOf(position, 5), 16.dp) { if (Discover.category == "Tout") Shelf(title, shown, model) else FeedList(title, shown, model) }
    }
    if (Features.discover && !Safe.on) DiscoverRefresh()
}

@Composable
fun IdleDownloads(model: AppModel) {
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Icon(Ic.download, contentDescription = null, tint = InkSoft, modifier = Modifier.size(48.dp))
        Text("Aucun téléchargement en cours", color = InkMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Choisis une vidéo ou une musique sur l'accueil.", color = InkSoft)
    }
    MenuButton(model, Modifier.align(Alignment.TopStart).padding(12.dp))
    }
}
