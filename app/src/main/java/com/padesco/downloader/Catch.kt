package com.padesco.downloader

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import java.net.URLEncoder

private val CatchScheme = lightColorScheme(
    primary = Orange,
    onPrimary = Navy,
    secondary = Navy,
    onSecondary = Color.White,
    background = PagePaper,
    onBackground = Navy,
    surface = PagePaper,
    onSurface = Navy,
    surfaceVariant = Color(0xFFE6ECF8),
    onSurfaceVariant = Grey,
    outline = Color(0xFFB8C3DD)
)

private val endings = listOf(".m3u8", ".mpd", ".mp4", ".webm", ".mp3", ".m4a", ".mkv", ".mov", ".flac", ".opus")

private fun isMedia(uri: Uri): Boolean {
    val path = uri.path?.lowercase() ?: return false
    return endings.any { path.endsWith(it) }
}

private fun isVideoPage(address: String): Boolean {
    if (youtubeId(address) != null) return true
    val uri = Uri.parse(address)
    val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return false
    val path = uri.path ?: ""
    return when (host) {
        "tiktok.com" -> path.contains("/video/")
        "instagram.com" -> path.startsWith("/reel/") || path.startsWith("/reels/") || path.startsWith("/p/")
        "facebook.com" -> path.contains("/videos/") || path.startsWith("/reel/") ||
            (path.startsWith("/watch") && uri.getQueryParameter("v") != null)
        "dailymotion.com" -> path.startsWith("/video/")
        "vimeo.com" -> path.matches(Regex("/[0-9]+.*"))
        "x.com", "twitter.com" -> path.contains("/status/")
        else -> false
    }
}

private fun isPlaylist(address: String): Boolean {
    val uri = Uri.parse(address)
    val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return false
    return host == "youtube.com" && (uri.path ?: "").startsWith("/playlist")
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CatchScreen(model: AppModel, onClose: () -> Unit, onDownload: (String) -> Unit) {
    MaterialTheme(colorScheme = CatchScheme) { CatchBody(model, onClose, onDownload) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CatchBody(model: AppModel, onClose: () -> Unit, onDownload: (String) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val ctx = LocalContext.current
    var view by remember { mutableStateOf<WebView?>(null) }
    var page by remember { mutableStateOf(model.webUrl) }
    var back by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val media = remember { mutableStateListOf<String>() }
    var typed by remember { mutableStateOf(model.webUrl) }
    var pageTitle by remember { mutableStateOf("") }

    fun moved(address: String) {
        if (address == page) return
        page = address
        typed = address
        model.webUrl = address
        media.clear()
        pageTitle = ""
        locked = false
        open = false
    }

    DisposableEffect(owner, view) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) view?.onPause()
            if (event == Lifecycle.Event.ON_RESUME) view?.onResume()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = back) { view?.goBack() }

    Column(Modifier.fillMaxSize().background(PagePaper)) {
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Round(Ic.close, "Fermer", Navy, Color.White) { onClose() }
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                singleLine = true,
                textStyle = TextStyle(color = Navy, fontSize = 15.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    val text = typed.trim()
                    if (text.isNotEmpty() && (Parental.blockedText(ctx, text) || Parental.blockedAddress(ctx, text))) {
                        blocked = true
                    } else if (text.isNotEmpty()) {
                        val go = Explorer.resolve(ctx, text)
                        view?.loadUrl(go)
                    }
                }),
                modifier = Modifier.weight(1f)
            )
            Round(Ic.refresh, "Actualiser", Navy, Color.White) { view?.reload() }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webChromeClient = object : WebChromeClient() {
                            override fun onReceivedTitle(view: WebView, title: String) {
                                pageTitle = title
                            }

                            override fun onPermissionRequest(request: PermissionRequest) {
                                if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID in request.resources) locked = true
                                request.deny()
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(web: WebView, request: WebResourceRequest): Boolean {
                                if (Parental.blockedAddress(web.context, request.url.toString())) {
                                    blocked = true
                                    return true
                                }
                                val scheme = request.url.scheme?.lowercase()
                                return scheme != "http" && scheme != "https"
                            }

                            override fun onPageStarted(web: WebView, url: String, favicon: Bitmap?) {
                                if (Parental.blockedAddress(web.context, url)) {
                                    blocked = true
                                    web.stopLoading()
                                    web.loadUrl("about:blank")
                                    return
                                }
                                blocked = false
                                moved(url)
                            }

                            override fun doUpdateVisitedHistory(web: WebView, url: String, isReload: Boolean) {
                                moved(url)
                                back = web.canGoBack()
                            }

                            override fun shouldInterceptRequest(web: WebView, request: WebResourceRequest): WebResourceResponse? {
                                if (isMedia(request.url)) {
                                    val address = request.url.toString()
                                    web.post { if (address !in media && media.size < 30) media.add(address) }
                                }
                                return null
                            }
                        }
                        loadUrl(model.webUrl)
                        view = this
                    }
                },
                onRelease = { it.destroy() },
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val direct = isVideoPage(page)
            if (blocked) {
                Text("Bloqué par le contrôle parental.", color = InkAlert)
            } else if (locked) {
                Text("Cette vidéo est protégée. PDL ne la télécharge pas.", color = InkAlert)
            } else if (page.startsWith("http")) {
                val label = if (isPlaylist(page)) "Playlist détectée" else if (direct) "Vidéo détectée" else if (media.isNotEmpty()) "${media.size} fichier(s) détecté(s)" else "Aucun fichier détecté pour l'instant"
                Text(
                    label + (if (pageTitle.isNotBlank() && (direct || isPlaylist(page))) " : " + pageTitle else ""),
                    color = InkMain,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (open && !direct) {
                    LazyColumn(Modifier.heightIn(max = 220.dp)) {
                        item {
                            Column(Modifier.fillMaxWidth().clickable { onDownload(page) }.padding(vertical = 8.dp)) {
                                Text("Essayer la page entière", color = InkMain, maxLines = 1)
                            }
                        }
                        items(media) { address ->
                            val uri = Uri.parse(address)
                            val name = uri.lastPathSegment ?: address
                            Column(Modifier.fillMaxWidth().clickable { onDownload(address) }.padding(vertical = 8.dp)) {
                                Text(name, color = InkMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    name.substringAfterLast('.').uppercase() + " · " + (uri.host ?: ""),
                                    color = InkSoft,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        when {
                            direct || isPlaylist(page) -> onDownload(page)
                            media.isEmpty() -> onDownload(page)
                            media.size == 1 -> onDownload(media[0])
                            else -> open = !open
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text(if (isPlaylist(page)) "Télécharger la playlist" else if (direct || media.size <= 1) "Télécharger" else "Télécharger (${media.size} trouvés)")
                }
            }
        }
    }
}
