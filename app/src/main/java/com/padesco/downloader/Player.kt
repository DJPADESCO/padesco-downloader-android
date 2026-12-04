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
            TextButton(onClick = onBack) { Text("← Fermer", color = Sky) }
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
    AndroidView(
        factory = { context ->
            FrameLayout(context).apply {
                val video = VideoView(context)
                val controller = MediaController(context)
                controller.setAnchorView(video)
                video.setMediaController(controller)
                video.setVideoURI(Uri.parse(url), headers)
                video.setOnPreparedListener { video.start() }
                video.setOnCompletionListener { onDone() }
                video.setOnErrorListener { _, _, _ ->
                    onError()
                    true
                }
                addView(
                    video,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        android.view.Gravity.CENTER
                    )
                )
            }
        },
        onRelease = { (it.getChildAt(0) as VideoView).stopPlayback() },
        modifier = Modifier.fillMaxSize()
    )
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
