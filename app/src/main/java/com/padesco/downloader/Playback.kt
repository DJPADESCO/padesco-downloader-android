package com.padesco.downloader

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Playback {
    var controller by mutableStateOf<MediaController?>(null)
        private set
    var title by mutableStateOf("")
        private set
    var playing by mutableStateOf(false)
        private set
    var video by mutableStateOf(false)
        private set
    var index by mutableStateOf(0)
        private set
    var failed by mutableStateOf(false)
        private set
    var items: List<Item> = emptyList()
        private set
    var currentHit by mutableStateOf<Hit?>(null)
        private set
    var related by mutableStateOf<List<Hit>>(emptyList())
        private set
    var errorText by mutableStateOf("")
        private set
    var buffering by mutableStateOf(false)
        private set
    var preparing by mutableStateOf(false)
        private set
    private val history = ArrayList<Hit>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var retries = 0
    private var relinks = 0
    var watching = false
    var inPip by mutableStateOf(false)
    private var connecting = false
    private var waiting: (() -> Unit)? = null

    val active: Boolean get() = title.isNotEmpty()

    val current: Item? get() = items.getOrNull(index)

    fun connect(context: Context) {
        if (controller != null || connecting) return
        connecting = true
        val app = context.applicationContext
        appContext = app
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            connecting = false
            try {
                val ready = future.get()
                ready.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        refresh()
                    }

                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED && Listing.current != null) {
                            if (Listing.repeat == "one") {
                                controller?.seekTo(0L)
                                controller?.play()
                            } else {
                                appContext?.let { nextHit(it) }
                            }
                        }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) {
                            retries = 0
                            relinks = 0
                            errorText = ""
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val hit = currentHit
                        val remote = items.firstOrNull()?.own == false
                        if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && hit != null && relinks < 2) {
                            relinks += 1
                            errorText = "Lien expiré, nouvelle préparation..."
                            appContext?.let { playHit(it, hit, false) }
                        } else if (remote && error.errorCode in 2000..2999 && retries < 3) {
                            retries += 1
                            errorText = "Connexion perdue. Nouvelle tentative $retries/3..."
                            handler.postDelayed({
                                controller?.prepare()
                                controller?.play()
                            }, 2000L * retries)
                        } else {
                            hit?.let { if (it.source == "TV") TvFailures.mark(it.url) }
                            errorText = explain(error)
                        }
                    }
                })
                controller = ready
                waiting?.invoke()
                waiting = null
                refresh()
            } catch (e: Exception) {
                failed = true
            }
        }, ContextCompat.getMainExecutor(app))
    }

    private fun refresh() {
        val player = controller ?: return
        playing = player.isPlaying
        index = player.currentMediaItemIndex
        title = player.currentMediaItem?.mediaMetadata?.title?.toString() ?: ""
        video = current?.kind == "video"
        failed = player.playerError != null
        buffering = player.playbackState == Player.STATE_BUFFERING
    }

    private fun explain(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Connexion impossible ou trop lente."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Le site refuse ce flux (lien expiré ou protégé)."
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Fichier introuvable."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Format non pris en charge."
        else -> "Lecture impossible (code ${error.errorCode})."
    }

    fun track(hit: Hit) {
        currentHit = hit
        related = emptyList()
        if (Listing.current != null) {
            if (Lists.find(Listing.current)?.hits?.any { it.url == hit.url } == true) return
            Listing.stop()
        }
        if (Kids.on) {
            related = Kids.relatedFor(hit)
            return
        }
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                try {
                    Related.load(hit)
                } catch (e: Exception) {
                    emptyList()
                } catch (e: LinkageError) {
                    emptyList()
                }
            }
            if (currentHit?.url == hit.url) related = found.filter { it.url != hit.url && !Sources.disabled(it.source) && !parentBlocks(appContext, it) }
        }
    }

    private fun parentBlocks(context: Context?, hit: Hit): Boolean {
        if (context == null) return false
        return Parental.blockedAddress(context, hit.url) || Parental.blockedText(context, hit.title)
    }

    fun playHit(context: Context, hit: Hit, remember: Boolean = true) {
        if (preparing) return
        if (parentBlocks(context, hit)) {
            errorText = "Bloqué par le contrôle parental."
            return
        }
        val before = currentHit
        preparing = true
        errorText = ""
        if (currentHit?.url != hit.url) track(hit)
        scope.launch {
            var reason = ""
            val address = withContext(Dispatchers.IO) {
                try {
                    Finder.stream(hit)
                } catch (e: Exception) {
                    reason = Sources.sentence(hit.source, e)
                    null
                } catch (e: LinkageError) {
                    null
                }
            }
            preparing = false
            if (address == null) {
                errorText = if (reason.isNotEmpty()) reason else "Lecture impossible pour l'instant." + (if (Tube.lastError.isNotEmpty()) " (" + Tube.lastError + ")" else "")
                return@launch
            }
            if (remember && before != null && before.url != hit.url) history.add(before)
            val kind = if (hit.audio) "audio" else "video"
            open(context, listOf(Item(Uri.parse(address), hit.title, "$kind/*", 0L, kind, false)), 0, true)
            Taste.add(context, hit.title)
            if (currentHit?.url != hit.url) track(hit)
        }
    }

    fun nextHit(context: Context) {
        if (Listing.current != null) {
            val following = Listing.next(currentHit)
            if (following != null) playHit(context, following, false)
            return
        }
        val next = related.firstOrNull { h -> history.none { it.url == h.url } } ?: related.firstOrNull() ?: return
        playHit(context, next)
    }

    fun previousHit(context: Context) {
        if (Listing.current != null) {
            val before = Listing.previous(currentHit)
            if (before != null) playHit(context, before, false) else controller?.seekTo(0L)
            return
        }
        val last = history.removeLastOrNull()
        if (last != null) {
            playHit(context, last, false)
        } else {
            controller?.seekToPrevious()
        }
    }

    fun skipPrevious(context: Context) {
        if (currentHit != null) previousHit(context) else controller?.seekToPrevious()
    }

    fun skipNext(context: Context) {
        if (currentHit != null) nextHit(context) else controller?.seekToNext()
    }

    fun retry(context: Context) {
        val hit = currentHit
        errorText = ""
        retries = 0
        relinks = 0
        if (hit != null) {
            playHit(context, hit, false)
        } else {
            controller?.prepare()
            controller?.play()
        }
    }

    fun open(context: Context, list: List<Item>, start: Int, keep: Boolean = false) {
        if (!keep) {
            currentHit = null
            related = emptyList()
        }
        errorText = ""
        retries = 0
        val run = {
            val player = controller
            if (player != null) {
                items = list
                val media = list.map { item ->
                    MediaItem.Builder()
                        .setMediaId(item.uri.toString())
                        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(item.uri).build())
                        .setMediaMetadata(MediaMetadata.Builder().setTitle(cleanName(item.name)).setArtist("PDL").build())
                        .build()
                }
                player.setMediaItems(media, start.coerceIn(0, list.size - 1), 0L)
                player.prepare()
                player.play()
            }
        }
        if (controller == null) {
            waiting = run
            connect(context)
        } else {
            run()
        }
    }

    fun toggle() {
        val player = controller ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playerError != null) player.prepare()
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            player.play()
        }
    }

    fun close() {
        controller?.stop()
        controller?.clearMediaItems()
        items = emptyList()
        title = ""
        currentHit = null
        related = emptyList()
        history.clear()
        errorText = ""
    }
}

fun cleanName(name: String): String {
    val base = if (name.contains('.')) name.substringBeforeLast('.') else name
    val clean = base
        .replace(Regex(" \\[[A-Za-z0-9_-]{6,}\\]"), "")
        .replace(Regex(" (\\d{3,4}p|\\d{2,3}k)$"), "")
        .trim()
    return clean.ifEmpty { base }
}
