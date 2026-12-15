package com.padesco.downloader

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Icon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
internal val Orange = Color(0xFFFFAC2E)
internal val Danger = Color(0xFFC62828)
internal val Selected = Color(0xFFE3EBFF)

class AppModel {
    private var saved: String? = null
    private var savedTrail: List<String> = emptyList()
    private val tabNames = listOf("download", "films", "games", "me")
    private val insideTabs = listOf("home", "films", "download", "games", "me", "library", "settings", "privacy")
    var autoPlay by mutableStateOf<Hit?>(null)
    private var shown by mutableStateOf("home")
    private val trail = ArrayList<String>()
    var screen: String
        get() = shown
        set(raw) {
            var value = raw
            if (raw == "sample") {
                val picked = hit
                if (picked != null && !Kids.on) {
                    autoPlay = picked
                    value = "watch"
                }
            }
            if (value == "home" && saved != null && shown in tabNames) {
                val back = saved
                saved = null
                trail.clear()
                trail.addAll(savedTrail)
                shown = back ?: "home"
                return
            }
            if (value in tabNames && shown !in insideTabs) {
                saved = shown
                savedTrail = ArrayList(trail)
            }
            if (value == shown) return
            if (value == "home") {
                trail.clear()
            } else if (trail.lastOrNull() == value) {
                trail.removeAt(trail.lastIndex)
            } else {
                trail.add(shown)
                if (trail.size > 30) trail.removeAt(0)
            }
            shown = value
        }

    fun goBack() {
        val now = shown
        if (now == "download" || now == "games" || now == "films" || now == "me") {
            screen = "home"
            return
        }
        val before = trail.removeLastOrNull()
        shown = before ?: (if (now == "library" || now == "settings") "me" else "home")
        if (shown == "home") trail.clear()
    }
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
    var askUpdate by mutableStateOf(false)
    var tier by mutableStateOf(Tier("milieu de gamme", 720))
    var release by mutableStateOf<Release?>(null)
    var apk by mutableStateOf<java.io.File?>(null)
    var updatePercent by mutableStateOf<Int?>(null)
    var files by mutableStateOf<List<Item>>(emptyList())
    var filter by mutableStateOf("video")
    var playing by mutableStateOf<List<Item>>(emptyList())
    var start by mutableStateOf(0)
    var parts by mutableStateOf(true)
    var found by mutableStateOf("")
    var seconds by mutableStateOf(0.0)
    var finished by mutableStateOf(false)
    var voice by mutableStateOf(true)
    var effects by mutableStateOf(true)
    var recents by mutableStateOf<List<Recent>>(emptyList())
    var updateNote by mutableStateOf("")
    var updateWaiting by mutableStateOf(false)
    var query by mutableStateOf("")
    var kind by mutableStateOf("all")
    var webUrl by mutableStateOf("")
    var webFrom by mutableStateOf("home")
    var guide by mutableStateOf(false)
    var watchFrom by mutableStateOf("library")
    var wifiOnly by mutableStateOf(false)
    var faves by mutableStateOf<List<Hit>>(emptyList())
    var alerts by mutableStateOf(true)
    var news by mutableStateOf(true)
    var recheck: (() -> Unit)? = null
    var cancelAnalyze: (() -> Unit)? = null
    var parental by mutableStateOf(false)
    var searched by mutableStateOf("")
    var searching by mutableStateOf(false)
    var searchNote by mutableStateOf("")
    var sourceNote by mutableStateOf("")
    var hits by mutableStateOf<List<Hit>>(emptyList())
    var hit by mutableStateOf<Hit?>(null)
    var sampleFrom by mutableStateOf("results")
    var phone by mutableStateOf(false)
    var drawer by mutableStateOf(false)

    fun openWeb(address: String) {
        if (Kids.on && !Kids.allowsWeb(address)) {
            message = "Navigateur désactivé en mode Kids."
            return
        }
        webUrl = address
        webFrom = screen
        screen = "web"
    }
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
    val play: () -> Unit,
    val mode: (String) -> Unit,
    val install: () -> Unit,
    val files: () -> Unit,
    val recent: (String) -> Unit,
    val clearRecents: () -> Unit,
    val shareApp: () -> Unit,
    val voice: (Boolean) -> Unit,
    val effects: (Boolean) -> Unit,
    val notifications: () -> Unit,
    val parts: (Boolean) -> Unit,
    val update: () -> Unit,
    val battery: () -> Unit,
    val resume: () -> Unit,
    val ignore: () -> Unit,
    val checkUpdate: () -> Unit,
    val settings: () -> Unit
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

fun recommendations(media: Media, pro: Boolean, tier: Tier): List<Rec> {
    if (media.type == "playlist") {
        val quality = if (pro) null else tier.height
        return listOf(
            Rec(
                "Vidéos · " + (if (pro) "original" else "MP4 ${tier.height}p"),
                if (pro) "Meilleure qualité de chaque vidéo" else "Adapté à ton téléphone",
                Choice("video", quality, if (pro) "original" else "mp4"),
                null
            ),
            Rec("Audios · MP3 192 kbit/s", "Idéal pour la musique", Choice("audio", null, "mp3", "192"), null)
        )
    }
    if (media.type != "video") return emptyList()
    val format = if (pro) "original" else "mp4"
    val label = if (pro) "original" else "MP4"
    fun side(row: QualityRow) = if (row.width > 0) minOf(row.width, row.height) else row.height
    fun video(row: QualityRow, note: String) =
        Rec("Vidéo $label · ${side(row)}p", note, Choice("video", row.height, format), row.size)
    val best = media.rows.firstOrNull()
    val fit = media.rows.firstOrNull { side(it) <= tier.height } ?: media.rows.lastOrNull()
    val list = ArrayList<Rec>()
    if (pro && best != null) list.add(video(best, "Meilleure qualité disponible"))
    if (fit != null && (!pro || fit != best)) list.add(video(fit, "Adapté à ton téléphone (${tier.name})"))
    if (!pro) {
        if (best != null && best != fit) {
            val heavy = side(best) > 1080
            list.add(
                Rec(
                    "Qualité maximale · ${side(best)}p",
                    if (heavy) "Fichier très lourd. Certains téléphones ne peuvent pas lire cette vidéo." else "Meilleure qualité, fichier plus lourd",
                    Choice("video", best.height, format),
                    best.size
                )
            )
        }
        val light = media.rows.firstOrNull { fit != null && side(it) < side(fit) && side(it) <= 480 }
        if (light != null) list.add(video(light, "Économise ta connexion et ton espace"))
    }
    if (media.hasAudio) {
        list.add(Rec("Audio MP3 · 192 kbit/s", "Musique et podcasts, compatible partout", Choice("audio", null, "mp3", "192"), media.audioSize))
        list.add(Rec("Audio M4A · qualité d'origine", "Sans conversion, sans perte de qualité", Choice("audio", null, "m4a"), media.audioSize))
    }
    return list
}

fun defaultChoice(media: Media, pro: Boolean, tier: Tier): Choice =
    recommendations(media, pro, tier).firstOrNull()?.choice ?: initialChoice(media, pro)

fun describe(status: DownloadStatus): String {
    if (status.quiet >= 20) return "Aucune donnée depuis ${status.quiet} s"
    if (status.percent <= 0f && status.received <= 0L) return status.message
    val parts = ArrayList<String>()
    parts.add("${status.percent.toInt()} %")
    if (status.total > 0) parts.add("${formatSize(status.received)} sur ${formatSize(status.total)}")
    if (status.speed > 0) parts.add("${formatSize(status.speed)}/s")
    return parts.joinToString(" · ")
}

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
                    labelColor = Navy,
                    selectedContainerColor = Orange,
                    selectedLabelColor = Navy
                )
            )
        }
    }
}

private val thumbCache = android.util.LruCache<String, ImageBitmap>(100)

suspend fun loadThumb(url: String): ImageBitmap? {
    thumbCache.get(url)?.let { return it }
    return withContext(Dispatchers.IO) {
        try {
            if (!UrlGuard.isPublic(url)) {
                null
            } else {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                val options = BitmapFactory.Options()
                options.inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                connection.inputStream.use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }?.also { thumbCache.put(url, it) }
            }
        } catch (e: Exception) {
            null
        }
    }
}

@Composable
fun Thumbnail(url: String?, modifier: Modifier) {
    val bitmap by produceState<ImageBitmap?>(url?.let { thumbCache.get(it) }, url) {
        value = if (url == null) null else loadThumb(url)
    }
    Box(
        modifier = modifier.clip(RoundedCornerShape(16.dp)).background(InkTile),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(bitmap = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Ic.video, contentDescription = null, tint = InkSoft, modifier = Modifier.size(34.dp))
        }
    }
}

@Composable
fun Logo() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(52.dp))
        Text("PDL", color = InkMain, fontSize = 26.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Header(actions: Actions) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Logo()
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.clip(RoundedCornerShape(22.dp)).background(Navy).clickable { actions.settings() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Ic.settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text("Réglages", color = Color.White)
        }
    }
}

@Composable
fun UpdateBanner(model: AppModel, running: Boolean, actions: Actions) {
    val release = model.release ?: return
    val percent = model.updatePercent
    Row(
        Modifier.fillMaxWidth().background(Orange)
            .clickable(enabled = percent == null && !running) { actions.install() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Ic.download, contentDescription = null, tint = Navy, modifier = Modifier.size(20.dp))
        Text(
            when {
                percent != null && model.updateWaiting -> "En attente de la connexion · $percent %"
                percent != null -> "Mise à jour : $percent %"
                model.apk != null -> "PDL ${release.version} est prêt : touche pour installer"
                else -> "Nouvelle version ${release.version} : touche pour mettre à jour"
            },
            color = Navy,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun UpdateCard(model: AppModel, running: Boolean, actions: Actions) {
    val release = model.release ?: return
    val percent = model.updatePercent
    val size = if (release.light) release.deltaSize else release.size
    Panel {
        Text("PDL ${release.version} est disponible", color = Navy, fontWeight = FontWeight.Bold)
        if (size > 0) {
            Text((if (release.light) "Mise à jour légère · " else "") + formatSize(size), color = Grey, fontSize = 13.sp)
        }
        if (percent != null) {
            Text(
                if (model.updateWaiting) "En attente de la connexion · $percent %" else "Téléchargement : $percent %",
                color = Navy,
                fontWeight = FontWeight.Bold
            )
            LinearProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth().height(12.dp),
                color = Orange,
                trackColor = Selected
            )
            Text("La reprise est automatique.", color = Grey, fontSize = 13.sp)
        } else {
            Button(onClick = actions.install, enabled = !running) {
                Text(if (model.apk != null) "Installer" else "Mettre à jour")
            }
        }
    }
}

@Composable
fun Panel(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(model: AppModel, status: DownloadStatus, optimized: Boolean, actions: Actions) {
    val running = status.state == "running"
    val waiting by DownloadState.queue.collectAsState()
    val canAnalyze = model.ready && !model.analyzing
    val scroll = rememberScrollState()
    val parallax = motionEnabled(LocalContext.current)
    val appContext = LocalContext.current
    val stoppedWhy = remember(model.interrupted) { if (model.interrupted) Stopped.why(appContext) else "" }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MenuButton(model)
        OutlinedTextField(
            value = model.url,
            onValueChange = { model.url = it },
            placeholder = { Text("Lien ou titre", color = Grey) },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (canAnalyze && model.url.isNotBlank()) actions.analyze() }),
            leadingIcon = { Icon(Ic.search, contentDescription = null, tint = InkSoft) },
            trailingIcon = {
                Box(Modifier.padding(end = 6.dp)) {
                    if (model.url.isEmpty()) {
                        Round(Ic.paste, "Coller", Orange, Navy) { actions.paste() }
                    } else {
                        Round(Ic.close, "Effacer") { model.url = "" }
                    }
                }
            },
            modifier = Modifier.weight(1f).tourTarget("home.url")
        )
        }
        HomeSuggestions(model, actions)
        if (model.url.isNotBlank()) {
            Button(
                onClick = { actions.analyze() },
                enabled = canAnalyze,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Ic.download, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                Text(
                    when {
                        model.analyzing -> "Analyse..."
                        model.url.trim().startsWith("http") -> "Voir les formats"
                        else -> "Chercher"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        DiscoverChips()
        HomeCards(model, actions)

        if (model.analyzing || model.engineBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Orange, trackColor = InkTile)
        }
        if (model.analyzing && model.found.isNotEmpty()) Text(model.found, color = InkMain)
        if (model.engine.isNotEmpty()) Text(model.engine, color = InkSoft, fontSize = 14.sp)
        if (model.message.isNotEmpty()) Text(model.message, color = Danger, fontWeight = FontWeight.Bold)
        if (!Kids.on && model.message.isNotEmpty() && model.url.trim().startsWith("http", ignoreCase = true)) {
            PdlLinkButton(onClick = { model.openWeb(model.url.trim()) }) {
                Text("Ouvrir la page pour trouver la vidéo", color = InkMain)
            }
        }

        if (model.interrupted) {
            Panel {
                Text("Le téléchargement s'est arrêté avant la fin.", color = Navy, fontWeight = FontWeight.Bold)
                if (stoppedWhy.isNotEmpty()) Text(stoppedWhy, color = Navy, fontSize = 14.sp)
                Text("Appuie sur Reprendre pour continuer là où il s'est arrêté.", color = Navy, fontSize = 14.sp)
                if (optimized) {
                    Text(
                        "Désactive l'optimisation de la batterie pour PDL pour qu'il continue en arrière-plan.",
                        color = Navy,
                        fontSize = 14.sp
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (optimized) Button(onClick = actions.battery) { Text("Batterie") }
                    Button(onClick = actions.resume) { Text("Reprendre") }
                    PdlLinkButton(onClick = actions.ignore) { Text("Ignorer") }
                }
            }
        }

        if (status.state != "idle") {
            val summary = when (status.state) {
                "running" -> "Téléchargement en cours · ${status.percent.toInt()} %" + (if (waiting.isNotEmpty()) " · ${waiting.size} en attente" else "")
                "done" -> "Dernier téléchargement terminé"
                "stopped" -> "Téléchargement arrêté"
                else -> "Dernier téléchargement échoué"
            }
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(summary, color = Navy, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Button(onClick = actions.showProgress) { Text("Voir") }
                }
            }
        }

        DiscoverRows(model)

        if (model.recents.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Récents", color = InkMain, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                PdlLinkButton(onClick = actions.clearRecents) { Text("Effacer", color = InkMain) }
            }
            model.recents.forEachIndexed { position, item ->
                Rise(minOf(position, 6)) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { actions.recent(item.url) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(InkTile),
                            contentAlignment = Alignment.Center
                        ) { Icon(Ic.download, contentDescription = null, tint = InkSoft, modifier = Modifier.size(22.dp)) }
                        Column(Modifier.weight(1f)) {
                            Text(item.title, color = InkMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(siteName(item.url), color = InkSoft, fontSize = 13.sp)
                        }
                        Icon(Ic.next, contentDescription = null, tint = InkSoft, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
    ToTop(scroll)
}

@Composable
fun RecCard(rec: Rec, selected: Boolean, recommended: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFFFFF1D6) else Color.White),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 0.dp else 2.dp),
        border = BorderStroke(2.dp, if (selected) Orange else Color.Transparent),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onClick() }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (recommended) Text("RECOMMANDÉ", color = Navy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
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
    val enabled = model.ready && !model.preparing
    val recs = recommendations(current, pro, model.tier)
    val context = LocalContext.current
    var previous by remember(current) { mutableStateOf(model.choice) }
    LaunchedEffect(current) { Sfx.play("formats") }
    LaunchedEffect(model.choice) {
        if (model.choice != previous) {
            Voice.say(context, Bonus.spoken(current, previous, model.choice))
            previous = model.choice
        }
    }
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
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Round(Ic.back, "Retour") { actions.back() }

        if (current.type != "file") {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clickable { actions.play() }) {
                Thumbnail(current.thumbnail, Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000)),
                    contentAlignment = Alignment.Center
                ) { Icon(Ic.play, contentDescription = "Aperçu", tint = Color.White, modifier = Modifier.size(24.dp)) }
            }
        }
        if (current.type == "file") {
            PdlLinkButton(onClick = actions.play) {
                Icon(Ic.play, contentDescription = null, tint = InkMain, modifier = Modifier.padding(end = 8.dp).size(16.dp))
                Text("Aperçu", color = InkMain)
            }
        }
        Text(current.title, color = InkMain, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(summary, color = InkSoft, fontSize = 14.sp)
        Text("Analysé en %.1f s".format(model.seconds), color = InkSoft, fontSize = 12.sp)

        if (recs.isNotEmpty()) {
            Text("Choisis ton format", color = InkMain, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            recs.forEachIndexed { index, rec ->
                Appear(index, side = true) {
                    RecCard(rec, rec.choice == model.choice, index == 0, enabled) { model.choice = rec.choice }
                }
            }
        }

        if (current.type == "playlist") {
            Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PdlLinkButton(onClick = { model.picked = current.entries.indices.toSet() }) { Text("Tout sélectionner") }
                        PdlLinkButton(onClick = { model.picked = emptySet() }) { Text("Tout désélectionner") }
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
            PdlLinkButton(onClick = { model.moreOptions = !model.moreOptions }) {
                Text(if (model.moreOptions) "Moins d'options" else "Plus d'options", color = InkMain)
            }
        }
        if (showOptions) {
            Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OptionsBody(current, pro, model.choice, enabled) { model.choice = it }
                }
            }
        }

        if (model.message.isNotEmpty()) {
            Text(model.message, color = Danger, fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = actions.download,
            enabled = model.ready && !model.preparing && (current.type != "playlist" || model.picked.isNotEmpty()),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Text(
                when {
                    model.preparing -> "Vérification..."
                    running -> "Ajouter à la file d'attente"
                    current.type == "playlist" -> "Télécharger la sélection"
                    else -> "Télécharger"
                }
            )
        }
        if (running) {
            PdlLinkButton(onClick = actions.showProgress) {
                Text("Un téléchargement est en cours : voir", color = InkMain)
            }
        }
    }
}

@Composable
fun ProgressScreen(model: AppModel, status: DownloadStatus, actions: Actions) {
    val request = model.lastRequest
    val stage = stageOf(status)
    var before by remember { mutableStateOf(if (status.percent <= 0f) "" else status.state) }
    LaunchedEffect(status.state) {
        if (status.state != before) {
            if (status.state == "running") Sfx.play("dive")
            if (status.state == "done") Sfx.play("done")
            before = status.state
        }
    }
    val steps = listOf("Démarrage", "Téléchargement", "Traitement du fichier", "Terminé")
    val headline = when (status.state) {
        "running" -> when (stage) {
            0 -> "Le téléchargement démarre..."
            1 -> "Téléchargement en cours · ${status.percent.toInt()} %"
            else -> "Traitement du fichier..."
        }
        "done" -> "Terminé"
        "stopped" -> "Téléchargement arrêté"
        else -> "Échec du téléchargement"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Round(Ic.back, "Accueil") { actions.back() }
        if (request != null) {
            if (request.media.type == "video" && request.media.thumbnail != null) {
                Thumbnail(request.media.thumbnail, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            }
            Text(request.media.title, color = InkMain, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    headline,
                    color = if (status.state == "error") Danger else Navy,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
                if (status.state == "running") {
                    DownloadStage(status, status.percent <= 0f || stage == 2)
                    Text(describe(status), color = if (status.quiet >= 20) Danger else Navy, fontWeight = FontWeight.Bold)
                    if (!NotificationManagerCompat.from(LocalContext.current).areNotificationsEnabled()) {
                        PdlLinkButton(onClick = actions.notifications) { Text("Activer les notifications") }
                    }
                    steps.forEachIndexed { index, name ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (index < stage) Ic.check else if (index == stage) Ic.dot else Ic.circle,
                                contentDescription = null,
                                tint = if (index <= stage) Navy else Grey,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                name,
                                color = if (index <= stage) Navy else Grey,
                                fontWeight = if (index == stage) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                    Button(onClick = actions.stop) { Text("Arrêter") }
                }
                if (status.state == "done") {
                    Finale()
                    Text("Enregistré dans : ${status.message}", color = Navy, fontSize = 14.sp)
                    Button(onClick = actions.files, modifier = Modifier.fillMaxWidth()) { Text("Voir dans Mes fichiers") }
                    Button(onClick = actions.newDownload, modifier = Modifier.fillMaxWidth()) { Text("Nouveau téléchargement") }
                }
                if (status.state == "stopped" || status.state == "error") {
                    if (status.state == "error") Text(status.message, color = Danger, fontSize = 14.sp)
                    Button(onClick = actions.retry, modifier = Modifier.fillMaxWidth()) { Text("Réessayer et reprendre") }
                    PdlLinkButton(onClick = actions.newDownload) { Text("Nouveau lien") }
                }
            }
        }
        Text(
            "Tu peux quitter l'application : le téléchargement continue en arrière-plan.",
            color = InkSoft,
            fontSize = 13.sp
        )
    }
}
