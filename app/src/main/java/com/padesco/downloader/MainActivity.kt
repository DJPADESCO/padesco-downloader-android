package com.padesco.downloader

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Navy = Color(0xFF0A1330)
private val Blue = Color(0xFF1F4FE0)
private val Sky = Color(0xFF8FB3FF)
private val Light = Color(0xFFF3F6FD)
private val Grey = Color(0xFF5A6788)
private val Alert = Color(0xFFFF9C9C)
private val Orange = Color(0xFFFF7A1A)

class MainActivity : ComponentActivity() {
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val needed = ArrayList<String>()
        if (Build.VERSION.SDK_INT < 29) needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (needed.isNotEmpty()) permissions.launch(needed.toTypedArray())
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Navy, surface = Navy)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Navy) {
                    App()
                }
            }
        }
    }
}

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
fun ResultBody(
    current: Media,
    pro: Boolean,
    choice: Choice,
    enabled: Boolean,
    picked: Set<Int>,
    onChoice: (Choice) -> Unit,
    onPicked: (Set<Int>) -> Unit,
    onDownload: () -> Unit
) {
    val imageFormats = listOf("original" to "Original", "jpg" to "JPG", "png" to "PNG")
    val audioNames = listOf("original", "mp3", "m4a", "aac", "opus", "vorbis", "flac", "wav")
    val audioFormats = audioNames.map { name ->
        name to (if (name == "original") "Original" else if (name == "vorbis") "OGG" else name.uppercase())
    }
    val bitrates = listOf("128", "192", "320").map { it to "$it kbit/s" }

    when (current.type) {
        "file" -> {
            Meta("${current.mime} · ${formatSize(current.size)}")
            if (choice.kind == "image" && pro) {
                Chips("Format", imageFormats, choice.format, enabled) { onChoice(choice.copy(format = it)) }
            }
        }
        "playlist" -> {
            Meta("${current.platform} · ${current.entries.size} éléments")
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onPicked(current.entries.indices.toSet()) }) { Text("Tout sélectionner") }
                TextButton(onClick = { onPicked(emptySet()) }) { Text("Tout désélectionner") }
            }
            Meta("${picked.size} sélectionné(s) sur ${current.entries.size}")
            current.entries.forEachIndexed { index, entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = index in picked,
                        onCheckedChange = { checked -> onPicked(if (checked) picked + index else picked - index) }
                    )
                    Text(entry.title, color = Navy, fontSize = 14.sp)
                }
            }
        }
        else -> {
            val duration = current.duration?.let { " · ${formatDuration(it)}" } ?: ""
            Meta("${current.platform}$duration")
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
    Button(
        onClick = onDownload,
        enabled = enabled && (current.type != "playlist" || picked.isNotEmpty()),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (current.type == "playlist") "Télécharger la sélection" else "Télécharger")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val status by DownloadState.flow.collectAsState()
    var ready by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf("simple") }
    var url by remember { mutableStateOf("") }
    var media by remember { mutableStateOf<Media?>(null) }
    var choice by remember { mutableStateOf(Choice()) }
    var picked by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var analyzing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var warnings by remember { mutableStateOf<List<String>?>(null) }
    var pendingRequest by remember { mutableStateOf<JobRequest?>(null) }
    var lastRequest by remember { mutableStateOf<JobRequest?>(null) }
    var interrupted by remember {
        mutableStateOf(JobStore.wasInterrupted(context) && DownloadState.flow.value.state == "idle")
    }
    val running = status.state == "running"
    val power = context.getSystemService(PowerManager::class.java)
    val optimized = power != null && !power.isIgnoringBatteryOptimizations(context.packageName)

    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) { Engine.ensureInit(context) }
            ready = true
        } catch (e: Exception) {
            message = "Le moteur n'a pas pu démarrer : ${e.message}"
        }
    }

    fun startJob(request: JobRequest) {
        lastRequest = request
        interrupted = false
        message = ""
        DownloadState.pending = request
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
    }

    fun begin(request: JobRequest) {
        scope.launch {
            val prepared = withContext(Dispatchers.IO) { Engine.prepare(request) }
            if (prepared.error != null) {
                message = prepared.error
                return@launch
            }
            if (prepared.warnings.isNotEmpty()) {
                warnings = prepared.warnings
                pendingRequest = request
                return@launch
            }
            startJob(request)
        }
    }

    fun analyze() {
        val link = url.trim()
        scope.launch {
            analyzing = true
            message = ""
            media = null
            try {
                val result = withContext(Dispatchers.IO) { Engine.analyze(link) }
                media = result
                choice = initialChoice(result, mode == "pro")
                picked = result.entries.indices.toSet()
            } catch (e: Exception) {
                message = if (e is IllegalArgumentException) {
                    e.message ?: "Le lien n'est pas valide."
                } else {
                    "Contenu non pris en charge ou inaccessible."
                }
            } finally {
                analyzing = false
            }
        }
    }

    fun buildRequest(current: Media): JobRequest {
        val urls = if (current.type == "playlist") {
            current.entries.filterIndexed { index, _ -> index in picked }.map { it.url }
        } else {
            null
        }
        return JobRequest(url.trim(), current, choice, urls)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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
        Text("Colle un lien : vidéo, audio, image ou fichier.", color = Sky)

        if (interrupted) {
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
                        if (optimized) {
                            Button(onClick = {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }) { Text("Batterie") }
                        }
                        Button(onClick = { JobStore.last(context)?.let { startJob(it) } }) { Text("Reprendre") }
                        TextButton(onClick = {
                            JobStore.end(context)
                            interrupted = false
                        }) { Text("Ignorer") }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("simple" to "Simple", "pro" to "Pro").forEach { (value, label) ->
                val selected = mode == value
                Button(
                    onClick = {
                        mode = value
                        media?.let { choice = initialChoice(it, value == "pro") }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) Blue else Light,
                        contentColor = if (selected) Color.White else Blue
                    )
                ) { Text(label) }
            }
        }

        if (mode == "pro") {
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
            value = url,
            onValueChange = { url = it },
            label = { Text("Lien") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { clipboard.getText()?.text?.let { url = it.trim() } }, enabled = !running) {
                Text("Coller")
            }
            Button(
                onClick = { analyze() },
                enabled = ready && !analyzing && !running && url.isNotBlank()
            ) { Text(if (analyzing) "Analyse..." else "Analyser") }
        }

        if (!ready && message.isEmpty()) Text("Préparation du moteur...", color = Sky)
        if (message.isNotEmpty()) Text(message, color = Alert, fontWeight = FontWeight.Bold)

        media?.let { current ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(current.title, color = Navy, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    ResultBody(
                        current = current,
                        pro = mode == "pro",
                        choice = choice,
                        enabled = ready && !running,
                        picked = picked,
                        onChoice = { choice = it },
                        onPicked = { picked = it },
                        onDownload = { begin(buildRequest(current)) }
                    )
                }
            }
        }

        if (status.state != "idle") {
            Card(colors = CardDefaults.cardColors(containerColor = Light), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (status.state) {
                        "running" -> {
                            LinearProgressIndicator(progress = { status.percent / 100f }, modifier = Modifier.fillMaxWidth())
                            Text("${status.message} ${status.percent.toInt()} %", color = Navy)
                            Button(onClick = {
                                context.startService(
                                    Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_STOP)
                                )
                            }) { Text("Arrêter") }
                        }
                        "done" -> Text("Terminé : ${status.message}", color = Navy, fontWeight = FontWeight.Bold)
                        "stopped" -> {
                            Text(status.message, color = Navy)
                            lastRequest?.let { Button(onClick = { startJob(it) }) { Text("Reprendre") } }
                        }
                        else -> {
                            Text(status.message, color = Color(0xFFC62828), fontWeight = FontWeight.Bold)
                            lastRequest?.let { Button(onClick = { startJob(it) }) { Text("Réessayer et reprendre") } }
                        }
                    }
                }
            }
        }

        Text("© 2026 Padesco Digital Studio · Tous droits réservés", color = Sky, fontSize = 12.sp)
    }

    warnings?.let { list ->
        AlertDialog(
            onDismissRequest = {
                warnings = null
                pendingRequest = null
            },
            title = { Text("Attention") },
            text = { Column { list.forEach { Text(it) } } },
            confirmButton = {
                TextButton(onClick = {
                    val request = pendingRequest
                    warnings = null
                    pendingRequest = null
                    if (request != null) startJob(request)
                }) { Text("Continuer") }
            },
            dismissButton = {
                TextButton(onClick = {
                    warnings = null
                    pendingRequest = null
                }) { Text("Annuler") }
            }
        )
    }
}
