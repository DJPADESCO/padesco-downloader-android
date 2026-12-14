package com.padesco.downloader

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val clockPattern = Regex("^\\d{1,2}(:\\d{2}){1,2}$")

private fun noteParts(hit: Hit): List<String> = hit.note.split(" · ").map { it.trim() }.filter { it.isNotEmpty() }

fun hitDuration(hit: Hit): String? = noteParts(hit).firstOrNull { clockPattern.matches(it) }

fun hitAuthor(hit: Hit): String = noteParts(hit).filter { it != hit.source && !clockPattern.matches(it) }.lastOrNull() ?: hit.source

fun hitSeconds(hit: Hit): Int? {
    val parts = hitDuration(hit)?.split(":")?.mapNotNull { it.toIntOrNull() } ?: return null
    return parts.fold(0) { total, value -> total * 60 + value }
}

@Composable
fun VideoCard(hit: Hit, model: AppModel, from: String) {
    val context = LocalContext.current
    val favorite = model.faves.any { it.url == hit.url }
    val locked = hit.watch || hit.source in Status.info.watchOnly
    var menu by remember { mutableStateOf(false) }
    val open = {
        model.hit = hit
        model.sampleFrom = from
        model.screen = "sample"
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(20.dp)).clickable { open() }) {
            Thumbnail(hit.image, Modifier.fillMaxSize())
            val length = hitDuration(hit)
            if (length != null) {
                Text(
                    length,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            if (hit.audio) {
                Text(
                    "Audio",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            if (!locked && !Kids.on) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(12.dp).size(42.dp).clip(CircleShape).background(Color(0xB3000000)).clickable { DownloadState.shared.value = hit.url },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Ic.download, contentDescription = "Télécharger", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Sky).clickable { open() }, contentAlignment = Alignment.Center) {
                Text(hitAuthor(hit).take(1).uppercase(), color = Navy, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Column(Modifier.weight(1f).clickable { open() }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(hit.title, color = InkMain, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val line = listOf(hitAuthor(hit), hitStats(hit)).filter { it.isNotEmpty() }.joinToString(" · ")
                if (line.isNotEmpty()) Text(line, color = InkSoft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box {
                Text(
                    "\u22EE",
                    color = InkMain,
                    fontSize = 22.sp,
                    modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(horizontal = 10.dp, vertical = 4.dp)
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (favorite) "Retirer des favoris" else "Ajouter aux favoris") },
                        onClick = {
                            menu = false
                            model.faves = Faves.toggle(context, hit)
                        }
                    )
                    if (!Kids.on) {
                        DropdownMenuItem(
                            text = { Text("Partager") },
                            onClick = {
                                menu = false
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, hit.title + "\n" + hit.url)
                                context.startActivity(Intent.createChooser(send, "Partager"))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FeedList(title: String, hits: List<Hit>, model: AppModel) {
    Column(verticalArrangement = Arrangement.spacedBy(26.dp)) {
        Text(title, color = InkMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        hits.forEach { VideoCard(it, model, "home") }
    }
}
