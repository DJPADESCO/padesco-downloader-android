package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Related {
    fun load(hit: Hit): List<Hit> {
        if (Sources.disabled(hit.source)) return emptyList()
        if (hit.source == "YouTube") {
            val list = Tube.related(hit.url)
            if (list.isNotEmpty()) return list.take(15).map { if (hit.watch) it.copy(watch = true) else it }
        }
        val query = hit.title.replace(Regex("[^\\p{L}\\p{N} ]"), " ").split(" ").filter { it.isNotBlank() }.take(4).joinToString(" ")
        if (query.isEmpty()) return emptyList()
        val search = Finder.sources.firstOrNull { it.first == hit.source }?.second ?: return emptyList()
        return search(query).filter { it.url != hit.url && it.audio == hit.audio }.take(15).map { if (hit.watch) it.copy(watch = true) else it }
    }
}

@Composable
fun RelatedPanel(modifier: Modifier) {
    val list = Playback.related
    val context = LocalContext.current
    if (list.isEmpty()) return
    Column(
        modifier.fillMaxWidth().background(Navy).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("À suivre", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Icon(
                Ic.down,
                contentDescription = "Masquer les recommandations",
                tint = Color.White,
                modifier = Modifier.size(36.dp).clickable { WatchPrefs.setRelated(context, false) }.padding(6.dp)
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list) { hit ->
                Row(
                    Modifier.fillMaxWidth().clickable { Playback.playHit(context, hit) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Thumbnail(hit.image, Modifier.width(120.dp).height(72.dp))
                    Column(Modifier.weight(1f)) {
                        Text(hit.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val line = hitStats(hit)
                        if (line.isNotEmpty()) Text(line, color = Sky, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
