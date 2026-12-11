package com.padesco.downloader

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream

object GameState {
    var current by mutableStateOf<GameEntry?>(null)
}

private val TileColors = listOf(
    Color(0xFF1B2A5C),
    Color(0xFF2F5DA8),
    Color(0xFF3A7CA5),
    Color(0xFF4B5FB8),
    Color(0xFF2D6A6A),
    Color(0xFF5B4FA3)
)

private fun categoryName(id: String): String = when (id) {
    "puzzle" -> "Puzzle"
    "arcade" -> "Arcade"
    "shooter" -> "Tir"
    "racing" -> "Course"
    "sports" -> "Sport"
    "platformer" -> "Plateforme"
    "casual" -> "Détente"
    "board" -> "Plateau"
    "word-quiz" -> "Mots et quiz"
    "3d" -> "3D"
    else -> "Jeu"
}

@Composable
fun GamesScreen(model: AppModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var catalog by remember { mutableStateOf<GameCatalog?>(null) }
    var loading by remember { mutableStateOf(true) }
    var attempt by remember { mutableStateOf(0) }
    val progress = remember { mutableStateMapOf<String, Int>() }
    val failed = remember { mutableStateMapOf<String, Boolean>() }
    val ready = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(attempt) {
        loading = true
        catalog = withContext(Dispatchers.IO) { GameStore.catalog(context.applicationContext) }
        loading = false
    }

    val playing = GameState.current
    if (playing != null) {
        GamePlayer(playing.title, "https://${GameStore.HOST}/${playing.id}/", Navy) { GameState.current = null }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MenuButton(model)
            Text("Jeux", color = InkMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        val current = catalog
        when {
            current == null && loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = InkSoft)
            }
            current == null || current.games.isEmpty() -> Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
            ) {
                Icon(Ic.gamepad, contentDescription = null, tint = InkSoft, modifier = Modifier.size(56.dp))
                Text(
                    if (current == null) "Impossible de charger les jeux" else "Les jeux arrivent bientôt",
                    color = InkMain,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    if (current == null) "Vérifie ta connexion à internet, puis réessaie." else "La bibliothèque se remplit petit à petit.",
                    color = InkSoft,
                    textAlign = TextAlign.Center
                )
                if (current == null) PdlLinkButton(onClick = { attempt += 1 }) { Text("Réessayer", fontWeight = FontWeight.Bold) }
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = FloatingBarSpace + 24.dp)
            ) {
                items(current.games, key = { it.id }) { game ->
                    val installed = ready[game.id] == true || GameStore.installed(context, game.id)
                    GameCard(game, installed, progress[game.id], failed[game.id] == true) {
                        if (installed) {
                            GameState.current = game
                        } else if (progress[game.id] == null) {
                            failed[game.id] = false
                            progress[game.id] = 0
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    GameStore.install(context.applicationContext, game, current.libBase) { value -> progress[game.id] = value }
                                }
                                progress.remove(game.id)
                                if (ok) {
                                    ready[game.id] = true
                                    GameState.current = game
                                } else {
                                    failed[game.id] = true
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameCard(game: GameEntry, installed: Boolean, percent: Int?, failed: Boolean, onClick: () -> Unit) {
    val tile = TileColors[(game.id.hashCode() and 0x7fffffff) % TileColors.size]
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White)
            .clickable { onClick() }
    ) {
        Box(Modifier.fillMaxWidth().height(92.dp).background(tile), contentAlignment = Alignment.Center) {
            Icon(Ic.gamepad, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(game.title, color = InkMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(categoryName(game.category) + " · " + formatSize(game.bytes), color = InkSoft, fontSize = 12.sp, maxLines = 1)
            if (percent != null) {
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = Navy, trackColor = InkTile)
                Text("Téléchargement $percent %", color = InkSoft, fontSize = 12.sp)
            } else {
                Text(
                    if (failed) "Échec, touche pour réessayer" else if (installed) "Jouer" else "Télécharger",
                    color = InkMain,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GamePlayer(title: String, base: String, barColor: Color, onBack: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var view by remember { mutableStateOf<WebView?>(null) }
    BackHandler { onBack() }
    DisposableEffect(owner, view) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) view?.onPause()
            if (event == Lifecycle.Event.ON_RESUME) view?.onResume()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val before = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        onDispose { activity?.requestedOrientation = before }
    }
    val own = "https://${GameStore.HOST}/"
    fun allowed(address: String): Boolean = address.startsWith(base) || address.startsWith(own) || address.startsWith("data:") || address.startsWith("blob:") || address == "about:blank"

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            Modifier.fillMaxWidth().background(barColor).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Round(Ic.back, "Retour") { onBack() }
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Round(Ic.refresh, "Recommencer") { view?.loadUrl(base + "index.html") }
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = true
                    settings.allowContentAccess = false
                    @Suppress("DEPRECATION")
                    settings.allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    settings.allowUniversalAccessFromFileURLs = false
                    settings.mediaPlaybackRequiresUserGesture = false
                    setBackgroundColor(android.graphics.Color.parseColor("#0A1330"))
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(web: WebView, request: WebResourceRequest): Boolean = !allowed(request.url.toString())

                        override fun shouldInterceptRequest(web: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val address = request.url.toString()
                            if (address.startsWith(own)) return GameStore.serve(ctx.applicationContext, request.url.path ?: "")
                            return if (allowed(address)) null else WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                        }
                    }
                    loadUrl(base + "index.html")
                    view = this
                }
            },
            onRelease = { it.destroy() },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}
