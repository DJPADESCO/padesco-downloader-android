@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.padesco.downloader

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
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
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ShortsFeed {
    var list by mutableStateOf<List<Hit>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf("")
    var position = 0
    var soundOff: Boolean? = null

    private val seen = HashSet<String>()
    private val spare = ArrayList<Hit>()
    private val warmed = HashSet<String>()
    private val streams = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()

    fun saving(context: Context): Boolean = context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getBoolean("shortsdata", true)

    private fun metered(context: Context): Boolean = try {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (e: Exception) {
        true
    }

    suspend fun load(context: Context, more: Boolean) {
        if (loading) return
        loading = true
        error = ""
        try {
            if (!more) {
                ShortsSources.reset()
                seen.clear()
                spare.clear()
                position = 0
            }
            ShortsSources.boost = ShortsMemory.queries(context, 4)
            var fresh = emptyList<Hit>()
            var failures = emptyMap<String, String>()
            var active = 0
            var tries = 0
            while (fresh.isEmpty() && tries < 3) {
                tries += 1
                val batch = ShortsSources.fetch()
                failures = batch.failures
                active = batch.active
                if (active == 0) break
                val usable = batch.hits.filter { !Parental.blockedHit(context, it.url, it.title) && seen.add(it.url) }
                val split = usable.partition { !ShortsMemory.hasSeen(context, it.url) }
                spare.addAll(split.second)
                fresh = split.first
            }
            if (fresh.isEmpty() && spare.isNotEmpty()) {
                fresh = spare.take(10)
                spare.removeAll(fresh.toSet())
            }
            list = if (more) list + fresh else fresh
            if (list.isEmpty()) {
                error = when {
                    active == 0 -> "Les sources vidéo sont indisponibles pour le moment."
                    !Errors.online(context) -> "Pas de connexion. Vérifie ton réseau puis réessaie."
                    failures.isNotEmpty() -> failures.values.first()
                    else -> "Aucun Short vertical trouvé pour l'instant."
                }
            }
        } finally {
            loading = false
        }
    }

    private fun cached(url: String): String? {
        val entry = streams[url] ?: return null
        if (System.currentTimeMillis() - entry.first > 1200000L) {
            streams.remove(url)
            return null
        }
        return entry.second
    }

    suspend fun resolve(context: Context, hit: Hit): String? {
        cached(hit.url)?.let { return it }
        val limit = if (saving(context)) 360 else 720
        val found = withContext(Dispatchers.IO) { Finder.stream(hit, limit) }
        if (found != null) {
            if (streams.size > 12) streams.clear()
            streams[hit.url] = System.currentTimeMillis() to found
        }
        return found
    }

    suspend fun prefetch(context: Context, hit: Hit) {
        try {
            val address = resolve(context, hit) ?: return
            if (saving(context) && metered(context)) return
            val first = synchronized(warmed) { warmed.add(address) }
            if (first) withContext(Dispatchers.IO) { ShortsCache.warm(context, address) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
        } catch (e: LinkageError) {
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsScreen(model: AppModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("padesco", Context.MODE_PRIVATE) }
    var muted by remember { mutableStateOf(ShortsFeed.soundOff ?: prefs.getBoolean("shortsmute", false)) }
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
            val pager = rememberPagerState(initialPage = ShortsFeed.position.coerceIn(0, list.size - 1)) { list.size }
            LaunchedEffect(pager.currentPage) { ShortsFeed.position = pager.currentPage }
            LaunchedEffect(pager.currentPage, list.size) {
                var tries = 0
                while (pager.currentPage >= ShortsFeed.list.size - 3 && tries < 3) {
                    val before = ShortsFeed.list.size
                    ShortsFeed.load(context, true)
                    if (ShortsFeed.list.size > before) break
                    tries += 1
                    delay(3000)
                }
            }
            LaunchedEffect(pager.currentPage, list.size) {
                list.getOrNull(pager.currentPage + 1)?.let { ShortsFeed.prefetch(context, it) }
                list.getOrNull(pager.currentPage + 2)?.let { ShortsFeed.prefetch(context, it) }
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
                        ShortsFeed.soundOff = muted
                    },
                    onEnded = { if (page + 1 < list.size) scope.launch { pager.animateScrollToPage(page + 1) } }
                )
            }
            if (pager.currentPage >= list.size - 1 && !ShortsFeed.loading) {
                TextButton(
                    onClick = { scope.launch { ShortsFeed.load(context, true) } },
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)
                ) { Text("Charger plus", color = Sky) }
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

    LaunchedEffect(active, hit.url) {
        if (active) ShortsMemory.markSeen(context, hit)
    }

    LaunchedEffect(active, hit.url, attempt) {
        if (active && address == null && problem.isEmpty()) {
            var reason = ""
            val found = try {
                ShortsFeed.resolve(context, hit)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                reason = Sources.sentence(hit.source, e)
                null
            } catch (e: LinkageError) {
                null
            }
            if (found != null) address = found else problem = reason.ifEmpty { "Lecture impossible pour cette vidéo." }
        }
    }

    LaunchedEffect(active, problem) {
        if (active && problem.isNotEmpty()) {
            delay(2500)
            onEnded()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val ready = address
        if (active && ready != null && problem.isEmpty()) {
            ShortPlayer(hit, ready, muted, loop, ShortsFeed.saving(context), onEnded) { problem = "Lecture impossible pour cette vidéo." }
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
            Round(if (liked) Ic.heartFull else Ic.heart, if (liked) "Retirer des favoris" else "Ajouter aux favoris", Color(0x99000000), if (liked) Color(0xFFFF5C7A) else Color.White) {
                model.faves = Faves.toggle(context, hit)
                ShortsMemory.record(context, hit, if (liked) -3.0 else 3.0)
            }
            Round(Ic.download, "Télécharger", Color(0x99000000)) {
                DownloadState.shared.value = hit.url
                ShortsMemory.record(context, hit, 2.0)
            }
            Round(Ic.share, "Partager", Color(0x99000000)) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, hit.title + "\n" + hit.url)
                context.startActivity(Intent.createChooser(send, "Partager"))
                ShortsMemory.record(context, hit, 2.0)
            }
            Round(if (muted) Ic.volumeOff else Ic.sound, if (muted) "Activer le son" else "Couper le son", Color(0x99000000)) { onMute() }
        }
    }
}

@Composable
private fun ShortPlayer(hit: Hit, url: String, muted: Boolean, loop: Boolean, saving: Boolean, onEnded: () -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var paused by remember(url) { mutableStateOf(false) }
    var loading by remember(url) { mutableStateOf(true) }
    var progress by remember(url) { mutableStateOf(0f) }
    var lacking by remember(url) { mutableStateOf(false) }
    var tried by remember(url) { mutableStateOf(false) }
    var silent by remember(url) { mutableStateOf(false) }
    val factory = remember { ShortsCache.factory(context) }
    val player = remember(url) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .build()
            .apply {
                if (saving) trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(854, 854).build()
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

            override fun onTracksChanged(tracks: Tracks) {
                val video = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO }
                val sound = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
                lacking = video && !sound
                if (sound) silent = false
                if (video && !sound && tried) silent = true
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
    LaunchedEffect(lacking) {
        if (!lacking || tried) return@LaunchedEffect
        tried = true
        val extra = withContext(Dispatchers.IO) {
            if (hit.source == "YouTube" || hit.source == "PeerTube") Tube.stream(hit.url, true) else null
        }
        if (extra == null) {
            silent = true
            return@LaunchedEffect
        }
        val maker = DefaultMediaSourceFactory(factory)
        val merged = MergingMediaSource(
            maker.createMediaSource(MediaItem.fromUri(Uri.parse(url))),
            maker.createMediaSource(MediaItem.fromUri(Uri.parse(extra)))
        )
        player.setMediaSource(merged, player.currentPosition)
        player.prepare()
        player.playWhenReady = !paused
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
        if (silent) {
            Text(
                "Cette vidéo n'a pas de son",
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp).background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        if (paused) Icon(Ic.play, contentDescription = "Lecture", tint = Color(0xCCFFFFFF), modifier = Modifier.size(72.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
            color = Color.White,
            trackColor = Color(0x33FFFFFF)
        )
    }
}
