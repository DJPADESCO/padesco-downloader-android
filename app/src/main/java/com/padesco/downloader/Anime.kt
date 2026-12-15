package com.padesco.downloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val JIKAN_API = "https://api.jikan.moe/v4"
private const val EPISODES_URL = "https://pdl-backend.vercel.app/youtube.json"

object AnimeState {
    var open by mutableStateOf(false)
}

private class AnimeEpisode(
    val id: String,
    val title: String,
    val channel: String,
    val seconds: Int,
    val thumb: String
)

private class AnimeInfo(
    val id: Int,
    val title: String,
    val names: List<String>,
    val year: String,
    val episodes: Int,
    val score: String,
    val genres: String,
    val synopsis: String,
    val poster: String,
    val page: String
)

private object AnimeCache {
    var episodes: List<AnimeEpisode>? = null
    var top: List<AnimeInfo>? = null
}

private fun jsonText(item: JSONObject, key: String): String =
    if (item.isNull(key)) "" else item.optString(key).trim()

private fun loadEpisodes(): List<AnimeEpisode> {
    val array = JSONObject(Sources.get(EPISODES_URL, "Films")).getJSONArray("videos")
    val out = ArrayList<AnimeEpisode>()
    for (index in 0 until array.length()) {
        val item = array.getJSONObject(index)
        if (item.optString("kind") != "anime") continue
        val id = item.optString("id")
        if (id.isEmpty()) continue
        val thumb = jsonText(item, "thumb").ifEmpty { "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg" }
        out.add(AnimeEpisode(id, item.optString("title", id), jsonText(item, "channelName"), item.optInt("seconds", 0), thumb))
    }
    return out.distinctBy { it.id }
}

private fun loadAnime(query: String): List<AnimeInfo> {
    val url = if (query.isEmpty()) {
        JIKAN_API + "/top/anime?limit=24&sfw=true"
    } else {
        JIKAN_API + "/anime?limit=24&sfw=true&q=" + java.net.URLEncoder.encode(query, "UTF-8")
    }
    val array = JSONObject(Sources.get(url, "Films")).getJSONArray("data")
    val out = ArrayList<AnimeInfo>()
    for (index in 0 until array.length()) {
        val item = array.getJSONObject(index)
        val id = item.optInt("mal_id", 0)
        val title = jsonText(item, "title")
        if (id == 0 || title.isEmpty()) continue
        val jpg = item.optJSONObject("images")?.optJSONObject("jpg")
        val poster = if (jpg == null) "" else jsonText(jpg, "large_image_url").ifEmpty { jsonText(jpg, "image_url") }
        val genreArray = item.optJSONArray("genres")
        val genres = ArrayList<String>()
        if (genreArray != null) {
            for (position in 0 until genreArray.length()) {
                val name = jsonText(genreArray.getJSONObject(position), "name")
                if (name.isNotEmpty()) genres.add(name)
            }
        }
        out.add(
            AnimeInfo(
                id,
                title,
                listOf(title, jsonText(item, "title_english"), jsonText(item, "title_japanese")).filter { it.isNotEmpty() },
                if (item.isNull("year")) "" else item.optInt("year", 0).toString(),
                item.optInt("episodes", 0),
                if (item.isNull("score")) "" else item.optDouble("score", 0.0).toString(),
                genres.joinToString(", "),
                jsonText(item, "synopsis"),
                poster,
                jsonText(item, "url")
            )
        )
    }
    return out.distinctBy { it.id }
}

private fun loadStreaming(id: Int): List<Pair<String, String>> {
    val array = JSONObject(Sources.get(JIKAN_API + "/anime/" + id + "/streaming", "Films")).getJSONArray("data")
    val out = ArrayList<Pair<String, String>>()
    for (index in 0 until array.length()) {
        val item = array.getJSONObject(index)
        val name = jsonText(item, "name")
        val url = jsonText(item, "url")
        if (name.isNotEmpty() && url.startsWith("http")) out.add(name to url)
    }
    return out.distinctBy { it.second }
}

private fun animeOpen(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
    }
}

private fun normalized(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

private fun episodesFor(info: AnimeInfo, all: List<AnimeEpisode>): List<AnimeEpisode> {
    val keys = info.names.map { normalized(it) }.filter { it.length >= 4 }.distinct()
    if (keys.isEmpty()) return emptyList()
    return all.filter { episode ->
        val title = normalized(episode.title)
        keys.any { title.contains(it) }
    }
}

private fun animeHit(episode: AnimeEpisode): Hit = Hit(
    episode.title,
    "https://www.youtube.com/watch?v=" + episode.id,
    episode.channel,
    episode.thumb,
    "",
    false,
    "YouTube",
    -1L,
    "",
    true
)

private fun animeLength(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return if (hours > 0) hours.toString() + " h " + minutes.toString().padStart(2, '0') else minutes.toString() + " min"
}

@Composable
fun AnimeScreen(model: AppModel) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var episodes by remember { mutableStateOf(AnimeCache.episodes) }
    var popular by remember { mutableStateOf(AnimeCache.top) }
    var episodesFailed by remember { mutableStateOf(false) }
    var popularFailed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<AnimeInfo?>(null) }
    val needle = query.trim()

    BackHandler(selected == null) { AnimeState.open = false }
    BackHandler(selected != null) { selected = null }

    LaunchedEffect(attempt) {
        if (episodes == null) {
            episodesFailed = false
            val loaded = withContext(Dispatchers.IO) {
                try {
                    loadEpisodes()
                } catch (e: Exception) {
                    null
                }
            }
            if (loaded == null) {
                episodesFailed = true
            } else {
                AnimeCache.episodes = loaded
                episodes = loaded
            }
        }
    }

    LaunchedEffect(tab, needle, attempt) {
        if (tab == 1) {
            popularFailed = false
            val cached = AnimeCache.top
            if (needle.isEmpty() && cached != null) {
                popular = cached
            } else {
                if (needle.isNotEmpty()) delay(700)
                val loaded = withContext(Dispatchers.IO) {
                    try {
                        loadAnime(needle)
                    } catch (e: Exception) {
                        null
                    }
                }
                if (loaded == null) {
                    popularFailed = true
                } else {
                    popular = loaded
                    if (needle.isEmpty()) AnimeCache.top = loaded
                }
            }
        }
    }

    val open = selected
    if (open != null) {
        AnimePage(open, episodesFor(open, episodes ?: emptyList()), { selected = null }) { episode ->
            model.autoPlay = animeHit(episode)
            model.screen = "watch"
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour") { AnimeState.open = false }
            Text("Animés", color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text(if (tab == 0) "Rechercher un épisode" else "Rechercher un animé") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimeTab("Épisodes", tab == 0, Modifier.weight(1f)) { tab = 0 }
            AnimeTab("Populaires", tab == 1, Modifier.weight(1f)) { tab = 1 }
        }
        if (tab == 0) {
            val current = episodes
            if (current == null) {
                AnimeWaiting(episodesFailed, "Les épisodes sont momentanément indisponibles.") { attempt += 1 }
            } else {
                val shown = current.filter { episode ->
                    !Parental.blockedText(context, episode.title + " " + episode.channel) &&
                        (needle.isEmpty() || episode.title.contains(needle, ignoreCase = true) || episode.channel.contains(needle, ignoreCase = true))
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = FloatingBarSpace + 24.dp)
                ) {
                    if (shown.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("Aucun épisode trouvé.", color = InkSoft)
                        }
                    }
                    items(shown, key = { it.id }) { episode ->
                        EpisodeTile(episode) {
                            model.autoPlay = animeHit(episode)
                            model.screen = "watch"
                        }
                    }
                }
            }
        } else {
            val current = popular
            if (popularFailed || current == null) {
                AnimeWaiting(popularFailed, "La liste est momentanément indisponible.") { attempt += 1 }
            } else {
                val shown = current.filter { !Parental.blockedText(context, it.title + " " + it.synopsis) }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = FloatingBarSpace + 24.dp)
                ) {
                    if (shown.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("Aucun animé trouvé.", color = InkSoft)
                        }
                    }
                    items(shown, key = { it.id }) { info ->
                        AnimeTile(info) { selected = info }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("Données : Jikan (MyAnimeList).", color = InkSoft, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimeWaiting(failed: Boolean, message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (failed) {
            Text(message, color = InkSoft, textAlign = TextAlign.Center)
            OutlinedButton(onClick = onRetry) { Text("Réessayer", fontWeight = FontWeight.Bold) }
        } else {
            CircularProgressIndicator(color = InkSoft)
        }
    }
}

@Composable
private fun AnimeTab(label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    if (chosen) {
        Button(
            onClick = onClick,
            modifier = modifier,
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Navy)
        ) { Text(label, fontWeight = FontWeight.Bold) }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) { Text(label, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun EpisodeTile(episode: AnimeEpisode, onClick: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, episode.thumb) {
        value = loadThumb(episode.thumb)
    }
    Column(Modifier.fillMaxWidth().clickable { onClick() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Navy)) {
            val image = bitmap
            if (image != null) {
                Image(bitmap = image, contentDescription = episode.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(episode.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(episode.channel + " · " + animeLength(episode.seconds), color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AnimeTile(info: AnimeInfo, onClick: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, info.poster) {
        value = if (info.poster.isEmpty()) null else loadThumb(info.poster)
    }
    Column(Modifier.fillMaxWidth().clickable { onClick() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Navy)) {
            val image = bitmap
            if (image != null) {
                Image(bitmap = image, contentDescription = info.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    info.title,
                    color = InkMain,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp)
                )
            }
        }
        Text(info.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (info.year.isNotEmpty()) Text(info.year, color = InkSoft, fontSize = 12.sp)
    }
}

@Composable
private fun AnimePage(info: AnimeInfo, matches: List<AnimeEpisode>, onBack: () -> Unit, onPlay: (AnimeEpisode) -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, info.poster) {
        value = if (info.poster.isEmpty()) null else loadThumb(info.poster)
    }
    val context = LocalContext.current
    val links by produceState<List<Pair<String, String>>?>(null, info.id) {
        value = withContext(Dispatchers.IO) {
            try {
                loadStreaming(info.id)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
    val facts = ArrayList<String>()
    if (info.year.isNotEmpty()) facts.add(info.year)
    if (info.episodes > 0) facts.add(info.episodes.toString() + " épisodes")
    if (info.score.isNotEmpty()) facts.add("Note " + info.score)
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .padding(bottom = FloatingBarSpace + 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.fillMaxWidth()) { Round(Ic.back, "Retour") { onBack() } }
        Box(Modifier.fillMaxWidth(0.55f).aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Navy)) {
            val image = bitmap
            if (image != null) {
                Image(bitmap = image, contentDescription = info.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(info.title, color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (facts.isNotEmpty()) Text(facts.joinToString(" · "), color = InkSoft, fontSize = 13.sp)
        if (info.genres.isNotEmpty()) Text(info.genres, color = InkSoft, fontSize = 13.sp, textAlign = TextAlign.Center)
        if (info.synopsis.isNotEmpty()) {
            Text(info.synopsis, color = InkSoft, fontSize = 15.sp, modifier = Modifier.fillMaxWidth())
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Épisodes disponibles", color = InkMain, fontWeight = FontWeight.Bold)
            if (matches.isEmpty()) {
                Text("Aucun épisode légal trouvé sur nos chaînes.", color = InkSoft, fontSize = 14.sp)
            } else {
                matches.forEach { episode ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Navy)
                            .clickable { onPlay(episode) }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(episode.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(episode.channel + " · " + animeLength(episode.seconds), color = InkSoft, fontSize = 12.sp)
                    }
                }
            }
            Text("Regarder ailleurs, légalement", color = InkMain, fontWeight = FontWeight.Bold)
            val found = links
            if (found == null) {
                CircularProgressIndicator(color = InkSoft)
            } else {
                if (found.isEmpty()) Text("Aucune plateforme connue pour cet animé.", color = InkSoft, fontSize = 14.sp)
                found.forEach { (name, url) ->
                    OutlinedButton(onClick = { animeOpen(context, url) }, modifier = Modifier.fillMaxWidth()) {
                        Text(name, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (info.page.startsWith("http")) {
                OutlinedButton(onClick = { animeOpen(context, info.page) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Fiche MyAnimeList", fontWeight = FontWeight.Bold)
                }
            }
            Text("Données : Jikan (MyAnimeList).", color = InkSoft, fontSize = 11.sp)
        }
    }
}
