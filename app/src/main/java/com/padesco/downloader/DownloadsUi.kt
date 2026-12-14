package com.padesco.downloader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun kindLabel(request: JobRequest): String {
    val choice = request.choice
    val head = when {
        request.media.type == "playlist" -> "Liste · ${request.urls?.size ?: request.media.entries.size} éléments"
        choice.kind == "audio" -> "Audio"
        choice.kind == "image" -> "Image"
        choice.kind == "file" -> "Fichier"
        else -> "Vidéo"
    }
    val quality = if (choice.kind == "video") choice.quality?.let { "${it}p" } else null
    val format = if (choice.kind == "file") null else if (choice.format == "original") "Qualité d'origine" else choice.format.uppercase()
    return listOfNotNull(head, quality, format).joinToString(" · ")
}

@Composable
private fun DlCard(item: DlItem, model: AppModel) {
    val context = LocalContext.current
    val status = item.status()
    val thumbnail = item.request.media.thumbnail
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (thumbnail != null && item.request.choice.kind != "file") {
                Thumbnail(thumbnail, Modifier.width(96.dp).aspectRatio(16f / 9f))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(item.request.media.title, color = Navy, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(kindLabel(item.request), color = Grey, fontSize = 12.sp)
            }
        }
        when (item.state) {
            "running" -> {
                if (item.percent > 0f) {
                    LinearProgressIndicator(
                        progress = { (item.percent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp),
                        color = Orange,
                        trackColor = Selected
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(8.dp), color = Orange, trackColor = Selected)
                }
                val line = if (stageOf(status) == 2) item.label else describe(status)
                Text(line, color = if (item.quiet >= 20) Danger else Navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (item.speed > 0 && item.total > item.received) {
                    val seconds = (item.total - item.received) / item.speed
                    Text("Reste environ ${formatDuration(seconds.toDouble())}", color = Grey, fontSize = 12.sp)
                }
            }
            "queued" -> Text("En attente", color = Grey, fontSize = 13.sp)
            "done" -> Text("Terminé · ${item.result}", color = Navy, fontSize = 13.sp)
            "stopped" -> Text("Arrêté · tu peux reprendre là où il s'est arrêté", color = Grey, fontSize = 13.sp)
            else -> Text(item.result, color = Danger, fontSize = 13.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (item.state) {
                "running", "queued" -> OutlinedButton(onClick = { DownloadHub.stop(item.id) }) { Text("Arrêter", color = Navy) }
                "done" -> {
                    Button(onClick = {
                        model.filter = when (item.request.choice.kind) {
                            "audio" -> "audio"
                            "image" -> "image"
                            "file" -> "file"
                            else -> "video"
                        }
                        model.screen = "library"
                    }) { Text("Mes fichiers") }
                    OutlinedButton(onClick = { DownloadHub.remove(item.id) }) { Text("Retirer", color = Navy) }
                }
                else -> {
                    Button(onClick = { DownloadHub.resume(context, item.id) }) { Text("Reprendre") }
                    OutlinedButton(onClick = { DownloadHub.remove(item.id) }) { Text("Retirer", color = Navy) }
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(model: AppModel, actions: Actions) {
    val items by DownloadHub.items.collectAsState()
    val limit by DownloadHub.limit.collectAsState()
    val fast by DownloadHub.fast.collectAsState()
    val context = LocalContext.current
    val doneCount = items.count { it.state == "done" }
    var seen by remember { mutableStateOf(doneCount) }
    LaunchedEffect(doneCount) {
        if (doneCount > seen) Sfx.play("done")
        seen = doneCount
    }
    if (items.isEmpty()) {
        IdleDownloads(model)
        return
    }
    val order = listOf("running", "queued", "stopped", "error", "done")
    val sorted = order.flatMap { state ->
        val part = items.filter { it.state == state }
        if (state == "done") part.reversed() else part
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MenuButton(model)
            Text("Téléchargements", color = InkMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Panel {
            Chips("Téléchargements en même temps", (1..6).map { it.toString() to it.toString() }, limit.toString(), true) {
                DownloadHub.setLimit(context, it.toInt())
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Téléchargement plus rapide", color = Navy, fontWeight = FontWeight.Bold)
                    Text("Utilise plus de connexions pour chaque fichier. Certains sites peuvent le limiter.", color = Grey, fontSize = 12.sp)
                }
                Switch(checked = fast, onCheckedChange = { DownloadHub.setFast(context, it) })
            }
        }
        sorted.forEach { item -> DlCard(item, model) }
        if (doneCount > 0) {
            PdlLinkButton(onClick = { DownloadHub.clear(setOf("done")) }) { Text("Effacer les terminés", color = InkMain) }
        }
    }
}
