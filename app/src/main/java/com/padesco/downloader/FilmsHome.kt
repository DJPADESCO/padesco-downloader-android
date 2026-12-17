package com.padesco.downloader

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val HOME_YOUTUBE = "https://pdl-backend.vercel.app/youtube.json"
private const val HOME_TMDB = "https://pdl-backend.vercel.app/api/tmdb?path="
private const val HOME_TMDB_IMAGE = "https://image.tmdb.org/t/p/w342"

private val EpisodeTag = Regex("""\(?\s*(?<![\p{L}\p{N}])(?:episode|épisode|ep|folge)(?![\p{L}\p{N}])\.?\s*#?\s*(\d{1,4})""", RegexOption.IGNORE_CASE)
private val SeasonTag = Regex("""\bS(\d{1,2})\s*[:. ]?\s*E(\d{1,4})\b""", RegexOption.IGNORE_CASE)

object ClassicsState {
    var open by mutableStateOf(false)
}

private class HomeItem(
    val title: String,
    val sub: String,
    val image: String,
    val badge: String,
    val hit: Hit?,
    val lang: String = "",
    val episodes: List<HomeItem> = emptyList(),
    val episode: Int = 0
)

private class HomeData(
    val films: List<HomeItem>,
    val animes: List<HomeItem>,
    val movies: List<HomeItem>,
    val shows: List<HomeItem>,
    val tv: List<HomeItem>,
    val replays: List<HomeItem>
) {
    fun isEmpty(): Boolean = films.isEmpty() && animes.isEmpty() && movies.isEmpty() && shows.isEmpty() && tv.isEmpty() && replays.isEmpty()
}

private class YoutubeSets(val films: List<HomeItem>, val animes: List<HomeItem>, val replays: List<HomeItem>)

private class HomeSection(val title: String, val items: List<HomeItem>, val kind: Int, val onAll: (() -> Unit)?)

private class Episode(val item: HomeItem, val series: String, val number: Int)

private object HomeCache {
    var data: HomeData? = null
}

private object HomeLang {
    var code by mutableStateOf("")
}

private object SeriesState {
    var current by mutableStateOf<HomeItem?>(null)
}

private fun dayNumber(): Long = System.currentTimeMillis() / 86400000L

private fun langName(code: String): String = when (code) {
    "fr" -> "Français"
    "en" -> "Anglais"
    "de" -> "Allemand"
    "es" -> "Espagnol"
    "pt" -> "Portugais"
    "it" -> "Italien"
    "ja" -> "Japonais"
    else -> code.uppercase()
}

private fun seriesKey(title: String): String = title.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "")

private fun parseEpisode(title: String): Pair<String, Int>? {
    val season = SeasonTag.find(title)
    val episode = EpisodeTag.find(title)
    val number: Int
    val start: Int
    if (season != null) {
        number = season.groupValues[1].toInt() * 1000 + season.groupValues[2].toInt()
        start = season.range.first
    } else if (episode != null) {
        number = episode.groupValues[1].toInt()
        start = episode.range.first
    } else {
        return null
    }
    val base = title.substring(0, start).trim().trimEnd('-', '–', '—', ':', '|', ',', '(', '[', ' ').trim()
    if (base.length < 3) return null
    return Pair(base, number)
}

private fun groupSeries(list: List<HomeItem>): List<HomeItem> {
    val parsed = HashMap<HomeItem, Episode>()
    val byKey = HashMap<String, ArrayList<Episode>>()
    for (item in list) {
        val found = parseEpisode(item.title) ?: continue
        val entry = Episode(item, found.first, found.second)
        parsed[item] = entry
        byKey.getOrPut(seriesKey(found.first)) { ArrayList() }.add(entry)
    }
    val done = HashSet<String>()
    val out = ArrayList<HomeItem>()
    for (item in list) {
        val entry = parsed[item]
        if (entry == null) {
            out.add(item)
            continue
        }
        val key = seriesKey(entry.series)
        val members = byKey[key] ?: ArrayList()
        if (members.size < 2) {
            out.add(item)
            continue
        }
        if (!done.add(key)) continue
        val sorted = members.sortedBy { it.number }.map { member ->
            HomeItem(member.item.title, member.item.sub, member.item.image, member.item.badge, member.item.hit, member.item.lang, emptyList(), member.number)
        }
        out.add(
            HomeItem(
                entry.series,
                sorted.size.toString() + " épisodes",
                sorted.first().image,
                if (item.badge == "Animé") "Animé" else "Série",
                sorted.first().hit,
                item.lang,
                sorted
            )
        )
    }
    return out
}

private fun episodeLabel(number: Int): String =
    if (number <= 0) "Épisode" else if (number >= 1000) "Saison " + (number / 1000) + " · Épisode " + (number % 1000) else "Épisode " + number

private fun youtubeItems(context: Context): YoutubeSets {
    val array = JSONObject(Sources.get(HOME_YOUTUBE, "Films")).getJSONArray("videos")
    val films = ArrayList<HomeItem>()
    val animes = ArrayList<HomeItem>()
    val replays = ArrayList<HomeItem>()
    val seen = HashSet<String>()
    for (index in 0 until array.length()) {
        val item = array.getJSONObject(index)
        val id = item.optString("id")
        val kind = item.optString("kind")
        if (id.isEmpty() || (kind != "film" && kind != "anime" && kind != "replay") || !seen.add(id)) continue
        val title = item.optString("title", id)
        val channel = item.optString("channelName")
        if (Parental.blockedText(context, title + " " + channel)) continue
        val lang = item.optString("lang")
        val thumb = item.optString("thumb").ifEmpty { "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg" }
        val hit = Hit(title, "https://www.youtube.com/watch?v=" + id, channel, thumb, "", false, "YouTube", -1L, "", true)
        if (kind == "anime") {
            animes.add(HomeItem(title, channel, thumb, "Animé", hit, lang))
        } else if (kind == "replay") {
            replays.add(HomeItem(title, channel, thumb, "Replay", hit, lang))
        } else {
            films.add(HomeItem(title, channel, thumb, "Film", hit, lang))
        }
    }
    val random = java.util.Random(dayNumber())
    return YoutubeSets(groupSeries(films.shuffled(random)), groupSeries(animes.shuffled(random)), replays)
}

private fun trendItems(context: Context, series: Boolean): List<HomeItem> {
    val kind = if (series) "tv" else "movie"
    val array = JSONObject(Sources.get(HOME_TMDB + "trending/" + kind + "/week", "Films")).getJSONArray("results")
    val out = ArrayList<HomeItem>()
    for (index in 0 until array.length()) {
        val item = array.getJSONObject(index)
        val title = item.optString(if (series) "name" else "title").trim()
        if (title.isEmpty() || item.isNull("poster_path")) continue
        if (Parental.blockedText(context, title + " " + item.optString("overview"))) continue
        val date = item.optString(if (series) "first_air_date" else "release_date").take(4)
        out.add(HomeItem(title, date, HOME_TMDB_IMAGE + item.optString("poster_path"), if (series) "Série" else "Film", null))
    }
    return out
}

private suspend fun loadHome(context: Context): HomeData = coroutineScope {
    val youtube = async {
        try {
            youtubeItems(context)
        } catch (e: Exception) {
            YoutubeSets(emptyList(), emptyList(), emptyList())
        }
    }
    val movies = async {
        try {
            trendItems(context, false)
        } catch (e: Exception) {
            emptyList<HomeItem>()
        }
    }
    val shows = async {
        try {
            trendItems(context, true)
        } catch (e: Exception) {
            emptyList<HomeItem>()
        }
    }
    val tv = async {
        try {
            tvHomeHits(context).map { HomeItem(it.title, "En direct", it.image ?: "", "LIVE", it) }
        } catch (e: Exception) {
            emptyList<HomeItem>()
        }
    }
    val sets = youtube.await()
    HomeData(sets.films, sets.animes, movies.await(), shows.await(), tv.await(), sets.replays)
}

private fun languagesOf(data: HomeData): List<String> {
    val device = java.util.Locale.getDefault().language
    return (data.films + data.animes + data.replays)
        .map { it.lang }
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedWith(compareBy<String>({ if (it == device) 0 else 1 }, { langName(it) }))
}

private fun activeLang(data: HomeData): String {
    val available = languagesOf(data)
    val chosen = HomeLang.code
    if (chosen == "all") return ""
    if (chosen.isNotEmpty() && chosen in available) return chosen
    val device = java.util.Locale.getDefault().language
    return if (device in available) device else ""
}

private fun HomeData.byLang(code: String): HomeData =
    if (code.isEmpty()) this else HomeData(
        films.filter { it.lang == code },
        animes.filter { it.lang == code },
        movies,
        shows,
        tv,
        replays.filter { it.lang == code }
    )

private fun mixItems(first: List<HomeItem>, second: List<HomeItem>, limit: Int): List<HomeItem> {
    val out = ArrayList<HomeItem>()
    var index = 0
    while (out.size < limit && (index < first.size || index < second.size)) {
        if (index < first.size) out.add(first[index])
        if (out.size < limit && index < second.size) out.add(second[index])
        index += 1
    }
    return out
}

private fun openItem(model: AppModel, item: HomeItem) {
    if (item.episodes.isNotEmpty()) {
        SeriesState.current = item
        return
    }
    val hit = item.hit
    if (hit != null) {
        model.autoPlay = hit
        model.screen = "watch"
    } else {
        TrendsState.open = true
    }
}

@Composable
fun FilmsHome(model: AppModel) {
    val context = LocalContext.current
    var data by remember { mutableStateOf(HomeCache.data) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(attempt) {
        if (data == null) {
            failed = false
            val loaded = withContext(Dispatchers.IO) {
                try {
                    loadHome(context)
                } catch (e: Exception) {
                    null
                }
            }
            if (loaded == null || loaded.isEmpty()) {
                failed = true
            } else {
                HomeCache.data = loaded
                data = loaded
            }
        }
    }

    val openSeries = SeriesState.current
    if (openSeries != null) {
        SeriesPage(model, openSeries)
        return
    }

    val current = data
    val needle = query.trim()
    val languages = if (current != null) languagesOf(current) else emptyList()
    val code = if (current != null) activeLang(current) else ""
    val shown = remember(current, code) { current?.byLang(code) }

    Column(Modifier.fillMaxSize().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MenuButton(model)
            Text("Films", color = InkMain, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            HomeTvButton { TvState.open = true }
        }
        PdlSearchField(query, { query = it }, "Un film, un animé, une chaîne", Modifier.padding(horizontal = 20.dp))
        if (needle.isEmpty()) {
            PdlTabs(listOf("Pour toi", "Films", "Séries", "Animés", "TV"), tab) { tab = it }
            if (languages.size > 1 && tab != 2 && tab != 4) {
                val labels = listOf("Toutes") + languages.map { langName(it) }
                val selected = if (code.isEmpty()) 0 else languages.indexOf(code) + 1
                PdlTabs(labels, selected, true) { index ->
                    HomeLang.code = if (index == 0) "all" else languages[index - 1]
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (shown == null) {
                if (failed) {
                    HomeFailure { attempt += 1 }
                } else {
                    HomeSkeleton()
                }
            } else if (needle.isNotEmpty()) {
                HomeResults(model, shown, needle)
            } else {
                Crossfade(targetState = tab, animationSpec = tween(220), label = "homeTab") { index ->
                    HomeBody(model, shown, index)
                }
            }
        }
    }
}

@Composable
private fun HomeFailure(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
    ) {
        Text("Le catalogue est momentanément indisponible.", color = InkSoft, textAlign = TextAlign.Center)
        Box(Modifier.pressable { onRetry() }.clip(RoundedCornerShape(22.dp)).background(Navy).padding(horizontal = 22.dp, vertical = 11.dp)) {
            Text("Réessayer", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomeSkeleton() {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(200.dp).clip(RoundedCornerShape(26.dp)).shimmer())
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(2) {
                Box(Modifier.weight(1f).aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).shimmer())
            }
        }
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) {
                Box(Modifier.weight(1f).aspectRatio(2f / 3f).clip(RoundedCornerShape(18.dp)).shimmer())
            }
        }
    }
}

@Composable
private fun HomeResults(model: AppModel, data: HomeData, needle: String) {
    val results = remember(data, needle) {
        (data.films + data.animes + data.movies + data.shows + data.tv + data.replays)
            .filter { it.title.contains(needle, ignoreCase = true) }
            .take(60)
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = FloatingBarSpace + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (results.isEmpty()) {
            item { Text("Aucun résultat.", color = InkSoft) }
        }
        items(results) { item ->
            Row(
                Modifier.fillMaxWidth().pressable { openItem(model, item) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PdlImage(item.image, Modifier.width(112.dp).aspectRatio(16f / 9f), RoundedCornerShape(12.dp), if (item.badge == "LIVE") ContentScale.Fit else ContentScale.Crop)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.title, color = InkMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.badge + if (item.sub.isNotEmpty()) " · " + item.sub else "", color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SeriesPage(model: AppModel, series: HomeItem) {
    BackHandler { SeriesState.current = null }
    val first = series.episodes.firstOrNull()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = FloatingBarSpace + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { Round(Ic.back, "Retour") { SeriesState.current = null } }
        item {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                PdlImage(series.image, Modifier.fillMaxSize(), RoundedCornerShape(22.dp))
                PdlBadge(series.badge, if (series.badge == "Animé") Blue else Navy, Modifier.align(Alignment.TopStart).padding(10.dp))
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(series.title, color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(series.sub, color = InkSoft, fontSize = 14.sp)
            }
        }
        if (first != null) {
            item {
                Box(
                    Modifier.fillMaxWidth().pressable { openItem(model, first) }.clip(RoundedCornerShape(24.dp)).background(Blue).padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Commencer : " + episodeLabel(first.episode).lowercase(), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        items(series.episodes) { episode ->
            Row(
                Modifier.fillMaxWidth().pressable { openItem(model, episode) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PdlImage(episode.image, Modifier.width(112.dp).aspectRatio(16f / 9f), RoundedCornerShape(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(episodeLabel(episode.episode), color = InkMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(episode.title, color = InkSoft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun HomeBody(model: AppModel, data: HomeData, tab: Int) {
    val open: (HomeItem) -> Unit = { openItem(model, it) }
    val allFilms = { OfficialState.open = true }
    val allAnimes = { AnimeState.open = true }
    val allTrends = { TrendsState.open = true }
    val allTv = { TvState.open = true }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = FloatingBarSpace + 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        if (tab == 0) {
            val banner = if (data.films.isNotEmpty()) {
                data.films[(dayNumber() % data.films.size).toInt()]
            } else if (data.animes.isNotEmpty()) {
                data.animes.first()
            } else {
                null
            }
            if (banner != null) {
                item { Box(Modifier.rise(0)) { HomeBanner(banner) { open(banner) } } }
            }
            val mixed = mixItems(data.films, data.animes, 12)
            if (mixed.isNotEmpty()) {
                item {
                    Column(Modifier.rise(1), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PdlSection("Pour toi", null)
                        HomeRow(mixed, 0, open)
                    }
                }
            }
            val sections = listOf(
                HomeSection("TV en direct", data.tv, 2, allTv),
                HomeSection("Replays des chaînes", data.replays, 0, null),
                HomeSection("Films populaires", data.movies, 1, allTrends),
                HomeSection("Séries populaires", data.shows, 1, allTrends),
                HomeSection("Animés", data.animes, 0, allAnimes)
            ).filter { it.items.isNotEmpty() }.sortedByDescending { it.items.size }
            sections.forEachIndexed { position, section ->
                item {
                    Column(Modifier.rise(position + 2), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PdlSection(section.title, section.onAll)
                        HomeRow(section.items, section.kind, open)
                    }
                }
            }
            item { ClassicsCard { ClassicsState.open = true } }
        } else if (tab == 1) {
            item { PdlSection("Films officiels", allFilms) }
            gridRows(data.films.take(20), 2, 0, open)
            if (data.movies.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PdlSection("Films populaires", allTrends)
                        HomeRow(data.movies, 1, open)
                    }
                }
            }
            item { ClassicsCard { ClassicsState.open = true } }
        } else if (tab == 2) {
            item { PdlSection("Séries populaires", allTrends) }
            gridRows(data.shows.take(18), 3, 1, open)
        } else if (tab == 3) {
            item { PdlSection("Animés", allAnimes) }
            gridRows(data.animes.take(20), 2, 0, open)
        } else {
            item { PdlSection("TV en direct", allTv) }
            gridRows(data.tv, 3, 2, open)
            if (data.replays.isNotEmpty()) {
                item { PdlSection("Replays des chaînes", null) }
                gridRows(data.replays.take(20), 2, 0, open)
            }
            item { HomeWideButton("Toutes les chaînes") { TvState.open = true } }
        }
    }
}

private fun LazyListScope.gridRows(list: List<HomeItem>, columns: Int, kind: Int, onOpen: (HomeItem) -> Unit) {
    items(list.chunked(columns)) { rowItems ->
        Row(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rowItems.forEach { item ->
                HomeCard(item, kind, Modifier.weight(1f)) { onOpen(item) }
            }
            repeat(columns - rowItems.size) {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HomeRow(list: List<HomeItem>, kind: Int, onOpen: (HomeItem) -> Unit) {
    val width = if (kind == 0) 230.dp else if (kind == 1) 128.dp else 96.dp
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list.take(20)) { item ->
            HomeCard(item, kind, Modifier.width(width)) { onOpen(item) }
        }
    }
}

@Composable
private fun HomeCard(item: HomeItem, kind: Int, modifier: Modifier, onClick: () -> Unit) {
    if (kind == 0) {
        WideCard(item, modifier, onClick)
    } else if (kind == 1) {
        PosterCard(item, modifier, onClick)
    } else {
        TvTile(item, modifier, onClick)
    }
}

@Composable
private fun WideCard(item: HomeItem, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            PdlImage(item.image, Modifier.fillMaxSize(), RoundedCornerShape(18.dp))
            PdlBadge(item.badge, if (item.badge == "Animé") Blue else Navy, Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        Text(item.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.sub.isNotEmpty()) {
            Text(item.sub, color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PosterCard(item: HomeItem, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            PdlImage(item.image, Modifier.fillMaxSize(), RoundedCornerShape(18.dp))
            PdlBadge(item.badge, if (item.badge == "Série") Blue else Navy, Modifier.align(Alignment.TopStart).padding(8.dp))
        }
        Text(item.title, color = InkMain, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.sub.isNotEmpty()) {
            Text(item.sub, color = InkSoft, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun TvTile(item: HomeItem, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.pressable(onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(Color.White).border(BorderStroke(1.dp, Color(0xFFDDE5F5)), shape)) {
            PdlImage(item.image, Modifier.fillMaxSize().padding(14.dp), RoundedCornerShape(10.dp), ContentScale.Fit)
            LiveBadge(Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Text(item.title, color = InkMain, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun LiveBadge(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "live")
    val glow by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "glow"
    )
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(Danger).padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.size(6.dp).graphicsLayer { alpha = glow }.clip(CircleShape).background(Color.White))
        Text("LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HomeBanner(item: HomeItem, onPlay: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().aspectRatio(1.8f).pressable(onPlay)) {
        PdlImage(item.image, Modifier.fillMaxSize(), shape)
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE60A1330))))
        )
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("À la une", color = Sky, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(item.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(Modifier.clip(RoundedCornerShape(20.dp)).background(Blue).padding(horizontal = 20.dp, vertical = 9.dp)) {
                Text(if (item.episodes.isNotEmpty()) "Voir les épisodes" else "Regarder", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ClassicsCard(onClick: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .pressable(onClick)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.horizontalGradient(listOf(Navy, NavyLight)))
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(Ic.film, contentDescription = null, tint = Sky, modifier = Modifier.size(30.dp))
        Column(Modifier.weight(1f)) {
            Text("Classiques", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Films du domaine public", color = Sky, fontSize = 13.sp)
        }
        Text("›", color = Color.White, fontSize = 26.sp)
    }
}

@Composable
private fun HomeWideButton(label: String, onClick: () -> Unit) {
    Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.pressable(onClick).clip(RoundedCornerShape(24.dp)).background(Navy).padding(horizontal = 26.dp, vertical = 12.dp)) {
            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomeTvButton(onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "tvButton")
    val glow by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "tvGlow"
    )
    Row(
        Modifier.pressable(onClick).clip(RoundedCornerShape(20.dp)).background(Navy).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(Modifier.size(8.dp).graphicsLayer { alpha = glow }.clip(CircleShape).background(Color(0xFFFF4D4D)))
        Text("TV en direct", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
