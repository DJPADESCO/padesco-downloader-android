package com.padesco.downloader

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Navy = Color(0xFF0A1330)
internal val NavyLight = Color(0xFF12276B)
internal val Blue = Color(0xFF1F4FE0)
internal val Sky = Color(0xFF8FB3FF)
internal val Light = Color(0xFFF3F6FD)
internal val Grey = Color(0xFF5A6788)
internal val Alert = Color(0xFFFF9C9C)
internal val Orange = Color(0xFFFF7A1A)
internal val Danger = Color(0xFFC62828)
internal val Selected = Color(0xFFE3EBFF)

class AppModel {
    var screen by mutableStateOf("home")
    var mode by mutableStateOf("simple")
    var url by mutableStateOf("")
    var media by mutableStateOf<Media?>(null)
    var choice by mutableStateOf(Choice())
    var picked by mutableStateOf<Set<Int>>(emptySet())
    var analyzing by mutableStateOf(false)
    var preparing by mutableStateOf(false)
    var message by mutableStateOf("")
    var engine by mutableStateOf("")
    var engineBusy by mutableStateOf(false)
    var ready by mutableStateOf(false)
    var warnings by mutableStateOf<List<String>?>(null)
    var pendingRequest by mutableStateOf<JobRequest?>(null)
    var lastRequest by mutableStateOf<JobRequest?>(null)
    var interrupted by mutableStateOf(false)
    var moreOptions by mutableStateOf(false)
}

class Actions(
    val analyze: () -> Unit,
    val paste: () -> Unit,
    val download: () -> Unit,
    val retry: () -> Unit,
    val stop: () -> Unit,
    val back: () -> Unit,
    val showProgress: () -> Unit,
    val newDownload: () -> Unit,
    val openLink: () -> Unit,
    val update: () -> Unit,
    val battery: () -> Unit,
    val resume: () -> Unit,
    val ignore: () -> Unit
)

data class Rec(val title: String, val note: String, val choice: Choice, val size: Long?)

fun formatSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0) return "taille inconnue"
    if (bytes < 1048576) return "%.1f Ko".format(bytes / 1024.0)
    return "%.1f Mo".format(bytes / 1048576.0)
}

fun formatDuration(seconds: Double): String {
    val total = seconds.toLong()
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val rest = (total % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}

fun defaults(kind: String, media: Media, pro: Boolean): Choice = when (kind) {
    "video" -> Choice("video", media.qualities.firstOrNull(), if (pro) "original" else "mp4")
    "audio" -> Choice("audio", null, if (pro) "original" else "mp3", if (pro) "320" else "192")
    else -> Choice(kind, null, "original")
}

fun initialChoice(media: Media, pro: Boolean): Choice = when (media.type) {
    "video" -> defaults(if (media.qualities.isNotEmpty()) "video" else "audio", media, pro)
    "file" -> Choice(if (media.mime.startsWith("image/")) "image" else "file", null, "original")
    else -> defaults("video", media, pro)
}

fun recommendations(media: Media, pro: Boolean): List<Rec> {
    if (media.type == "playlist") {
        return listOf(
            Rec("Vidéos · " + (if (pro) "original" else "MP4"), "Meilleure qualité de chaque vidéo", Choice("video", null, if (pro) "original" else "mp4"), null),
            Rec("Audios · MP3 192 kbit/s", "Idéal pour la musique", Choice("audio", null, "mp3", "192"), null)
        )
    }
    if (media.type != "video") return emptyList()
    val format = if (pro) "original" else "mp4"
    val label = if (pro) "original" else "MP4"
    val list = ArrayList<Rec>()
    val best = media.rows.firstOrNull()
    if (best != null) {
        list.add(Rec("Vidéo $label · ${best.height}p", "Meilleure qualité disponible", Choice("video", best.height, format), best.size))
    }
    val light = media.rows.firstOrNull { it.height <= 720 && it.height != best?.height }
    if (light != null) {
        list.add(Rec("Vidéo $label · ${light.height}p", "Plus léger, idéal pour le téléphone", Choice("video", light.height, format), light.size))
    }
    if (media.hasAudio) {
        list.add(Rec("Audio MP3 · 192 kbit/s", "Musique et podcasts, compatible partout", Choice("audio", null, "mp3", "192"), media.audioSize))
        list.add(Rec("Audio M4A · qualité d'origine", "Sans conversion, sans perte de qualité", Choice("audio", null, "m4a"), media.audioSize))
    }
    return list
}

fun defaultChoice(media: Media, pro: Boolean): Choice =
    recommendations(media, pro).firstOrNull()?.choice ?: initialChoice(media, pro)

fun stageOf(status: DownloadStatus): Int = when {
    status.state == "done" -> 3
    status.message.startsWith("Traitement") || status.message.startsWith("Conversion") -> 2
    status.message.startsWith("Téléchargement") -> 1
    else -> 0
}

@Composable
fun Meta(text: String) {
    Text(text, color = Grey, fontSize = 14.sp)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(title: String, options: List<Pair<String, String>>, selected: String, enabled: Boolean, onPick: (String) -> Unit) {
    Text(title, color = Navy, fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                enabled = enabled,
                onClick = { onPick(value) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.White,
                    labelColor = Blue,
                    selectedContainerColor = Blue,
                    selectedLabelColor = Color.White
                )
            )
        }
    }
}

@Composable
fun Thumbnail(url: String?, modifier: Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, url) {
        value = if (url == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    if (!UrlGuard.isPublic(url)) {
                        null
                    } else {
                        val connection = URL(url).openConnection() as HttpURLConnection
                        connection.connectTimeout = 10000
                        connection.readTimeout = 15000
                        connection.inputStream.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
                    }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    Box(
        modifier = modifier.clip(RoundedCornerShape(14.dp)).background(NavyLight),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text("▶", color = Sky, fontSize = 32.sp)
        }
    }
}

@Composable
fun Logo() {
    Text(
        buildAnnotatedString {
            append("P")
            withStyle(SpanStyle(color = Orange)) { append(".") }
        },
        color = Color.White,
        fontSize = 40.sp,
        fontWeight = FontWeight.Bold
    )
    Text("PADESCO Downloader", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Tabs(model: AppModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("simple" to "Simple", "pro" to "Pro").forEach { (value, label) ->
            val selected = model.mode == value
            Button(
                onClick = {
                    model.mode = value
                    model.media?.let { model.choice = defaultChoice(it, value == "pro") }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Blue else Light,
                    contentColor = if (selected) Color.White else Blue
                )
            ) { Text(label) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(model: AppModel, status: DownloadStatus, optimized: Boolean, actions: Actions) {
    val running = status.state == "running"
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Logo()
        Text("Colle un lien : vidéo, audio, image ou fichier.", color = Sky)

        if (model.engine.isNotEmpty()) {
            Text(model.engine, color = Sky, fontSize = 14.sp)
        }
        if (model.engineBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Sky, trackColor = NavyLight)
        }

        if (model.interrupted) {
            Card(colors = CardDefaults.cardColors(containerColor = Light), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Android a arrêté le téléchargement.", color = Navy, fontWeight = FontWeight.Bold)
                    if (optimized) {
                        Text(
                            "Désactive l'optimisation de la batterie pour PADESCO Downloader pour qu'il continue en arrière-plan.",
                            color = Navy,
                            fontSize = 14.sp
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (optimized) Button(onClick = actions.battery) { Text("Batterie") }
                        Button(onClick = actions.resume) { Text("Reprendre") }
                        TextButton(onClick = actions.ignore) { Text("Ignorer") }
                    }
                }
            }
        }

        Tabs(model)

        if (model.mode == "pro") {
            Card(colors = CardDefaults.cardColors(containerColor = Light), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Espace réservé aux DJ, vidéastes et graphistes. Les fichiers en haute qualité prennent beaucoup d'espace. Si ce n'est pas ton cas, utilise le mode Simple.",
                    color = Navy,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        OutlinedTextField(
            value = model.url,
            onValueChange = { model.url = it },
            label = { Text("Lien") },
            singleLine = true,
            trailingIcon = {
                if (model.url.isNotEmpty()) {
                    TextButton(onClick = { model.url = "" }) { Text("✕", color = Sky) }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = actions.paste, enabled = !running) { Text("Coller") }
            Button(
                onClick = actions.analyze,
                enabled = model.ready && !model.analyzing && !running && model.url.isNotBlank(),
                modifier = Modifier.weight(1f)
            ) { Text(if (model.analyzing) "Analyse..." else "Analyser") }
        }

        if (model.analyzing) {
            Text("Analyse du lien...", color = Sky, fontSize = 14.sp)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Sky, trackColor = NavyLight)
        }
        if (model.message.isNotEmpty()) {
            Text(model.message, color = Alert, fontWeight = FontWeight.Bold)
        }

        if (status.state != "idle") {
            val summary = when (status.state) {
                "running" -> "Téléchargement en cours · ${status.percent.toInt()} %"
                "done" -> "Dernier téléchargement terminé"
                "stopped" -> "Téléchargement arrêté"
                else -> "Dernier téléchargement échoué"
            }
            Card(colors = CardDefaults.cardColors(containerColor = Light), modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(summary, color = Navy, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Button(onClick = actions.showProgress) { Text("Voir") }
                }
            }
        }

        TextButton(onClick = actions.update, enabled = model.ready && !running) {
            Text("Un téléchargement échoue ? Mettre à jour le moteur", color = Sky, fontSize = 13.sp)
        }
        Text("© 2026 Padesco Digital Studio · Tous droits réservés", color = Sky, fontSize = 12.sp)
    }
}

@Composable
fun RecCard(rec: Rec, selected: Boolean, recommended: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = if (selected) Selected else Color.White),
        border = BorderStroke(2.dp, if (selected) Blue else Color.Transparent),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onClick() }
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (recommended) Text("RECOMMANDÉ", color = Orange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(rec.title, color = Navy, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(rec.note, color = Grey, fontSize = 13.sp)
            if (rec.size != null) Text("Taille estimée : ${formatSize(rec.size)}", color = Grey, fontSize = 13.sp)
        }
    }
}

@Composable
fun OptionsBody(current: Media, pro: Boolean, choice: Choice, enabled: Boolean, onChoice: (Choice) -> Unit) {
    val imageFormats = listOf("original" to "Original", "jpg" to "JPG", "png" to "PNG")
    val audioNames = listOf("original", "mp3", "m4a", "aac", "opus", "vorbis", "flac", "wav")
    val audioFormats = audioNames.map { name ->
        name to (if (name == "original") "Original" else if (name == "vorbis") "OGG" else name.uppercase())
    }
    val bitrates = listOf("128", "192", "320").map { it to "$it kbit/s" }

    when (current.type) {
        "file" -> {
            if (choice.kind == "image" && pro) {
                Chips("Format", imageFormats, choice.format, enabled) { onChoice(choice.copy(format = it)) }
            }
        }
        "playlist" -> {
            Chips("Type", listOf("video" to "Vidéo", "audio" to "Audio"), choice.kind, enabled) {
                onChoice(defaults(it, current, pro))
            }
            if (choice.kind == "video") {
                Chips(
                    "Qualité maximale",
                    listOf("max" to "Maximale", "1080" to "1080p", "720" to "720p", "480" to "480p"),
                    choice.quality?.toString() ?: "max",
                    enabled
                ) { onChoice(choice.copy(quality = it.toIntOrNull())) }
                Chips(
                    "Format",
                    listOf("original" to "Original", "mp4" to "MP4", "mkv" to "MKV"),
                    choice.format,
                    enabled
                ) { onChoice(choice.copy(format = it)) }
            } else {
                val shown = audioFormats.filter { it.first in listOf("original", "mp3", "m4a", "opus", "flac") }
                Chips("Format", shown, choice.format, enabled) { onChoice(choice.copy(format = it)) }
                if (choice.format == "mp3") {
                    Chips("Débit", bitrates, choice.bitrate, enabled) { onChoice(choice.copy(bitrate = it)) }
                }
            }
        }
        else -> {
            val kinds = ArrayList<Pair<String, String>>()
            if (current.qualities.isNotEmpty()) kinds.add("video" to "Vidéo")
            if (current.hasAudio) kinds.add("audio" to "Audio")
            if (pro && current.thumbnail != null) kinds.add("image" to "Image")
            Chips("Type", kinds, choice.kind, enabled) { onChoice(defaults(it, current, pro)) }
            if (choice.kind == "video") {
                Chips(
                    "Qualité",
                    current.qualities.map { it.toString() to "${it}p" },
                    choice.quality?.toString() ?: "",
                    enabled
                ) { onChoice(choice.copy(quality = it.toIntOrNull())) }
                if (pro) {
                    val row = current.rows.firstOrNull { it.height == choice.quality }
                    if (row != null) {
                        val parts = listOfNotNull(
                            row.fps?.let { "${Math.round(it)} images/s" },
                            row.codec,
                            row.bitrate?.let { "${Math.round(it)} kbit/s" },
                            "poids estimé : ${formatSize(row.size)}"
                        )
                        Meta(parts.joinToString(" · "))
                    }
                }
                Chips(
                    "Format",
                    listOf("original" to "Original", "mp4" to "MP4", "mkv" to "MKV", "avi" to "AVI"),
                    choice.format,
                    enabled
                ) { onChoice(choice.copy(format = it)) }
            }
            if (choice.kind == "audio") {
                if (pro) {
                    val source = listOfNotNull(
                        current.audioCodec,
                        current.audioBitrate?.let { "${Math.round(it)} kbit/s" }
                    )
                    if (source.isNotEmpty()) Meta("Source : ${source.joinToString(" · ")}")
                }
                Chips("Format", audioFormats, choice.format, enabled) { onChoice(choice.copy(format = it)) }
                if (choice.format == "mp3") {
                    Chips("Débit", bitrates, choice.bitrate, enabled) { onChoice(choice.copy(bitrate = it)) }
                }
            }
            if (choice.kind == "image") {
                Chips("Format", imageFormats, choice.format, enabled) { onChoice(choice.copy(format = it)) }
            }
            if (pro) {
                Meta("On ne peut pas dépasser la qualité de la source. Convertir en WAV, FLAC ou PNG alourdit le fichier sans l'améliorer.")
            }
        }
    }
}

@Composable
fun ResultScreen(model: AppModel, status: DownloadStatus, actions: Actions) {
    val current = model.media ?: return
    val pro = model.mode == "pro"
    val running = status.state == "running"
    val enabled = model.ready && !running && !model.preparing
    val recs = recommendations(current, pro)
    val summary = when (current.type) {
        "playlist" -> "${current.platform} · ${current.entries.size} éléments"
        "file" -> "${current.mime} · ${formatSize(current.size)}"
        else -> current.platform + (current.duration?.let { " · ${formatDuration(it)}" } ?: "")
    }
    val showOptions = when (current.type) {
        "file" -> pro && model.choice.kind == "image"
        else -> pro || model.moreOptions
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TextButton(onClick = actions.back) { Text("← Retour", color = Sky) }

        if (current.type != "file") {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clickable { actions.openLink() }) {
                Thumbnail(current.thumbnail, Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000)),
                    contentAlignment = Alignment.Center
                ) { Text("▶", color = Color.White, fontSize = 24.sp) }
            }
        }
        Text(current.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(summary, color = Sky, fontSize = 14.sp)

        if (recs.isNotEmpty()) {
            Text("Formats recommandés", color = Color.White, fontWeight = FontWeight.Bold)
            recs.forEachIndexed { index, rec ->
                RecCard(rec, rec.choice == model.choice, index == 0, enabled) { model.choice = rec.choice }
            }
        }

        if (current.type == "playlist") {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { model.picked = current.entries.indices.toSet() }) { Text("Tout sélectionner") }
                        TextButton(onClick = { model.picked = emptySet() }) { Text("Tout désélectionner") }
                    }
                    Meta("${model.picked.size} sélectionné(s) sur ${current.entries.size}")
                    current.entries.forEachIndexed { index, entry ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = index in model.picked,
                                onCheckedChange = { checked ->
                                    model.picked = if (checked) model.picked + index else model.picked - index
                                }
                            )
                            Text(entry.title, color = Navy, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        if (current.type != "file" && !pro) {
            TextButton(onClick = { model.moreOptions = !model.moreOptions }) {
                Text(if (model.moreOptions) "Moins d'options" else "Plus d'options", color = Sky)
            }
        }
        if (showOptions) {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OptionsBody(current, pro, model.choice, enabled) { model.choice = it }
                }
            }
        }

        if (model.message.isNotEmpty()) {
            Text(model.message, color = Alert, fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = actions.download,
            enabled = enabled && (current.type != "playlist" || model.picked.isNotEmpty()),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text(
                when {
                    model.preparing -> "Vérification..."
                    current.type == "playlist" -> "Télécharger la sélection"
                    else -> "Télécharger"
                }
            )
        }
        if (running) {
            TextButton(onClick = actions.showProgress) {
                Text("Un téléchargement est en cours : voir", color = Sky)
            }
        }
    }
}

@Composable
fun ProgressScreen(model: AppModel, status: DownloadStatus, actions: Actions) {
    val request = model.lastRequest
    val stage = stageOf(status)
    val steps = listOf("Démarrage", "Téléchargement", "Traitement du fichier", "Terminé")
    val headline = when (status.state) {
        "running" -> when (stage) {
            0 -> "Le téléchargement démarre..."
            1 -> "Téléchargement en cours · ${status.percent.toInt()} %"
            else -> "Traitement du fichier..."
        }
        "done" -> "Terminé ✓"
        "stopped" -> "Téléchargement arrêté"
        else -> "Échec du téléchargement"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TextButton(onClick = actions.back) { Text("← Accueil", color = Sky) }
        if (request != null) {
            if (request.media.type == "video" && request.media.thumbnail != null) {
                Thumbnail(request.media.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            }
            Text(request.media.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Card(colors = CardDefaults.cardColors(containerColor = Light), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    headline,
                    color = if (status.state == "error") Danger else Navy,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
                if (status.state == "running") {
                    if (stage == 1) {
                        LinearProgressIndicator(
                            progress = { status.percent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = Blue,
                            trackColor = Selected
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Blue, trackColor = Selected)
                    }
                    steps.forEachIndexed { index, name ->
                        val mark = if (index < stage) "✓" else if (index == stage) "●" else "○"
                        Text(
                            "$mark  $name",
                            color = if (index <= stage) Navy else Grey,
                            fontWeight = if (index == stage) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                    Button(onClick = actions.stop) { Text("Arrêter") }
                }
                if (status.state == "done") {
                    Text("Enregistré dans : ${status.message}", color = Navy, fontSize = 14.sp)
                    Button(onClick = actions.newDownload, modifier = Modifier.fillMaxWidth()) { Text("Nouveau téléchargement") }
                }
                if (status.state == "stopped" || status.state == "error") {
                    if (status.state == "error") Text(status.message, color = Danger, fontSize = 14.sp)
                    Button(onClick = actions.retry, modifier = Modifier.fillMaxWidth()) { Text("Réessayer et reprendre") }
                    TextButton(onClick = actions.newDownload) { Text("Nouveau lien") }
                }
            }
        }
        Text(
            "Tu peux quitter l'application : le téléchargement continue en arrière-plan.",
            color = Sky,
            fontSize = 13.sp
        )
    }
}
