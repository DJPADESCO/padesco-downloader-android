package com.padesco.downloader

import android.annotation.SuppressLint
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val KBg = Color(0xFF241A5E)
private val KCard = Color(0xFF3A2A8C)
private val KYellow = Color(0xFFFFD54F)

// Espace Kids : remplace entièrement l'interface normale tant que le mode Kids est actif.
@Composable
fun KidsApp(model: AppModel) {
    val context = LocalContext.current
    var page by remember { mutableStateOf("home") }
    var category by remember { mutableStateOf(Kids.categories[0]) }
    var query by remember { mutableStateOf("") }
    var book by remember { mutableStateOf<Hit?>(null) }
    var image by remember { mutableStateOf<Hit?>(null) }
    var shorts by remember { mutableStateOf<Pair<List<Hit>, Int>?>(null) }
    var asking by remember { mutableStateOf(false) }
    var parent by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<KidsGame?>(null) }
    var leaving by remember { mutableStateOf(false) }

    fun leave() {
        Playback.close()
        Kids.disable(context)
        model.screen = "home"
    }

    fun tryLeave() {
        if (Parental.on(context)) leaving = true else leave()
    }

    fun wiped() {
        leaving = false
        asking = false
        Playback.close()
        Kids.watching = false
        model.parental = false
        model.screen = "home"
    }

    fun open(hit: Hit, id: String, list: List<Hit>) {
        when (Kids.category(id).kind) {
            "image" -> image = hit
            "book" -> book = hit
            else -> if (id == "shorts") {
                shorts = list to list.indexOf(hit).coerceAtLeast(0)
            } else {
                Kids.notePlay(context, hit)
                Playback.close()
                Playback.playHit(context, hit)
                Kids.watching = true
            }
        }
    }

    BackHandler(enabled = true) {
        when {
            Kids.watching -> Kids.watching = false
            playing != null -> playing = null
            book != null -> book = null
            image != null -> image = null
            shorts != null -> shorts = null
            parent -> parent = false
            page != "home" -> page = "home"
            else -> tryLeave()
        }
    }

    Column(Modifier.fillMaxSize().background(KBg)) {
        Box(Modifier.weight(1f)) {
            val reading = book
            val picture = image
            val feed = shorts
            when {
                Kids.watching -> KidsWatch { Kids.watching = false }
                playing != null -> GamePlayer(playing!!.title, KidsGames.address(playing!!.id), KBg) { playing = null }
                page == "games" -> KidsGamesScreen({ page = "home" }) { playing = it }
                reading != null -> KidsReader(reading) { book = null }
                picture != null -> KidsImage(picture) { image = null }
                feed != null -> KidsShorts(feed.first, feed.second) { shorts = null }
                parent -> KidsParent(model) { parent = false }
                page == "cat" -> KidsCategoryScreen(category, { page = "home" }) { hit, list -> open(hit, category.id, list) }
                page == "search" -> KidsSearch(query, { page = "home" }) { hit, id, list -> open(hit, id, list) }
                else -> KidsHome(
                    query = query,
                    onQuery = { query = it },
                    onSearch = { if (query.isNotBlank()) page = "search" },
                    onCategory = { category = it; page = "cat" },
                    onOpen = { hit, id -> open(hit, id, listOf(hit)) },
                    onGames = { page = "games" },
                    onExit = { tryLeave() },
                    onParent = { asking = true }
                )
            }
        }
        if (!Kids.watching && Playback.active) MiniPlayer { Kids.watching = true }
    }
    if (leaving) KidsPin({
        leaving = false
        leave()
    }, { wiped() }) { leaving = false }
    if (asking) {
        val done = {
            asking = false
            parent = true
        }
        if (Parental.on(context)) KidsPin(done, { wiped() }) { asking = false } else KidsCreatePin(model, done) { asking = false }
    }
}

@Composable
private fun KidsCreatePin(model: AppModel, onOk: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    var next by remember { mutableStateOf(false) }
    if (next) {
        RecoveryDialog(false, {
            Parental.set(context, code)
            model.parental = true
            onOk()
        }) { next = false }
    } else {
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text("Espace parent") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Réservé aux parents. Choisis un code à 4 chiffres : il protégera les réglages de PDL Kids et la sortie de l'espace enfant.")
                    OutlinedTextField(
                        value = code,
                        onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) code = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { if (code.length == 4) next = true }) { Text("Suivant") }
            },
            dismissButton = { TextButton(onClick = onCancel) { Text("Annuler") } }
        )
    }
}

@Composable
private fun KidsPin(onOk: () -> Unit, onWiped: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    var code by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var forgot by remember { mutableStateOf(false) }
    var upgrade by remember { mutableStateOf(false) }
    if (upgrade) {
        RecoveryDialog(true, onOk, onOk)
    } else if (forgot) {
        ForgotDialog(onOk, onWiped) { forgot = false }
    } else {
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text("Espace parent") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Entre le code parental.")
                    OutlinedTextField(
                        value = code,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) code = it
                            note = ""
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (note.isNotEmpty()) Text(note, color = Alert)
                    TextButton(onClick = { forgot = true }) { Text("Code oublié ?") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (code.length == 4) {
                        if (Parental.check(context, code)) {
                            if (Parental.hasRecovery(context)) onOk() else upgrade = true
                        } else {
                            val wait = Parental.lockedSeconds(context)
                            note = if (wait > 0L) "Trop d'essais. Réessaie dans $wait s." else "Code incorrect."
                        }
                    }
                }) { Text("Valider") }
            },
            dismissButton = { TextButton(onClick = onCancel) { Text("Annuler") } }
        )
    }
}

@Composable
private fun KidsBar(title: String, onBack: () -> Unit) {
    Row(Modifier.statusBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Round(Ic.back, "Retour", KCard) { onBack() }
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// Vignette de contenu. « Validé » = autorisé par un parent ; sinon suggestion automatique non validée.
@Composable
private fun KidsCard(hit: Hit, onClick: () -> Unit) {
    val validated = Kids.approved(hit.url)
    Column(Modifier.width(160.dp).clip(RoundedCornerShape(16.dp)).background(KCard).clickable { onClick() }.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Thumbnail(hit.image, Modifier.fillMaxWidth().height(96.dp))
        Text(hit.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (validated) "✔ Validé" else "Suggestion", color = if (validated) KYellow else Sky, fontSize = 12.sp)
    }
}

@Composable
private fun KidsRow(hit: Hit, onClick: () -> Unit, end: @Composable () -> Unit = {}) {
    val validated = Kids.approved(hit.url)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(KCard).clickable { onClick() }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Thumbnail(hit.image, Modifier.width(120.dp).height(76.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.title, color = Color.White, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (validated) "✔ Validé par un parent" else "Suggestion non validée", color = if (validated) KYellow else Sky, fontSize = 12.sp)
            Text(hit.note, color = Sky, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

@Composable
private fun KidsHome(
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onCategory: (KidsCategory) -> Unit,
    onOpen: (Hit, String) -> Unit,
    onGames: () -> Unit,
    onExit: () -> Unit,
    onParent: () -> Unit
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(22.dp)).background(KCard).clickable { onExit() }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Ic.back, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Text("Quitter PDL Kids", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("PDL Kids 🌈", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(KCard).clickable { onParent() },
                contentAlignment = Alignment.Center
            ) { Text("🔒", fontSize = 22.sp) }
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text("Chercher une chanson, une histoire…") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.fillMaxWidth()
        )
        val picks = Kids.recommend()
        var starter by remember { mutableStateOf<List<Hit>>(emptyList()) }
        val starterCategory = Kids.categories.firstOrNull { it.kind == "video" && it.id !in Kids.hiddenCategories }
        LaunchedEffect(Kids.strict, Kids.age, Kids.sources, starterCategory?.id) {
            starter = emptyList()
            if (!Kids.strict && picks.isEmpty() && starterCategory != null) {
                starter = try {
                    KidsFeed.load(context, starterCategory, Kids.age, "", Kids.sources).first
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    emptyList()
                }
            }
        }
        if (picks.isEmpty() && starter.isNotEmpty() && starterCategory != null) {
            Text("Pour toi", color = KYellow, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Suggestions automatiques, non validées par un parent.", color = Sky, fontSize = 12.sp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(starter.take(12)) { hit -> KidsCard(hit) { onOpen(hit, starterCategory.id) } }
            }
        } else if (picks.isNotEmpty()) {
            Text("Pour toi", color = KYellow, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(picks) { item -> KidsCard(item.hit) { onOpen(item.hit, item.category) } }
            }
        } else {
            Text(
                if (Kids.strict) "Rien à regarder pour l'instant. Un parent peut ajouter des contenus avec le cadenas 🔒." else "Choisis une catégorie ci-dessous.",
                color = Sky,
                fontSize = 15.sp
            )
        }
        if (!Parental.on(context)) {
            Text("Parents : touchez le cadenas 🔒 pour créer votre code et régler PDL Kids.", color = Sky, fontSize = 13.sp)
        }
        if (Parental.wipeSeconds(context) >= 0L) {
            Text("Suppression des données demandée. Un parent peut l'annuler avec le cadenas 🔒.", color = KYellow, fontSize = 13.sp)
        }

        Text("Choisis ce que tu veux", color = KYellow, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        val games = KidsGames.visible()
        if (games.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF7B61FF)).clickable { onGames() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("🎮", fontSize = 34.sp)
                Column {
                    Text("Jeux", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(games.size.toString() + " jeux pour toi", color = Color(0xCCFFFFFF), fontSize = 12.sp)
                }
            }
        }
        Kids.categories.filter { it.id !in Kids.hiddenCategories }.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { cat ->
                    Column(
                        Modifier.weight(1f).height(112.dp).clip(RoundedCornerShape(20.dp)).background(cat.color).clickable { onCategory(cat) }.padding(12.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(cat.emoji, fontSize = 34.sp)
                        Text(cat.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                        val approved = Kids.inCategory(cat.id).size
                        if (approved > 0) Text(approved.toString() + " validés", color = Color(0xCCFFFFFF), fontSize = 11.sp)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// Catégorie : contenus validés, puis (mode élargi seulement) suggestions automatiques signalées comme non validées.
@Composable
private fun KidsCategoryScreen(category: KidsCategory, onBack: () -> Unit, onOpen: (Hit, List<Hit>) -> Unit) {
    val context = LocalContext.current
    val approved = Kids.inCategory(category.id).map { it.hit }
    var suggestions by remember(category.id) { mutableStateOf<List<Hit>>(emptyList()) }
    var loading by remember(category.id) { mutableStateOf(false) }
    var note by remember(category.id) { mutableStateOf("") }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(category.id, Kids.strict, Kids.sources, Kids.age, retry) {
        suggestions = emptyList()
        note = ""
        if (!Kids.strict && Kids.sources.any { it in category.sources }) {
            loading = true
            val result = try {
                KidsFeed.load(context, category, Kids.age, "", Kids.sources)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyList<Hit>() to "Impossible de charger les suggestions. Vérifie la connexion."
            }
            suggestions = result.first.filter { !Kids.approved(it.url) }
            note = result.second
            loading = false
        }
    }
    val all = approved + suggestions
    Column(Modifier.fillMaxSize()) {
        KidsBar(category.emoji + " " + category.label, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (category.id == "shorts" && all.isNotEmpty()) {
                Button(onClick = { onOpen(all[0], all) }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("▶ Lancer les shorts", fontSize = 17.sp) }
            }
            if (approved.isNotEmpty()) {
                Text("Validés par un parent", color = KYellow, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                KidsList(category, approved, all, onOpen)
            }
            if (!Kids.strict && Kids.sources.any { it in category.sources }) {
                Text("Suggestions automatiques", color = Sky, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Filtrées automatiquement mais non validées par un parent.", color = Sky, fontSize = 12.sp)
                if (loading) CircularProgressIndicator(color = KYellow)
                KidsList(category, suggestions, all, onOpen)
                if (!loading && suggestions.isEmpty()) {
                    Text("Aucune suggestion pour l'instant.", color = Sky)
                    TextButton(onClick = { retry += 1 }) { Text("Réessayer", color = KYellow) }
                }
                if (note.isNotEmpty()) Text(note, color = Sky, fontSize = 12.sp)
            }
            if (approved.isEmpty() && (Kids.strict || suggestions.isEmpty()) && !loading) {
                Text("Rien ici pour l'instant. Un parent peut ajouter des contenus avec le cadenas 🔒 sur l'accueil.", color = Sky, fontSize = 15.sp)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun KidsList(category: KidsCategory, list: List<Hit>, all: List<Hit>, onOpen: (Hit, List<Hit>) -> Unit) {
    if (category.kind == "image") {
        list.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { hit ->
                    Thumbnail(hit.image, Modifier.weight(1f).height(130.dp).clickable { onOpen(hit, all) })
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    } else {
        list.forEach { hit -> KidsRow(hit, { onOpen(hit, all) }) }
    }
}

@Composable
private fun KidsSearch(query: String, onBack: () -> Unit, onOpen: (Hit, String, List<Hit>) -> Unit) {
    val context = LocalContext.current
    val refused = Kids.blockedWords(context, query) || Parental.blockedText(context, query)
    val approved = if (refused) emptyList() else Kids.search(query)
    var auto by remember(query) { mutableStateOf<List<Pair<Hit, String>>>(emptyList()) }
    var loading by remember(query) { mutableStateOf(false) }
    var note by remember(query) { mutableStateOf("") }
    LaunchedEffect(query, Kids.strict, Kids.sources, Kids.age) {
        auto = emptyList()
        note = ""
        if (!refused && !Kids.strict && Kids.sources.isNotEmpty()) {
            loading = true
            val found = ArrayList<Pair<Hit, String>>()
            val notes = ArrayList<String>()
            Kids.categories.filter { cat -> cat.sources.any { it in Kids.sources } }.forEach { cat ->
                try {
                    val result = KidsFeed.load(context, cat, Kids.age, query, Kids.sources)
                    result.first.take(6).forEach { found.add(it to cat.id) }
                    if (result.second.isNotEmpty()) notes.add(result.second)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    notes.add("Une recherche a échoué. Vérifie la connexion.")
                }
            }
            auto = found.filter { !Kids.approved(it.first.url) }.distinctBy { it.first.url }
            note = notes.distinct().joinToString(" ")
            loading = false
        }
    }
    Column(Modifier.fillMaxSize()) {
        KidsBar("« $query »", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (refused) {
                Text("Cette recherche n'est pas possible dans PDL Kids.", color = Alert, fontSize = 16.sp)
            } else {
                approved.forEach { item -> KidsRow(item.hit, { onOpen(item.hit, item.category, approved.map { it.hit }) }) }
                if (!Kids.strict && Kids.sources.isNotEmpty()) {
                    if (auto.isNotEmpty() || loading) Text("Suggestions non validées par un parent", color = Sky, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    if (loading) CircularProgressIndicator(color = KYellow)
                    auto.forEach { (hit, id) -> KidsRow(hit, { onOpen(hit, id, auto.map { it.first }) }) }
                }
                if (approved.isEmpty() && auto.isEmpty() && !loading) {
                    Text(
                        if (Kids.strict) "Aucun contenu validé ne correspond. Un parent peut en ajouter avec le cadenas 🔒." else "Aucun résultat. Essaie d'autres mots.",
                        color = Sky,
                        fontSize = 15.sp
                    )
                }
                if (note.isNotEmpty()) Text(note, color = Sky, fontSize = 12.sp)
            }
        }
    }
}

// Lecteur : réutilise WatchScreen (lecture, plein écran, fenêtre flottante). Gère préparation et erreurs.
@Composable
private fun KidsWatch(onBack: () -> Unit) {
    val context = LocalContext.current
    if (Playback.active && !Playback.preparing) {
        WatchScreen(onBack)
    } else {
        Column(Modifier.fillMaxSize().background(KBg).padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (Playback.errorText.isNotEmpty() && !Playback.preparing) {
                Text("😕", fontSize = 48.sp)
                Text(Playback.errorText, color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { Playback.retry(context) }) { Text("Réessayer") }
            } else {
                CircularProgressIndicator(color = KYellow)
                Spacer(Modifier.height(12.dp))
                Text("Préparation…", color = Color.White, fontSize = 17.sp)
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onBack) { Text("Retour", color = KYellow) }
        }
    }
}

// Shorts verticaux : un seul lecteur actif à la fois, la page suivante s'ouvre à la fin de la vidéo.
@Composable
private fun KidsShorts(list: List<Hit>, start: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = start.coerceIn(0, maxOf(list.size - 1, 0))) { list.size }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val hit = list[page]
            val active = pager.currentPage == page
            var address by remember(hit.url) { mutableStateOf<String?>(null) }
            var problem by remember(hit.url) { mutableStateOf("") }
            LaunchedEffect(active, hit.url) {
                if (active && address == null && problem.isEmpty()) {
                    var reason = ""
                    val found = withContext(Dispatchers.IO) {
                        try {
                            Finder.stream(hit)
                        } catch (e: Exception) {
                            reason = Sources.sentence(hit.source, e)
                            null
                        } catch (e: LinkageError) {
                            null
                        }
                    }
                    if (found != null) {
                        address = found
                        Kids.notePlay(context, hit)
                    } else {
                        problem = if (reason.isNotEmpty()) reason else "Lecture impossible pour l'instant."
                    }
                }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val ready = address
                if (active && ready != null && problem.isEmpty()) {
                    NativeVideo(ready, emptyMap(), onDone = {
                        if (page + 1 < list.size) scope.launch { pager.animateScrollToPage(page + 1) }
                    }) { problem = "Lecture impossible pour cette vidéo." }
                } else {
                    Thumbnail(hit.image, Modifier.fillMaxSize())
                    if (problem.isNotEmpty()) {
                        Text(problem, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.background(Color(0xAA000000)).padding(12.dp))
                    } else if (active) {
                        CircularProgressIndicator(color = KYellow)
                    }
                }
                Text(
                    hit.title,
                    color = Color.White,
                    fontSize = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x99000000)).padding(12.dp)
                )
            }
        }
        Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { Round(Ic.back, "Retour", Color(0x99000000)) { onBack() } }
    }
}

@Composable
private fun KidsImage(hit: Hit, onBack: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, hit.url) {
        value = loadThumb(hit.url) ?: hit.image?.let { loadThumb(it) }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val image = bitmap
        if (image != null) {
            Image(bitmap = image, contentDescription = hit.title, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            CircularProgressIndicator(color = KYellow, modifier = Modifier.align(Alignment.Center))
        }
        Box(Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp)) { Round(Ic.back, "Retour", Color(0x99000000)) { onBack() } }
        Text(
            hit.title + "\n" + hit.note,
            color = Color.White,
            fontSize = 13.sp,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x99000000)).padding(12.dp)
        )
    }
}

// Lecture d'un livre : navigateur limité au site du livre, sans barre d'adresse, sans JavaScript.
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun KidsReader(hit: Hit, onBack: () -> Unit) {
    var problem by remember(hit.url) { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        KidsBar(hit.title, onBack)
        if (problem.isNotEmpty()) Text(problem, color = Alert, modifier = Modifier.padding(16.dp))
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(web: WebView, request: WebResourceRequest): Boolean = !Kids.allowsWeb(request.url.toString())

                        override fun onReceivedError(web: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) problem = "Impossible d'ouvrir ce livre. Vérifie la connexion."
                        }
                    }
                    loadUrl(hit.url)
                }
            },
            onRelease = { it.destroy() },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

// ---------- Espace parent ----------

@Composable
private fun KidsApprove(hit: Hit, firstCategory: String, onClose: () -> Unit) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(firstCategory) }
    var from by remember { mutableStateOf(Kids.age) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Autoriser ce contenu ?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hit.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Catégorie")
                Column(Modifier.verticalScroll(rememberScrollState()).height(150.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Kids.categories.forEach { cat ->
                        FilterChip(selected = chosen == cat.id, onClick = { chosen = cat.id }, label = { Text(cat.emoji + " " + cat.label) })
                    }
                }
                Text("À partir de")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Kids.ages.forEachIndexed { index, label ->
                        FilterChip(selected = from == index, onClick = { from = index }, label = { Text(label, fontSize = 12.sp) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Kids.approve(context, hit, chosen, from)
                onClose()
            }) { Text("Autoriser") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } }
    )
}

@Composable
private fun ParentTitle(text: String) {
    Text(text, color = KYellow, fontSize = 18.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun KidsParent(model: AppModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var explore by remember { mutableStateOf(Kids.categories[0]) }
    var typed by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var local by remember { mutableStateOf<List<Hit>?>(null) }
    var approving by remember { mutableStateOf<Pair<Hit, String>?>(null) }
    var word by remember { mutableStateOf("") }

    fun search() {
        loading = true
        note = ""
        scope.launch {
            val result = try {
                KidsFeed.load(context, explore, Kids.age, typed, explore.sources)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyList<Hit>() to "Recherche impossible. Vérifie la connexion."
            }
            results = result.first
            note = if (result.first.isEmpty() && result.second.isEmpty()) "Aucun résultat." else result.second
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour", KCard) { onBack() }
            Text("Espace parent", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        var recovery by remember { mutableStateOf(Parental.hasRecovery(context)) }
        var adding by remember { mutableStateOf(false) }
        var wipeLeft by remember { mutableStateOf(Parental.wipeSeconds(context)) }
        if (wipeLeft >= 0L) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(KCard).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Suppression des données demandée", color = KYellow, fontWeight = FontWeight.Bold)
                Text("Quelqu'un a demandé la suppression des données de PDL Kids (code, questions, réglages). Annule si ce n'était pas toi.", color = Color.White, fontSize = 13.sp)
                TextButton(onClick = {
                    Parental.cancelWipe(context)
                    wipeLeft = -1L
                }) { Text("Annuler la demande", color = KYellow) }
            }
        }
        if (!recovery) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(KCard).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Questions de secours", color = KYellow, fontWeight = FontWeight.Bold)
                Text("Ajoute 2 questions : elles permettent de créer un nouveau code si tu l'oublies.", color = Color.White, fontSize = 13.sp)
                TextButton(onClick = { adding = true }) { Text("Ajouter maintenant", color = KYellow) }
            }
        }
        if (adding) {
            RecoveryDialog(false, {
                adding = false
                recovery = true
            }) { adding = false }
        }

        ParentTitle("Âge de l'enfant")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Kids.ages.forEachIndexed { index, label ->
                FilterChip(selected = Kids.age == index, onClick = { Kids.setAge(context, index) }, label = { Text(label, fontSize = 12.sp) })
            }
        }
        ParentTitle("Mode des contenus")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mode strict", color = Color.White)
                Text(
                    if (Kids.strict) "Seuls les contenus que tu as validés sont montrés." else "Mode élargi : des suggestions automatiques sont ajoutées. Elles sont filtrées par mots mais NE SONT PAS validées : surveille l'usage.",
                    color = Sky,
                    fontSize = 12.sp
                )
            }
            Switch(checked = Kids.strict, onCheckedChange = { Kids.setStrict(context, it) })
        }
        if (!Kids.strict) {
            Text("Sources utilisées pour les suggestions", color = Color.White)
            Kids.allSources.forEach { name ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = Color.White, modifier = Modifier.weight(1f))
                    Switch(checked = name in Kids.sources, onCheckedChange = { Kids.toggleSource(context, name) })
                }
            }
        }
        ParentTitle("Catégories visibles")
        Kids.categories.forEach { cat ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(cat.emoji + " " + cat.label, color = Color.White, modifier = Modifier.weight(1f))
                Switch(checked = cat.id !in Kids.hiddenCategories, onCheckedChange = { Kids.toggleCategory(context, cat.id) })
            }
        }
        if (KidsGames.all.isNotEmpty()) {
        ParentTitle("Jeux de PDL Kids")
        KidsGames.all.forEach { game ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(game.emoji + " " + game.title, color = Color.White)
                    Text("À partir de " + Kids.ages[game.age], color = Sky, fontSize = 12.sp)
                }
                Switch(checked = game.id !in KidsGames.off, onCheckedChange = { KidsGames.toggle(context, game.id) })
            }
        }
        }
        ParentTitle("Chercher et valider")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Kids.categories.forEach { cat ->
                FilterChip(selected = explore.id == cat.id, onClick = { explore = cat; results = emptyList(); note = "" }, label = { Text(cat.emoji + " " + cat.label, maxLines = 1, softWrap = false) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                singleLine = true,
                placeholder = { Text("Mots à chercher (facultatif)") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { search() }, enabled = !loading) { Text("Chercher") }
        }
        if (loading) CircularProgressIndicator(color = KYellow)
        if (note.isNotEmpty()) Text(note, color = Sky, fontSize = 12.sp)
        results.forEach { hit ->
            val done = Kids.approved(hit.url)
            KidsRow(hit, {}) {
                TextButton(onClick = { if (done) Kids.remove(context, hit.url) else approving = hit to explore.id }) {
                    Text(if (done) "Retirer" else "Autoriser", color = KYellow)
                }
            }
        }
        ParentTitle("Mes téléchargements")
        val files = local
        if (files == null) {
            Button(onClick = {
                scope.launch {
                    local = withContext(Dispatchers.IO) {
                        Library.load(context).filter { it.kind == "video" || it.kind == "audio" }.map {
                            Hit(cleanName(it.name), it.uri.toString(), "Mes fichiers", null, it.uri.toString(), it.kind == "audio", "Local")
                        }
                    }
                }
            }) { Text("Afficher mes fichiers") }
        } else if (files.isEmpty()) {
            Text("Aucun fichier vidéo ou audio téléchargé.", color = Sky)
        } else {
            files.forEach { hit ->
                val done = Kids.approved(hit.url)
                KidsRow(hit, {}) {
                    TextButton(onClick = { if (done) Kids.remove(context, hit.url) else approving = hit to (if (hit.audio) "music" else "videos") }) {
                        Text(if (done) "Retirer" else "Autoriser", color = KYellow)
                    }
                }
            }
        }
        ParentTitle("Contenus validés (" + Kids.items.size + ")")
        if (Kids.items.isEmpty()) Text("Aucun contenu validé pour l'instant.", color = Sky)
        Kids.items.forEach { item ->
            val cat = Kids.category(item.category)
            KidsRow(item.hit, {}) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(cat.emoji + " " + Kids.ages[item.age], color = Color.White, fontSize = 11.sp)
                    TextButton(onClick = { Kids.remove(context, item.hit.url) }) { Text("Retirer", color = KYellow) }
                }
            }
        }
        ParentTitle("Mots bloqués en plus")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = word, onValueChange = { word = it }, singleLine = true, placeholder = { Text("Un mot") }, modifier = Modifier.weight(1f))
            Button(onClick = {
                Kids.addWord(context, word)
                word = ""
            }) { Text("Ajouter") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Kids.words.forEach { w -> FilterChip(selected = true, onClick = { Kids.removeWord(context, w) }, label = { Text("$w ✕") }) }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                Playback.close()
                Kids.disable(context)
                model.screen = "home"
            },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("Quitter le mode Kids") }
        Spacer(Modifier.height(24.dp))
    }
    approving?.let { (hit, id) -> KidsApprove(hit, id) { approving = null } }
}

@Composable
private fun KidsGamesScreen(onBack: () -> Unit, onPlay: (KidsGame) -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = KidsGames.visible().filter { query.isBlank() || it.title.contains(query.trim(), true) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour", KCard) { onBack() }
            Text("Jeux 🎮", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Chercher un jeu") },
            modifier = Modifier.fillMaxWidth()
        )
        if (shown.isEmpty()) Text("Aucun jeu ne correspond.", color = Sky)
        shown.forEach { game ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(game.color).clickable { onPlay(game) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(game.emoji, fontSize = 40.sp)
                Column {
                    Text(game.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(game.note, color = Color(0xE6FFFFFF), fontSize = 13.sp)
                }
            }
        }
    }
}
