package com.padesco.downloader

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Jeux HTML5 de l'application principale (tous publics). Bibliothèque séparée de PDL Kids.
// - Jeux fournis : dans l'application (assets/games/<id>/), jouables sans connexion.
// - Jeux en ligne : catalogue JSON (games/catalog.json dans le dépôt), téléchargés puis jouables hors ligne.
// Les jeux tournent dans un WebView isolé : pas d'accès réseau, seulement leurs propres fichiers.
class GameInfo(
    val id: String,
    val title: String,
    val category: String,
    val note: String,
    val emoji: String,
    val bundled: Boolean,
    val zip: String = "",
    val sha256: String = "",
    val size: Long = 0L
)

object GameStore {
    private const val CATALOG = "https://raw.githubusercontent.com/DJPADESCO/padesco-downloader-android/main/games/catalog.json"
    private const val MAX_BYTES = 100L * 1024 * 1024
    private const val MAX_FILES = 3000

    val bundled = listOf(
        GameInfo("snake", "Snake", "Arcade", "Mange, grandis, ne te mords pas la queue.", "🐍", true),
        GameInfo("2048", "2048", "Réflexion", "Fusionne les tuiles pour atteindre 2048.", "🔢", true)
    )

    var online by mutableStateOf<List<GameInfo>>(emptyList())
    var onlineNote by mutableStateOf("")
    var loadingCatalog by mutableStateOf(false)
    var installedIds by mutableStateOf<Set<String>>(emptySet())
    val progress = mutableStateMapOf<String, Int>()
    val errors = mutableStateMapOf<String, String>()

    private fun root(context: Context) = File(context.filesDir, "games")

    fun scan(context: Context) {
        installedIds = root(context).listFiles()?.filter { File(it, "index.html").isFile && File(it, "meta.json").isFile }?.map { it.name }?.toSet() ?: emptySet()
    }

    // Jeux déjà téléchargés (lus depuis meta.json) : restent disponibles même sans catalogue.
    fun installed(context: Context): List<GameInfo> = installedIds.mapNotNull { id ->
        try {
            val meta = JSONObject(File(File(root(context), id), "meta.json").readText())
            GameInfo(id, meta.optString("title", id), meta.optString("category", "Jeux"), meta.optString("note"), meta.optString("emoji", "🎮"), false)
        } catch (e: Exception) {
            null
        }
    }

    fun address(context: Context, game: GameInfo): String =
        if (game.bundled) "file:///android_asset/games/${game.id}/" else "file://" + File(root(context), game.id).absolutePath + "/"

    suspend fun loadCatalog(context: Context) {
        if (loadingCatalog) return
        loadingCatalog = true
        onlineNote = ""
        try {
            val text = withContext(Dispatchers.IO) {
                val connection = URL(CATALOG).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 15000
                try {
                    if (connection.responseCode != 200) throw IllegalStateException("code " + connection.responseCode)
                    connection.inputStream.bufferedReader().readText()
                } finally {
                    connection.disconnect()
                }
            }
            val array = JSONObject(text).optJSONArray("games")
            online = (0 until (array?.length() ?: 0)).mapNotNull { index ->
                val item = array!!.getJSONObject(index)
                val id = item.optString("id")
                val zip = item.optString("zip")
                val sha = item.optString("sha256").lowercase()
                if (!id.matches(Regex("[a-z0-9][a-z0-9_-]{1,40}")) || !zip.startsWith("https://") || sha.length != 64) return@mapNotNull null
                GameInfo(id, item.optString("title", id), item.optString("category", "Jeux"), item.optString("note"), item.optString("emoji", "🎮"), false, zip, sha, item.optLong("size"))
            }.filter { game -> bundled.none { it.id == game.id } }
            if (online.isEmpty()) onlineNote = "Aucun jeu en ligne pour le moment."
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            onlineNote = if (!Errors.online(context)) "Pas de connexion : catalogue en ligne indisponible." else "Catalogue en ligne indisponible pour le moment."
        } finally {
            loadingCatalog = false
        }
    }

    // Télécharge, vérifie l'empreinte SHA-256 et décompresse dans un dossier temporaire avant de l'installer.
    suspend fun download(context: Context, game: GameInfo) {
        if (progress.containsKey(game.id)) return
        progress[game.id] = 0
        errors.remove(game.id)
        val temp = File(context.cacheDir, "game-" + game.id + ".zip")
        val staging = File(root(context), ".tmp-" + game.id)
        try {
            withContext(Dispatchers.IO) {
                val digest = MessageDigest.getInstance("SHA-256")
                val connection = URL(game.zip).openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 20000
                try {
                    if (connection.responseCode != 200) throw IllegalStateException("Téléchargement refusé (" + connection.responseCode + ").")
                    val total = connection.contentLengthLong
                    var done = 0L
                    connection.inputStream.use { input ->
                        temp.outputStream().use { output ->
                            val buffer = ByteArray(32768)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                done += count
                                if (done > MAX_BYTES) throw IllegalStateException("Jeu trop volumineux.")
                                digest.update(buffer, 0, count)
                                output.write(buffer, 0, count)
                                if (total > 0) progress[game.id] = (done * 90 / total).toInt()
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                val sum = digest.digest().joinToString("") { "%02x".format(it) }
                if (sum != game.sha256) throw IllegalStateException("Fichier corrompu ou modifié : installation refusée.")
                staging.deleteRecursively()
                staging.mkdirs()
                val base = staging.canonicalPath + File.separator
                var files = 0
                var bytes = 0L
                ZipInputStream(temp.inputStream().buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val target = File(staging, entry.name)
                        if (!target.canonicalPath.startsWith(base)) throw IllegalStateException("Archive refusée.")
                        if (entry.isDirectory) {
                            target.mkdirs()
                            continue
                        }
                        files += 1
                        if (files > MAX_FILES) throw IllegalStateException("Archive trop grande.")
                        target.parentFile?.mkdirs()
                        target.outputStream().use { out ->
                            val buffer = ByteArray(32768)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                bytes += count
                                if (bytes > MAX_BYTES) throw IllegalStateException("Archive trop grande.")
                                out.write(buffer, 0, count)
                            }
                        }
                    }
                }
                if (!File(staging, "index.html").isFile) throw IllegalStateException("Jeu invalide : index.html manquant.")
                File(staging, "meta.json").writeText(
                    JSONObject().put("title", game.title).put("category", game.category).put("note", game.note).put("emoji", game.emoji).toString()
                )
                val destination = File(root(context), game.id)
                destination.deleteRecursively()
                if (!staging.renameTo(destination)) throw IllegalStateException("Installation impossible.")
            }
            scan(context)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            errors[game.id] = e.message ?: "Téléchargement impossible."
        } finally {
            staging.deleteRecursively()
            temp.delete()
            progress.remove(game.id)
        }
    }

    fun delete(context: Context, id: String) {
        File(root(context), id).deleteRecursively()
        scan(context)
    }
}

@Composable
fun GamesScreen(model: AppModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Tous") }
    LaunchedEffect(Unit) {
        GameStore.scan(context)
        if (GameStore.online.isEmpty()) GameStore.loadCatalog(context)
    }
    val local = remember(GameStore.installedIds) { GameStore.installed(context) }
    val all = (GameStore.bundled + local + GameStore.online).distinctBy { it.id }
    fun offline(game: GameInfo) = game.bundled || game.id in GameStore.installedIds
    val categories = listOf("Tous", "Hors ligne") + all.map { it.category }.distinct()
    val shown = all.filter { game ->
        (category == "Tous" || (category == "Hors ligne" && offline(game)) || game.category == category) &&
            (query.isBlank() || game.title.contains(query.trim(), true) || game.note.contains(query.trim(), true))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MenuButton(model)
            Text("Jeux", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Chercher un jeu", color = Grey) },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { }),
            leadingIcon = { Icon(Ic.search, contentDescription = null, tint = Sky) },
            trailingIcon = { if (query.isNotEmpty()) Box(Modifier.padding(end = 6.dp)) { Round(Ic.close, "Effacer") { query = "" } } },
            modifier = Modifier.fillMaxWidth().tourTarget("games.search")
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { name ->
                FilterChip(selected = category == name, onClick = { category = name }, label = { Text(name, maxLines = 1, softWrap = false) })
            }
        }
        if (GameStore.loadingCatalog) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Sky, trackColor = NavyLight)
        if (GameStore.onlineNote.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(GameStore.onlineNote, color = Sky, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { scope.launch { GameStore.loadCatalog(context) } }) { Text("Réessayer", color = Sky) }
            }
        }
        if (shown.isEmpty()) {
            Text("Aucun jeu ne correspond.", color = Sky)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f).tourTarget("games.list")
        ) {
            items(shown, key = { it.id }) { game ->
                val ready = offline(game)
                val percent = GameStore.progress[game.id]
                Column(
                    Modifier.clip(RoundedCornerShape(22.dp)).background(NavyLight)
                        .clickable(enabled = ready || percent == null) {
                            if (ready) {
                                model.game = game
                                model.screen = "game"
                            } else {
                                scope.launch { GameStore.download(context, game) }
                            }
                        }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(16.dp)).background(Blue), contentAlignment = Alignment.Center) {
                        Text(game.emoji, fontSize = 36.sp)
                    }
                    Text(game.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(game.category, color = Sky, fontSize = 12.sp)
                    Text(
                        when {
                            percent != null -> "Téléchargement $percent %"
                            ready -> "Jouer · hors ligne"
                            else -> "Télécharger" + if (game.size > 0) " · " + formatSize(game.size) else ""
                        },
                        color = if (ready) Orange else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    GameStore.errors[game.id]?.let { Text(it, color = Alert, fontSize = 12.sp) }
                    if (ready && !game.bundled) {
                        TextButton(onClick = { GameStore.delete(context, game.id) }) { Text("Supprimer", color = Alert, fontSize = 13.sp) }
                    }
                }
            }
        }
    }
}

@Composable
fun GameScreen(model: AppModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val game = model.game
    if (game == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    GamePlayer(game.title, remember(game.id) { GameStore.address(context, game) }, Navy, onBack)
}

// Lecteur de jeu HTML5 partagé : utilisé par les Jeux de PDL et par les jeux de PDL Kids.
// Ce sont deux bibliothèques distinctes ; seul ce lecteur (WebView isolé) est commun.
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GamePlayer(title: String, base: String, barColor: Color, onBack: () -> Unit) {
    val owner = LocalLifecycleOwner.current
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
    // Seuls les fichiers du jeu lui-même (et data:/blob:) sont autorisés : pas de réseau, pas d'autres dossiers.
    fun allowed(address: String): Boolean = address.startsWith(base) || address.startsWith("data:") || address.startsWith("blob:") || address == "about:blank"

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

                        override fun shouldInterceptRequest(web: WebView, request: WebResourceRequest): WebResourceResponse? =
                            if (allowed(request.url.toString())) null else WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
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
