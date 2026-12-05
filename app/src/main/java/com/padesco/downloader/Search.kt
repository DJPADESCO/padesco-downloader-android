package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Hit(val title: String, val url: String, val note: String, val image: String?, val embed: String)

object Finder {
    val sources = listOf("youtube" to "YouTube", "soundcloud" to "SoundCloud", "archive" to "Internet Archive")

    fun search(source: String, query: String): List<Hit> =
        if (source == "archive") archive(query) else Tube.search(source == "soundcloud", query)

    private fun archive(query: String): List<Hit> {
        val words = query.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
        if (words.isEmpty()) return emptyList()
        val terms = URLEncoder.encode("($words) AND mediatype:(movies OR audio)", "UTF-8")
        val address = "https://archive.org/advancedsearch.php?q=$terms&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=mediatype&rows=25&output=json"
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 20000
        try {
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            val docs = JSONObject(text).getJSONObject("response").getJSONArray("docs")
            return (0 until docs.length()).map { index ->
                val doc = docs.getJSONObject(index)
                val id = doc.getString("identifier")
                Hit(
                    doc.optString("title", id),
                    "https://archive.org/details/$id",
                    if (doc.optString("mediatype") == "audio") "Audio" else "Vidéo",
                    "https://archive.org/services/img/$id",
                    "https://archive.org/embed/$id"
                )
            }
        } finally {
            connection.disconnect()
        }
    }
}

@Composable
fun ResultsScreen(model: AppModel, onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(model.query, model.source) {
        val key = model.source + "|" + model.query
        if (model.searched == key) return@LaunchedEffect
        model.hits = emptyList()
        model.searchNote = ""
        model.searching = true
        try {
            val found = withContext(Dispatchers.IO) { Finder.search(model.source, model.query) }
            model.hits = found
            model.searched = key
            if (found.isEmpty()) model.searchNote = "Aucun résultat. Essaie d'autres mots."
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            model.searchNote = Errors.explain(context, e)
        } catch (e: LinkageError) {
            model.searchNote = "La recherche n'est pas disponible sur ce téléphone."
        }
        model.searching = false
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TopBar(model.query) { onBack() }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Finder.sources.forEach { (value, label) ->
                FilterChip(selected = model.source == value, onClick = { model.source = value }, label = { Text(label, maxLines = 1, softWrap = false) })
            }
        }
        Text("Touche un résultat pour le voir avant de télécharger. Télécharge seulement ce que tu as le droit de prendre.", color = Sky, fontSize = 13.sp)
        if (model.searching) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Sky, trackColor = NavyLight)
        if (model.searchNote.isNotEmpty()) Text(model.searchNote, color = Alert)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(model.hits) { hit ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        model.hit = hit
                        model.screen = "sample"
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Thumbnail(hit.image, Modifier.width(120.dp).height(70.dp))
                    Column(Modifier.weight(1f)) {
                        Text(hit.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(hit.note, color = Sky, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun SampleScreen(model: AppModel, onBack: () -> Unit, onChoose: (String) -> Unit) {
    val hit = model.hit ?: return
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(12.dp)) { TopBar("Aperçu") { onBack() } }
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(0.dp)).background(Color.Black)) {
            Browser(hit.embed)
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(hit.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 3)
            Text(hit.note, color = Sky, fontSize = 13.sp)
            Button(onClick = { onChoose(hit.url) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Choisir le format et télécharger")
            }
        }
    }
}
