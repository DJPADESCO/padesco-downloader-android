package com.padesco.downloader

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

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
    }

    fun open(context: Context, list: List<Item>, start: Int) {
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
