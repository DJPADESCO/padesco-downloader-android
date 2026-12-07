@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.padesco.downloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Flux des Shorts de l'application principale (séparé de celui de PDL Kids).
// Vidéos verticales courtes (60 s maximum) trouvées par recherche, filtrées par le contrôle parental.
object ShortsFeed {
    var list by mutableStateOf<List<Hit>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf("")

    private val queries = listOf(
        "humour africain shorts", "football shorts", "danse afrobeats shorts", "astuce shorts",
        "comédie shorts", "cuisine rapide shorts", "sport shorts", "voyage shorts", "animaux shorts", "musique shorts"
    )
    private var used = mutableSetOf<String>()

    suspend fun load(context: Context, more: Boolean) {
        if (loading) return
        if (Sources.off("youtube")) {
            error = "Cette source est indisponible pour le moment."
            return
        }
        loading = true
        error = ""
        try {
            if (used.size >= queries.size) used = mutableSetOf()
            val picks = queries.filter { it !in used }.shuffled().take(2)
            used.addAll(picks)
            var failure = ""
            val found = withContext(Dispatchers.IO) {
                picks.flatMap { query ->
                    try {
                        Tube.search("YouTube", query, 61L)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failure = Sources.sentence("YouTube", e)
                        emptyList()
                    } catch (e: LinkageError) {
                        emptyList()
                    }
                }
            }
            val known = list.map { it.url }.toSet()
            val fresh = found
                .filter { it.url !in known && !Parental.blockedHit(context, it.url, it.title) }
                .distinctBy { it.url }
                .shuffled()
            list = if (more) list + fresh else fresh
            if (list.isEmpty()) {
                error = when {
                    !Errors.online(context) -> "Pas de connexion. Vérifie ton réseau puis réessaie."
                    failure.isNotEmpty() -> failure
                    else -> "Aucun Short trouvé pour l'instant."
                }
            }
        } finally {
            loading = false
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsScreen(model: AppModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("padesco", Context.MODE_PRIVATE) }
    var muted by remember { mutableStateOf(prefs.getBoolean("shortsmute", false)) }
    val list = ShortsFeed.list
    LaunchedEffect(Unit) { if (ShortsFeed.list.isEmpty()) ShortsFeed.load(context, false) }

    Box(Modifier.fillMaxSize().background(Color.Black).tourTarget("shorts.pager")) {
        if (list.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
            ) {
                if (ShortsFeed.loading) {
                    CircularProgressIndicator(color = Sky)
                    Text("Chargement des Shorts...", color = Color.White)
                } else {
                    Icon(Ic.shorts, contentDescription = null, tint = Sky, modifier = Modifier.size(48.dp))
                    Text(ShortsFeed.error.ifEmpty { "Aucun Short pour l'instant." }, color = Color.White, textAlign = TextAlign.Center)
                    Button(onClick = { scope.launch { ShortsFeed.load(context, false) } }) { Text("Réessayer") }
                }
            }
        } else {
            val pager = rememberPagerState { list.size }
            LaunchedEffect(pager.currentPage, list.size) {
                if (pager.currentPage >= list.size - 2) ShortsFeed.load(context, true)
            }
            VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                val hit = list[page]
                ShortPage(
                    hit = hit,
                    active = pager.currentPage == page,
                    muted = muted,
                    model = model,
                    onMute = {
                        muted = !muted
                        prefs.edit().putBoolean("shortsmute", muted).apply()
                    },
                    onEnded = { if (page + 1 < list.size) scope.launch { pager.animateScrollToPage(page + 1) } }
                )
            }
        }
        Row(
            Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MenuButton(model)
            Text("Shorts", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ShortPage(hit: Hit, active: Boolean, muted: Boolean, model: AppModel, onMute: () -> Unit, onEnded: () -> Unit) {
    val context = LocalContext.current
    var address by remember(hit.url) { mutableStateOf<String?>(null) }
    var problem by remember(hit.url) { mutableStateOf("") }
    var attempt by remember(hit.url) { mutableStateOf(0) }
    val loop = !context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getBoolean("shortsnext", true)

    LaunchedEffect(active, hit.url, attempt) {
        if (active && address == null && problem.isEmpty()) {
            var reason = ""
            val found = withContext(Dispatchers.IO) {
                try {
                    Finder.stream(hit)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    reason = Sources.sentence(hit.source, e)
                    null
                } catch (e: LinkageError) {
                    null
                }
            }
            if (found != null) address = found else problem = reason.ifEmpty { "Lecture impossible pour cette vidéo." }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val ready = address
        if (active && ready != null && problem.isEmpty()) {
            ShortPlayer(ready, muted, loop, onEnded) { problem = "Lecture impossible pour cette vidéo." }
        } else {
            Thumbnail(hit.image, Modifier.fillMaxSize())
            if (problem.isNotEmpty()) {
                Column(
                    Modifier.align(Alignment.Center).background(Color(0xCC000000)).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(problem, color = Color.White, textAlign = TextAlign.Center)
                    TextButton(onClick = {
                        address = null
                        problem = ""
                        attempt += 1
                    }) { Text("Réessayer", color = Sky) }
                }
            } else if (active) {
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Sky)
            }
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x66000000)).padding(start = 14.dp, end = 80.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(hit.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(hit.note, color = Sky, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val liked = model.faves.any { it.url == hit.url }
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).tourTarget("shorts.actions"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Round(if (liked) Ic.heartFull else Ic.heart, if (liked) "Retirer des favoris" else "Ajouter aux favoris", Color(0x99000000), if (liked) Orange else Color.White) {
                model.faves = Faves.toggle(context, hit)
            }
            Round(Ic.download, "Télécharger", Color(0x99000000)) { DownloadState.shared.value = hit.url }
            Round(Ic.share, "Partager", Color(0x99000000)) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, hit.title + "\n" + hit.url)
                context.startActivity(Intent.createChooser(send, "Partager"))
            }
            Round(if (muted) Ic.volumeOff else Ic.sound, if (muted) "Activer le son" else "Couper le son", Color(0x99000000)) { onMute() }
        }
    }
}

@Composable
private fun ShortPlayer(url: String, muted: Boolean, loop: Boolean, onEnded: () -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var paused by remember(url) { mutableStateOf(false) }
    var loading by remember(url) { mutableStateOf(true) }
    var progress by remember(url) { mutableStateOf(0f) }
    val player = remember(url) {
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10000)
            .setReadTimeoutMs(15000)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(url)))
                prepare()
                playWhenReady = true
            }
    }
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    LaunchedEffect(player, loop) { player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    LaunchedEffect(player, paused) { player.playWhenReady = !paused }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                loading = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_ENDED) onEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                onError()
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
            if (event == Lifecycle.Event.ON_START && !paused) player.play()
        }
        player.addListener(listener)
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player) {
        while (true) {
            val total = player.duration
            progress = if (total > 0L) (player.currentPosition.toFloat() / total).coerceIn(0f, 1f) else 0f
            delay(250)
        }
    }
    Box(
        Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { paused = !paused },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { PlayerView(it).apply { useController = false } },
            update = { it.player = player },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize()
        )
        if (loading) CircularProgressIndicator(color = Sky)
        if (paused) Icon(Ic.play, contentDescription = "Lecture", tint = Color(0xCCFFFFFF), modifier = Modifier.size(72.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
            color = Color.White,
            trackColor = Color(0x33FFFFFF)
        )
    }
}
