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
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TMDB_API = "https://pdl-backend.vercel.app/api/tmdb?path="
private const val TMDB_IMAGE = "https://image.tmdb.org/t/p/w342"

object TrendsState {
    var open by mutableStateOf(false)
}

private class Trend(
    val id: Int,
    val series: Boolean,
    val title: String,
    val year: String,
    val overview: String,
    val poster: String
)

private object TrendsCache {
    var movies: List<Trend>? = null
    var series: List<Trend>? = null
}

private fun loadTrends(series: Boolean): List<Trend> {
    val kind = if (series) "tv" else "movie"
    val array = JSONObject(Sources.get(TMDB_API + "trending/" + kind + "/week", "Films")).getJSONArray("results")
    val out = ArrayList<Trend>()
    for (index in 0 until array.length()) {
        val item = array.getJSONObject(index)
        val title = item.optString(if (series) "name" else "title").trim()
        val id = item.optInt("id", 0)
        if (title.isEmpty() || id == 0) continue
        val date = item.optString(if (series) "first_air_date" else "release_date")
        val poster = if (item.isNull("poster_path")) "" else item.optString("poster_path")
        out.add(
            Trend(
                id,
                series,
                title,
                date.take(4),
                item.optString("overview").trim(),
                if (poster.isEmpty()) "" else TMDB_IMAGE + poster
            )
        )
    }
    return out
}

private fun userCountry(): String = java.util.Locale.getDefault().country.ifEmpty { "FR" }

private fun providerNames(entry: JSONObject, key: String): String {
    val array = entry.optJSONArray(key) ?: return ""
    val names = ArrayList<String>()
    for (index in 0 until array.length()) {
        val name = array.getJSONObject(index).optString("provider_name")
        if (name.isNotEmpty()) names.add(name)
    }
    return names.joinToString(", ")
}

private fun trendOpen(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
    }
}

private fun loadProviders(trend: Trend): Pair<String, String> {
    val kind = if (trend.series) "tv" else "movie"
    val body = JSONObject(Sources.get(TMDB_API + kind + "/" + trend.id + "/watch/providers", "Films"))
    val entry = body.optJSONObject("results")?.optJSONObject(userCountry()) ?: return Pair("", "")
    val lines = ArrayList<String>()
    val labels = listOf(
        "flatrate" to "Abonnement : ",
        "free" to "Gratuit : ",
        "ads" to "Avec publicité : ",
        "rent" to "Location : ",
        "buy" to "Achat : "
    )
    labels.forEach { (key, label) ->
        val names = providerNames(entry, key)
        if (names.isNotEmpty()) lines.add(label + names)
    }
    return Pair(entry.optString("link"), lines.joinToString("\n"))
}

@Composable
fun TrendsScreen(model: AppModel) {
    val context = LocalContext.current
    var series by remember { mutableStateOf(false) }
    var movies by remember { mutableStateOf(TrendsCache.movies) }
    var shows by remember { mutableStateOf(TrendsCache.series) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<Trend?>(null) }

    BackHandler(selected == null) { TrendsState.open = false }
    BackHandler(selected != null) { selected = null }

    LaunchedEffect(series, attempt) {
        val have = if (series) shows else movies
        if (have == null) {
            failed = false
            val loaded = withContext(Dispatchers.IO) {
                try {
                    loadTrends(series)
                } catch (e: Exception) {
                    null
                }
            }
            if (loaded == null) {
                failed = true
            } else if (series) {
                TrendsCache.series = loaded
                shows = loaded
            } else {
                TrendsCache.movies = loaded
                movies = loaded
            }
        }
    }

    val open = selected
    if (open != null) {
        TrendPage(open) { selected = null }
        return
    }

    val current = if (series) shows else movies
    val shown = current?.filter { !Parental.blockedText(context, it.title + " " + it.overview) } ?: emptyList()

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour") { TrendsState.open = false }
            Text("Populaires", color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrendTab("Films", !series, Modifier.weight(1f)) { series = false }
            TrendTab("Séries", series, Modifier.weight(1f)) { series = true }
        }
        if (current == null) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (failed) {
                    Text("La liste est momentanément indisponible.", color = InkSoft, textAlign = TextAlign.Center)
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
                items(shown, key = { it.id }) { trend ->
                    TrendTile(trend) { selected = trend }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                        color = InkSoft,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TrendTab(label: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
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
private fun TrendTile(trend: Trend, onClick: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, trend.poster) {
        value = if (trend.poster.isEmpty()) null else loadThumb(trend.poster)
    }
    Column(Modifier.fillMaxWidth().clickable { onClick() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp)).background(Navy)) {
            val image = bitmap
            if (image != null) {
                Image(bitmap = image, contentDescription = trend.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    trend.title,
                    color = InkMain,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp)
                )
            }
        }
        Text(trend.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (trend.year.isNotEmpty()) Text(trend.year, color = InkSoft, fontSize = 12.sp)
    }
}

@Composable
private fun TrendPage(trend: Trend, onBack: () -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, trend.poster) {
        value = if (trend.poster.isEmpty()) null else loadThumb(trend.poster)
    }
    val info by produceState(Triple(false, false, Pair("", "")), trend.id, trend.series) {
        val found = withContext(Dispatchers.IO) {
            try {
                loadProviders(trend)
            } catch (e: Exception) {
                null
            }
        }
        value = Triple(true, found != null, found ?: Pair("", ""))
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
                Image(bitmap = image, contentDescription = trend.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(trend.title, color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text(
            (if (trend.year.isNotEmpty()) trend.year + " · " else "") + (if (trend.series) "Série" else "Film"),
            color = InkSoft,
            fontSize = 13.sp
        )
        if (trend.overview.isNotEmpty()) {
            Text(trend.overview, color = InkSoft, fontSize = 15.sp, modifier = Modifier.fillMaxWidth())
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Où regarder légalement", color = InkMain, fontWeight = FontWeight.Bold)
            if (!info.first) {
                CircularProgressIndicator(color = InkSoft)
            } else if (!info.second) {
                Text("Indisponible pour l'instant.", color = InkSoft, fontSize = 14.sp)
            } else if (info.third.second.isEmpty()) {
                Text("Aucune offre légale connue pour ton pays (" + userCountry() + ").", color = InkSoft, fontSize = 14.sp)
            } else {
                Text(info.third.second, color = InkSoft, fontSize = 14.sp)
            }
            if (info.third.second.isNotEmpty()) OutlinedButton(
                onClick = {
                    val link = info.third.first.ifEmpty { "https://www.themoviedb.org/" + (if (trend.series) "tv" else "movie") + "/" + trend.id + "/watch" }
                    trendOpen(context, link)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Ouvrir la page pour regarder", fontWeight = FontWeight.Bold) }
            Text("Disponibilité : données JustWatch, via TMDB.", color = InkSoft, fontSize = 11.sp)
        }
    }
}
