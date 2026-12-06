@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.padesco.downloader

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxSize as fill
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

fun youtubeId(url: String): String? {
    val uri = Uri.parse(url)
    val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
    val segments = uri.pathSegments
    val id = when {
        host == "youtu.be" -> segments.firstOrNull()
        host == "youtube.com" || host == "music.youtube.com" -> when (segments.firstOrNull()) {
            "watch" -> uri.getQueryParameter("v")
            "shorts", "live", "embed" -> segments.getOrNull(1)
            else -> null
        }
        else -> null
    }
    return id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,20}")) }
}

@Composable
fun PlayerScreen(model: AppModel, onBack: () -> Unit) {
    val link = model.url.trim()
    val media = model.media
    val youtube = remember(link) { youtubeId(link) }
    val direct = when {
        youtube != null -> null
        media?.type == "file" && (media.mime.startsWith("video/") || media.mime.startsWith("audio/")) -> link
        else -> media?.preview
    }
    var web by remember(link) { mutableStateOf(direct == null) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(Modifier.fillMaxWidth().background(Navy).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Round(Ic.close, "Fermer") { onBack() }
            Box(Modifier.weight(1f))
            if (!web) TextButton(onClick = { web = true }) { Text("Voir la page", color = Sky) }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (!web && direct != null) {
                NativeVideo(direct, media?.previewHeaders ?: emptyMap()) { web = true }
            } else if (youtube != null) {
                Browser("https://www.youtube.com/embed/$youtube?autoplay=1&playsinline=1&rel=0")
            } else {
                Browser(link)
            }
        }
    }
}

@Composable
fun NativeVideo(url: String, headers: Map<String, String>, onDone: () -> Unit = {}, onError: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var tries by remember(url) { mutableStateOf(0) }
    var failure by remember(url) { mutableStateOf("") }
    var loading by remember(url) { mutableStateOf(true) }
    var percent by remember(url) { mutableStateOf(0) }
    val player = remember(url) {
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10000)
            .setReadTimeoutMs(15000)
            .setDefaultRequestProperties(headers)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(url)))
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                loading = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_ENDED) onDone()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    tries = 0
                    failure = ""
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode in 2000..2999 && tries < 3) {
                    tries += 1
                    failure = "Connexion perdue. Nouvelle tentative $tries/3..."
                    handler.postDelayed({ player.prepare() }, 2000L * tries)
                } else if (error.errorCode in 2000..2999) {
                    failure = "Connexion impossible ou trop lente."
                } else {
                    failure = "Lecture impossible dans l'aperçu."
                    onError()
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        player.addListener(listener)
        owner.lifecycle.addObserver(observer)
        onDispose {
            handler.removeCallbacksAndMessages(null)
            owner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(loading, player) {
        while (loading) {
            percent = player.bufferedPercentage
            delay(400)
        }
    }
    Box(Modifier.fill(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { PlayerView(it).apply { useController = true } },
            update = { it.player = player },
            onRelease = { it.player = null },
            modifier = Modifier.fill()
        )
        if (loading && failure.isEmpty()) {
            Text(if (percent in 1..99) "Chargement $percent %" else "Chargement...", color = Color.White, fontSize = 14.sp)
        }
        if (failure.isNotEmpty()) {
            Column(
                Modifier.background(Color(0xCC000000)).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(failure, color = Alert)
                TextButton(onClick = {
                    tries = 0
                    failure = ""
                    player.prepare()
                }) { Text("Réessayer", color = Color.White) }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Browser(url: String) {
    val owner = LocalLifecycleOwner.current
    var view by remember { mutableStateOf<WebView?>(null) }
    DisposableEffect(owner, view) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) view?.onPause()
            if (event == Lifecycle.Event.ON_RESUME) view?.onResume()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(web: WebView, request: WebResourceRequest): Boolean {
                        val scheme = request.url.scheme?.lowercase()
                        return scheme != "http" && scheme != "https"
                    }
                }
                loadUrl(url, mapOf("Referer" to "https://com.padesco.downloader"))
                view = this
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.fillMaxSize()
    )
}
