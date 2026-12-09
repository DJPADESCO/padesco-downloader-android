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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ShortsFeed {
    var list by mutableStateOf<List<Hit>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf("")
    var position = 0
    var soundOff: Boolean? = null
    var notice by mutableStateOf("")

    private var sessionStarted = false
    private val seen = HashSet<String>()
    private val spare = ArrayList<Hit>()
    private val pending = ArrayList<Hit>()
    private val hints = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val warmed = HashSet<String>()
    private val streams = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, ShortSource>>()

    fun saving(context: Context): Boolean = context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getBoolean("shortsdata", true)

    private fun metered(context: Context): Boolean = try {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (e: Exception) {
        true
    }

    private fun rank(context: Context, hits: List<Hit>, weak: Set<String>): List<Hit> {
        if (hits.size < 2) return hits
        val weights = ShortsMemory.weights(context)
        val tops = hits.groupBy { it.source }.mapValues { entry -> entry.value.maxOf { it.views } }
        val scored = hits.map { hit ->
            val creator = ShortsRank.creator(hit.note)
            val value = ShortsRank.score(
                ShortsRank.affinity(weights, ShortsRank.words(hit.title), creator),
                ShortsRank.popularity(hit.views, tops[hit.source] ?: -1L),
                ShortsRank.freshness(ShortsRank.ageDays(hit.date)),
                Math.random()
            )
            Triple(value, hit, creator)
        }.sortedByDescending { it.first }
        val spread = ShortsRank.spread(scored.map { it.third }).map { scored[it].second }
        return spread.sortedBy { if (it.source in weak) 1 else 0 }
    }

    private suspend fun admit(context: Context, want: Int): Int {
        var added = 0
        while (added < want && pending.isNotEmpty()) {
            val group = ArrayList<Hit>()
            while (group.size < 2 && pending.isNotEmpty()) group.add(pending.removeAt(0))
            val results = coroutineScope {
                group.map { hit -> async { hit to ShortsGate.validate(context, hit) } }.awaitAll()
            }
            for ((hit, good) in results) {
                if (good) {
                    list = list + hit
                    added += 1
                }
            }
        }
        return added
    }

    suspend fun load(context: Context, more: Boolean) {
        if (loading) return
        loading = true
        error = ""
        try {
            if (!sessionStarted) {
                sessionStarted = true
                ShortsMemory.startSession(context)
            }
            if (!more) {
                ShortsSources.reset()
                seen.clear()
                spare.clear()
                pending.clear()
                list = emptyList()
                position = 0
            }
            ShortsSources.boost = ShortsMemory.queries(context, 6)
            val weak = ShortsGate.weak(context, listOf("YouTube", "Dailymotion", "PeerTube")).filter { !Sources.disabled(it) }.toSet()
            ShortsSources.weak = weak
            notice = if (weak.isEmpty()) "" else weak.joinToString(", ") + (if (weak.size > 1) " répondent mal : placées en dernier." else " répond mal : placée en dernier.")
            var failures = emptyMap<String, String>()
            var active = 0
            var tries = 0
            var added = 0
            while (added < 3 && tries < 4) {
                if (pending.size < 3) {
                    tries += 1
                    val batch = ShortsSources.fetch()
                    failures = batch.failures
                    active = batch.active
                    if (active == 0) break
                    val usable = batch.hits.filter { !Parental.blockedHit(context, it.url, it.title) && seen.add(it.url) }
                    val kept = usable.map { it.url }.toHashSet()
                    batch.hits.filter { it.url !in kept }.forEach { ShortsStats.add(it.source, "filtered") }
                    ShortsStats.save(context)
                    val split = usable.partition { !ShortsMemory.hasSeen(context, it.url) }
                    spare.addAll(split.second)
                    pending.addAll(rank(context, split.first, weak))
                }
                added += admit(context, 3 - added)
            }
            if (added == 0 && spare.isNotEmpty()) {
                pending.addAll(spare.take(10))
                spare.removeAll(spare.take(10).toSet())
                added += admit(context, 3)
            }
            if (list.isEmpty()) {
                error = when {
                    active == 0 && tries > 0 -> "Les sources vidéo sont indisponibles pour le moment."
                    !Errors.online(context) -> "Pas de connexion. Vérifie ton réseau puis réessaie."
                    failures.isNotEmpty() -> failures.values.first()
                    else -> "Aucun Short lisible trouvé pour l'instant."
                }
            }
        } finally {
            loading = false
        }
    }

    private fun cached(url: String): ShortSource? {
        val entry = streams[url] ?: return null
        if (System.currentTimeMillis() - entry.first > 1200000L) {
            streams.remove(url)
            return null
        }
        return entry.second
    }

    suspend fun resolve(context: Context, hit: Hit): ShortSource? {
        cached(hit.url)?.let { return it }
        val limit = if (saving(context)) 360 else 720
        val found = withContext(Dispatchers.IO) {
            val both = if (hit.source == "PeerTube" && !Sources.disabled(hit.source)) Tube.pair(hit.url, limit) else null
            both ?: Finder.stream(hit, limit)?.let { ShortSource(it) }
        }
        if (found != null) {
            if (streams.size > 30) streams.clear()
            streams[hit.url] = System.currentTimeMillis() to found
        }
        return found
    }

    fun hint(url: String): Int = hints[url] ?: 0

    fun forgetHint(url: String) {
        hints.remove(url)
        streams.remove(url)
    }

    suspend fun alternative(context: Context, hit: Hit, from: Int): Pair<Int, ShortSource>? {
        val limit = if (saving(context)) 360 else 720
        return withContext(Dispatchers.IO) {
            var step = from
            var out: Pair<Int, ShortSource>? = null
            while (step <= 3 && out == null) {
                val found = try {
                    when {
                        step == 3 -> Engine.analyze(hit.url).preview?.let { ShortSource(it) }
                        hit.source == "YouTube" || hit.source == "PeerTube" -> Tube.pick(hit.url, step, limit)
                        else -> null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                } catch (e: LinkageError) {
                    null
                }
                if (found != null) {
                    hints[hit.url] = step
                    out = step to found
                }
                step += 1
            }
            out
        }
    }

    suspend fun prefetch(context: Context, hit: Hit) {
        try {
            val address = resolve(context, hit) ?: return
            if (saving(context) && metered(context)) return
            for (part in listOfNotNull(address.video, address.audio)) {
                val first = synchronized(warmed) { warmed.add(part) }
                if (first) withContext(Dispatchers.IO) { ShortsCache.warm(context, part) }
            }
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
    var report by remember { mutableStateOf<String?>(null) }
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
                if (!ShortsFeed.loading && ShortsFeed.list.size - pager.currentPage <= 8) {
                    scope.launch {
                        var tries = 0
                        while (ShortsFeed.list.size - ShortsFeed.position <= 8 && tries < 3) {
                            val before = ShortsFeed.list.size
                            ShortsFeed.load(context, true)
                            if (ShortsFeed.list.size == before) {
                                tries += 1
                                delay(3000)
                            }
                        }
                    }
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
            Text("Shorts", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { report = ShortsStats.report(context) })
        }
    }
    report?.let { text ->
        AlertDialog(
            onDismissRequest = { report = null },
            title = { Text("Sources des Shorts") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(text) } },
            confirmButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "PDL Shorts\n\n" + text)
                    context.startActivity(Intent.createChooser(send, "Partager"))
                }) { Text("Partager") }
            },
            dismissButton = {
                TextButton(onClick = {
                    ShortsStats.reset(context)
                    report = ShortsStats.report(context)
                }) { Text("Remettre à zéro") }
            }
        )
    }
}

@Composable
private fun ShortPage(hit: Hit, active: Boolean, muted: Boolean, model: AppModel, onMute: () -> Unit, onEnded: () -> Unit) {
    val context = LocalContext.current
    var address by remember(hit.url) { mutableStateOf<ShortSource?>(null) }
    var problem by remember(hit.url) { mutableStateOf("") }
    var attempt by remember(hit.url) { mutableStateOf(0) }
    var strategy by remember(hit.url) { mutableStateOf(0) }
    var broken by remember(hit.url) { mutableStateOf(0) }
    val loop = !context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getBoolean("shortsnext", true)

    LaunchedEffect(active, hit.url) {
        if (active) ShortsMemory.markSeen(context, hit)
    }

    LaunchedEffect(active, hit.url, attempt) {
        if (active && address == null && problem.isEmpty()) {
            var reason = ""
            val start = ShortsFeed.hint(hit.url)
            val found: ShortSource? = try {
                if (start > 0) {
                    ShortsFeed.alternative(context, hit, start)?.let {
                        strategy = it.first
                        it.second
                    }
                } else {
                    ShortsFeed.resolve(context, hit)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reason = Sources.sentence(hit.source, e)
                null
            } catch (e: LinkageError) {
                null
            }
            if (found != null) {
                address = found
            } else {
                ShortsGate.fail(context, hit)
                problem = reason.ifEmpty { "Lecture impossible pour cette vidéo." }
            }
        }
    }

    LaunchedEffect(broken) {
        if (broken == 0) return@LaunchedEffect
        val next = try {
            ShortsFeed.alternative(context, hit, strategy + 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (next != null) {
            strategy = next.first
            address = next.second
        } else {
            ShortsGate.fail(context, hit)
            problem = "Lecture impossible pour cette vidéo."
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
            ShortPlayer(hit, ready, muted, loop, ShortsFeed.saving(context), onEnded) { broken += 1 }
        } else {
            Thumbnail(hit.image, Modifier.fillMaxSize())
            if (problem.isNotEmpty()) {
                Column(
                    Modifier.align(Alignment.Center).background(Color(0xCC000000)).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(problem, color = Color.White, textAlign = TextAlign.Center)
                    TextButton(onClick = {
                        ShortsFeed.forgetHint(hit.url)
                        address = null
                        problem = ""
                        strategy = 0
                        broken = 0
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
            Round(Ic.close, "Moins comme ça", Color(0x99000000)) {
                ShortsMemory.record(context, hit, -3.0)
                onEnded()
            }
        }
    }
}

private class WatchStats {
    var startedAt = 0L
    var best = 0f
    var completed = false
    var reported = false
}

@Composable
private fun ShortPlayer(hit: Hit, source: ShortSource, muted: Boolean, loop: Boolean, saving: Boolean, onEnded: () -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val url = source.video
    val key = source.video + "|" + (source.audio ?: "")
    var paused by remember(key) { mutableStateOf(false) }
    var loading by remember(key) { mutableStateOf(true) }
    var progress by remember(key) { mutableStateOf(0f) }
    var lacking by remember(key) { mutableStateOf(false) }
    var tried by remember(key) { mutableStateOf(source.audio != null) }
    var silent by remember(key) { mutableStateOf(false) }
    val watch = remember(key) { WatchStats() }
    val factory = remember { ShortsCache.factory(context) }
    val player = remember(key) {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .build()
            .apply {
                if (saving) trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(854, 854).build()
                val extra = source.audio
                if (extra == null) {
                    setMediaItem(MediaItem.fromUri(Uri.parse(url)))
                } else {
                    val maker = DefaultMediaSourceFactory(factory)
                    setMediaSource(
                        MergingMediaSource(
                            maker.createMediaSource(MediaItem.fromUri(Uri.parse(url))),
                            maker.createMediaSource(MediaItem.fromUri(Uri.parse(extra)))
                        )
                    )
                }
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
                if (state == Player.STATE_READY && watch.startedAt == 0L) {
                    watch.startedAt = android.os.SystemClock.elapsedRealtime()
                    ShortsStats.add(hit.source, "played")
                    ShortsStats.save(context)
                }
                if (state == Player.STATE_ENDED) {
                    watch.completed = true
                    onEnded()
                }
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) watch.completed = true
            }

            override fun onTracksChanged(tracks: Tracks) {
                val video = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO }
                val sound = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
                lacking = video && !sound
                if (sound) silent = false
                if (video && !sound && tried && !watch.reported) {
                    silent = true
                    watch.reported = true
                    ShortsGate.record(context, hit.source, false)
                }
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
            if (watch.startedAt > 0L) {
                val seconds = (android.os.SystemClock.elapsedRealtime() - watch.startedAt) / 1000.0
                val points = ShortsRank.points(watch.best, watch.completed, seconds)
                if (points != 0.0) ShortsMemory.record(context, hit, points)
            }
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
            if (!watch.reported) {
                watch.reported = true
                ShortsGate.record(context, hit.source, false)
            }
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
            if (progress > watch.best) watch.best = progress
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
