package com.padesco.downloader

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun WatchBelow(hit: Hit, modifier: Modifier) {
    val context = LocalContext.current
    val list = Playback.related
    LazyColumn(
        modifier.fillMaxWidth().background(Navy),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hit.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val line = hitStats(hit)
                Text(if (line.isNotEmpty()) hit.source + " · " + line else hit.note, color = Sky, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!Kids.on) {
                    Row(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(NavyLight).clickable {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, hit.title + "\n" + hit.url)
                            context.startActivity(Intent.createChooser(send, "Partager"))
                        }.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Ic.share, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("Partager", color = Color.White, fontSize = 14.sp)
                    }
                }
            }
        }
        if (WatchPrefs.related && list.isNotEmpty()) {
            item { Text("À suivre", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            items(list) { next ->
                Row(
                    Modifier.fillMaxWidth().clickable { Playback.playHit(context, next) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Thumbnail(next.image, Modifier.width(140.dp).height(80.dp))
                    Column(Modifier.weight(1f)) {
                        Text(next.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val extra = hitStats(next)
                        if (extra.isNotEmpty()) Text(extra, color = Sky, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun BoxScope.DownloadFab() {
    val hit = Playback.currentHit ?: return
    if (Kids.on || hit.watch || hit.source in Status.info.watchOnly) return
    var x by remember { mutableStateOf(0f) }
    var y by remember { mutableStateOf(0f) }
    val busy = Quiet.jobs.any { it.link == hit.url && it.state == "run" }
    Box(
        Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 28.dp)
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .shadow(8.dp, CircleShape)
            .size(62.dp)
            .clip(CircleShape)
            .background(Orange)
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    x += amount.x
                    y += amount.y
                }
            }
            .clickable { Quiet.analyze(hit.url, hit.title) },
        contentAlignment = Alignment.Center
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(28.dp), color = Navy, strokeWidth = 3.dp)
        } else {
            Icon(Ic.download, contentDescription = "Télécharger", tint = Navy, modifier = Modifier.size(30.dp))
        }
    }
}
