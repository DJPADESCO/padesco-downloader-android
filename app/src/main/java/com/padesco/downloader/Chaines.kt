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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val OFFICIAL_URL = "https://pdl-backend.vercel.app/youtube.json"

object OfficialState {
    var open by mutableStateOf(false)
}

private class OfficialVideo(
    val id: String,
    val title: String,
    val channel: String,
    val seconds: Int,
    val thumb: String
)

private object OfficialCache {
    var list: List<OfficialVideo>? = null
}

private fun loadOfficial(): List<OfficialVideo> {
    val array = JSONObject(Sources.get(OFFICIAL_URL, "Films")).getJSONArray("videos")
    val out = ArrayList<OfficialVideo>()
    for (index in 0 until array.length()) {
        val item = array.getJSONObject(index)
        if (item.optString("kind") != "film") continue
        val id = item.optString("id")
        if (id.isEmpty()) continue
        val thumb = item.optString("thumb").ifEmpty { "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg" }
        out.add(OfficialVideo(id, item.optString("title", id), item.optString("channelName"), item.optInt("seconds", 0), thumb))
    }
    return out.distinctBy { it.id }
}

private fun officialHit(video: OfficialVideo): Hit = Hit(
    video.title,
    "https://www.youtube.com/watch?v=" + video.id,
    video.channel,
    video.thumb,
    "",
    false,
    "YouTube",
    -1L,
    "",
    true
)

private fun lengthText(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return if (hours > 0) hours.toString() + " h " + minutes.toString().padStart(2, '0') else minutes.toString() + " min"
}

@Composable
fun OfficialScreen(model: AppModel) {
    val context = LocalContext.current
    var videos by remember { mutableStateOf(OfficialCache.list) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }

    BackHandler { OfficialState.open = false }

    LaunchedEffect(attempt) {
        if (videos == null) {
            failed = false
            val loaded = withContext(Dispatchers.IO) {
                try {
                    loadOfficial()
                } catch (e: Exception) {
                    null
                }
            }
            if (loaded == null) {
                failed = true
            } else {
                OfficialCache.list = loaded
                videos = loaded
            }
        }
    }

    val current = videos
    val needle = query.trim()
    val shown = current?.filter { video ->
        !Parental.blockedText(context, video.title + " " + video.channel) &&
            (needle.isEmpty() || video.title.contains(needle, ignoreCase = true) || video.channel.contains(needle, ignoreCase = true))
    } ?: emptyList()

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour") { OfficialState.open = false }
            Text("Chaînes officielles", color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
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
                    Text("Les chaînes sont momentanément indisponibles.", color = InkSoft, textAlign = TextAlign.Center)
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
                items(shown, key = { it.id }) { video ->
                    OfficialTile(video) {
                        model.autoPlay = officialHit(video)
                        model.screen = "watch"
                    }
                }
            }
        }
    }
}

@Composable
private fun OfficialTile(video: OfficialVideo, onClick: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, video.thumb) {
        value = loadThumb(video.thumb)
    }
    Column(Modifier.fillMaxWidth().clickable { onClick() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Navy)) {
            val image = bitmap
            if (image != null) {
                Image(bitmap = image, contentDescription = video.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(video.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(video.channel + " · " + lengthText(video.seconds), color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
