package com.padesco.downloader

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val FILMS_URL = "https://pdl-backend.vercel.app/films.json"

private class FreeFilm(
    val id: String,
    val title: String,
    val year: Int,
    val description: String,
    val poster: String,
    val details: String,
    val downloads: Long,
    val tmdb: Boolean
)

private object FreeFilmsCache {
    var list: List<FreeFilm>? = null
}

private fun loadFreeFilms(): List<FreeFilm> {
    val array = JSONObject(Sources.get(FILMS_URL, "Films")).getJSONArray("films")
    return (0 until array.length()).map { index ->
        val item = array.getJSONObject(index)
        val id = item.getString("id")
        FreeFilm(
            id,
            item.optString("title", id).ifEmpty { id },
            item.optInt("year", 0),
            item.optString("description", "").replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim(),
            item.optString("poster", ""),
            item.optString("details", "").ifEmpty { "https://archive.org/details/$id" },
            item.optLong("downloads", 0),
            item.optBoolean("tmdb", false)
        )
    }.sortedWith(compareByDescending<FreeFilm> { it.tmdb }.thenByDescending { it.downloads })
}

private fun freeFilmHit(film: FreeFilm): Hit = Hit(
    film.title,
    film.details,
    "Internet Archive",
    if (film.poster.isEmpty()) null else film.poster,
    "https://archive.org/embed/" + film.id,
    false,
    "Internet Archive",
    film.downloads,
    if (film.year > 0) film.year.toString() else ""
)

private val SensitiveFilm = Regex("\\b(sex\\w*|porn\\w*|nude|nudity|erotic\\w*|grindhouse|xxx)\\b|concentration camp", RegexOption.IGNORE_CASE)

private fun sensitiveFilm(film: FreeFilm): Boolean =
    SensitiveFilm.containsMatchIn(film.title + " " + film.description)

@Composable
fun FilmsScreen(model: AppModel, actions: Actions) {
    if (TvState.open) TvScreen(model) else if (OfficialState.open) OfficialScreen(model) else if (TrendsState.open) TrendsScreen(model) else if (AnimeState.open) AnimeScreen(model) else FilmsContent(model, actions)
}

@Composable
private fun FilmsContent(model: AppModel, actions: Actions) {
    val context = LocalContext.current
    var films by remember { mutableStateOf(FreeFilmsCache.list) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<FreeFilm?>(null) }

    LaunchedEffect(attempt) {
        if (films == null) {
            failed = false
            val loaded = withContext(Dispatchers.IO) {
                try {
                    loadFreeFilms()
                } catch (e: Exception) {
                    null
                }
            }
            if (loaded == null) {
                failed = true
            } else {
                FreeFilmsCache.list = loaded
                films = loaded
            }
        }
    }

    BackHandler(selected != null) { selected = null }

    val open = selected
    if (open != null) {
        FreeFilmPage(
            open,
            { selected = null },
            {
                model.autoPlay = freeFilmHit(open)
                model.screen = "watch"
            },
            {
                model.url = open.details
                actions.analyze()
            }
        )
        return
    }

    val current = films
    val adultOk = Adult.allowed(context)
    val visible = current?.filter { film ->
        !Parental.blockedText(context, film.title + " " + film.description) && (adultOk || !sensitiveFilm(film))
    }
    val shown = if (visible == null) {
        emptyList()
    } else if (query.isBlank()) {
        visible
    } else {
        visible.filter { it.title.contains(query.trim(), ignoreCase = true) }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MenuButton(model)
            Text("Films", color = InkMain, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { TvState.open = true }) { Text("TV en direct", fontWeight = FontWeight.Bold) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { OfficialState.open = true }, modifier = Modifier.weight(1f)) { Text("Officielles", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = { TrendsState.open = true }, modifier = Modifier.weight(1f)) { Text("Populaires", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = { AnimeState.open = true }, modifier = Modifier.weight(1f)) { Text("Animés", fontWeight = FontWeight.Bold) }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Rechercher un film") },
            modifier = Modifier.fillMaxWidth()
        )
        if (current == null) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (failed) {
                    Text("Les films sont momentanément indisponibles.", color = InkSoft, textAlign = TextAlign.Center)
                    OutlinedButton(onClick = { attempt += 1 }) { Text("Réessayer", fontWeight = FontWeight.Bold) }
                } else {
                    CircularProgressIndicator(color = InkSoft)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = FloatingBarSpace + 24.dp)
            ) {
                if (shown.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("Aucun film trouvé.", color = InkSoft)
                    }
                }
                items(shown, key = { it.id }) { film ->
                    FreeFilmTile(film) { selected = film }
                }
            }
        }
    }
}

@Composable
private fun FreeFilmTile(film: FreeFilm, onClick: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, film.poster) {
        value = if (film.poster.isEmpty()) null else loadThumb(film.poster)
    }
    Column(Modifier.fillMaxWidth().clickable { onClick() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Navy)) {
            val image = bitmap
            if (image != null) {
                Image(bitmap = image, contentDescription = film.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    film.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp)
                )
            }
        }
        Text(film.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (film.year > 0) Text(film.year.toString(), color = InkSoft, fontSize = 12.sp)
    }
}

@Composable
private fun FreeFilmPage(film: FreeFilm, onBack: () -> Unit, onPlay: () -> Unit, onDownload: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, film.poster) {
        value = if (film.poster.isEmpty()) null else loadThumb(film.poster)
    }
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
                Image(bitmap = image, contentDescription = film.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(film.title, color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text(
            (if (film.year > 0) film.year.toString() + " · " else "") + "Internet Archive",
            color = InkSoft,
            fontSize = 13.sp
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onPlay,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Navy)
            ) { Text("Lire", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = onDownload, modifier = Modifier.weight(1f)) { Text("Télécharger", fontWeight = FontWeight.Bold) }
        }
        if (film.description.isNotEmpty()) {
            Text(film.description, color = InkSoft, fontSize = 15.sp, modifier = Modifier.fillMaxWidth())
        }
    }
}
