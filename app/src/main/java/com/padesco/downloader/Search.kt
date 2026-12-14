package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.delay
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Hit(
    val title: String,
    val url: String,
    val note: String,
    val image: String?,
    val embed: String,
    val audio: Boolean,
    val source: String,
    val views: Long = -1,
    val date: String = "",
    val watch: Boolean = false
)

object Finder {
    val sources: List<Pair<String, (String) -> List<Hit>>> = listOf(
        "YouTube" to { query -> Tube.search("YouTube", query) },
        "SoundCloud" to { query -> Tube.search("SoundCloud", query) },
        "Dailymotion" to ::dailymotion,
        "Bandcamp" to { query -> Tube.search("Bandcamp", query) },
        "Internet Archive" to ::archive,
        "PeerTube" to ::peertube,
        "Wikimedia" to ::commons,
        "Podcasts" to { query -> Extra.podcasts(query) },
        "Audius" to Extra::audius,
        "NASA" to { query -> Extra.nasa(query) },
        "Openverse" to { query -> Extra.openverse(query) },
        "Jamendo" to Extra::jamendo
    )

    private fun boost(name: String): Double = when (name) {
        "YouTube" -> 1.0
        "SoundCloud" -> 0.3
        "Dailymotion" -> 0.1
        else -> 0.0
    }

    fun mix(found: Map<String, List<Hit>>): List<Hit> {
        val scored = ArrayList<Pair<Double, Hit>>()
        sources.forEach { (name, _) ->
            val list = found[name] ?: return@forEach
            val top = list.maxOfOrNull { it.views } ?: -1L
            list.forEachIndexed { index, hit ->
                val position = 1.0 - index.toDouble() / maxOf(list.size, 1)
                val popular = if (hit.views >= 0 && top > 0) Math.log10(hit.views + 1.0) / Math.log10(top + 1.0) else position * 0.5
                scored.add((0.6 * position + 0.4 * popular + boost(name)) to hit)
            }
        }
        return scored.sortedByDescending { it.first }.map { it.second }.distinctBy { it.url }
    }

    fun stream(hit: Hit, maxHeight: Int = 720): String? {
        if (Sources.disabled(hit.source)) throw SourceException("disabled", 0, hit.source)
        return when (hit.source) {
            "YouTube", "SoundCloud", "Bandcamp", "PeerTube" -> Tube.stream(hit.url, hit.audio, maxHeight) ?: other(hit)
            "NASA", "Openverse", "Podcasts", "Audius" -> {
                Sources.probe(hit.url)
                hit.url
            }
            "Wikimedia", "Jamendo", "Local" -> hit.url
            else -> other(hit)
        }
    }

    private fun other(hit: Hit): String? = try {
        Engine.analyze(hit.url).preview
    } catch (e: Exception) {
        null
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun json(address: String, source: String): JSONObject = JSONObject(Sources.get(address, source, 10000, 20000))

    fun note(source: String, seconds: Long, author: String?): String =
        listOfNotNull(
            source,
            seconds.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) },
            author?.ifEmpty { null }
        ).joinToString(" · ")

    fun suggest(query: String): List<String> {
        val connection = URL("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=fr&q=" + encode(query)).openConnection() as HttpURLConnection
        connection.connectTimeout = 4000
        connection.readTimeout = 4000
        return try {
            val raw = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val list = org.json.JSONArray(raw).getJSONArray(1)
            (0 until list.length()).map { list.getString(it) }.take(8)
        } catch (e: Exception) {
            emptyList()
        } finally {
            connection.disconnect()
        }
    }

    fun archive(query: String): List<Hit> {
        val words = query.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim()
        if (words.isEmpty()) return emptyList()
        val terms = encode("($words) AND mediatype:(movies OR audio)")
        val docs = json("https://archive.org/advancedsearch.php?q=$terms&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=mediatype&fl%5B%5D=downloads&fl%5B%5D=publicdate&sort%5B%5D=downloads+desc&rows=15&output=json", "Internet Archive")
            .getJSONObject("response").getJSONArray("docs")
        return (0 until docs.length()).map { index ->
            val doc = docs.getJSONObject(index)
            val id = doc.getString("identifier")
            Hit(
                doc.optString("title", id),
                "https://archive.org/details/$id",
                "Internet Archive",
                "https://archive.org/services/img/$id",
                "https://archive.org/embed/$id",
                doc.optString("mediatype") == "audio",
                "Internet Archive",
                doc.optLong("downloads", -1),
                agoIso(doc.optString("publicdate"))
            )
        }
    }

    fun dailymotion(query: String): List<Hit> {
        val list = json("https://api.dailymotion.com/videos?search=${encode(query)}&fields=id,title,url,thumbnail_480_url,duration,owner.screenname,views_total,created_time&limit=15", "Dailymotion")
            .getJSONArray("list")
        return (0 until list.length()).map { index ->
            val item = list.getJSONObject(index)
            Hit(
                item.optString("title"),
                item.getString("url"),
                note("Dailymotion", item.optLong("duration"), item.optString("owner.screenname")),
                item.optString("thumbnail_480_url").ifEmpty { null },
                "https://www.dailymotion.com/embed/video/" + item.getString("id"),
                false,
                "Dailymotion",
                item.optLong("views_total", -1),
                item.optLong("created_time").takeIf { it > 0 }?.let { agoSince(it) } ?: ""
            )
        }
    }

    fun peertube(query: String): List<Hit> {
        val data = json("https://sepiasearch.org/api/v1/search/videos?search=${encode(query)}&count=15&nsfw=false", "PeerTube")
            .getJSONArray("data")
        return (0 until data.length()).map { index ->
            val item = data.getJSONObject(index)
            val address = item.getString("url")
            Hit(
                item.optString("name"),
                address,
                note("PeerTube", item.optLong("duration"), item.optJSONObject("account")?.optString("displayName")),
                item.optString("thumbnailUrl").ifEmpty { null },
                item.optString("embedUrl").ifEmpty { address },
                false,
                "PeerTube",
                item.optLong("views", -1),
                agoIso(item.optString("publishedAt"))
            )
        }
    }

    private fun commons(query: String): List<Hit> {
        val search = encode("filetype:audio|video $query")
        val pages = json("https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=15&gsrsearch=$search&prop=imageinfo&iiprop=url%7Cmime%7Cthumburl&iiurlwidth=320", "Wikimedia")
            .optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        return pages.keys().asSequence().map { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }.mapNotNull { page ->
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
            val address = info.optString("url")
            if (address.isEmpty()) return@mapNotNull null
            val mime = info.optString("mime")
            Hit(
                page.optString("title").removePrefix("File:").substringBeforeLast('.'),
                address,
                "Wikimedia",
                info.optString("thumburl").ifEmpty { null },
                address,
                mime.startsWith("audio") || mime == "application/ogg",
                "Wikimedia"
            )
        }.toList()
    }
}

@Composable
fun ResultsScreen(model: AppModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(model.query, refresh) {
        val query = model.query
        if (model.searched == query && refresh == 0) return@LaunchedEffect
        if (refresh == 0) Tube.pages = 1
        Taste.add(context, query)
        model.sourceNote = ""
        if (Parental.blockedText(context, query)) {
            model.hits = emptyList()
            model.searchNote = "Recherche bloquée par le contrôle parental."
            return@LaunchedEffect
        }
        model.hits = emptyList()
        model.kind = "all"
        model.searchNote = ""
        model.searching = true
        val found = HashMap<String, List<Hit>>()
        var failure: Exception? = null
        val failed = LinkedHashMap<String, String>()
        coroutineScope {
            Sources.active().forEach { (name, search) ->
                launch {
                    try {
                        found[name] = withContext(Dispatchers.IO) { search(query) }.filter { !Parental.blockedHit(context, it.url, it.title) }
                        model.hits = Finder.mix(found)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        failure = e
                        failed[name] = Sources.reason(e)
                    } catch (e: LinkageError) {
                    }
                }
            }
        }
        val error = failure
        model.sourceNote = Sources.summary(failed, Finder.sources.map { it.first }.filter { Sources.disabled(it) })
        if (model.hits.isEmpty()) {
            model.searchNote = if (error != null) Errors.explain(context, error) else "Aucun résultat. Essaie d'autres mots."
        } else {
            model.searched = query
        }
        model.searching = false
    }
    val focusManager = LocalFocusManager.current
    var text by remember(model.query) { mutableStateOf(model.query) }
    var focused by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    fun submit(value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) return
        focusManager.clearFocus()
        text = clean
        Tube.pages = 1
        model.query = clean
    }
    LaunchedEffect(text, focused) {
        if (!focused || text.isBlank() || Kids.on) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        suggestions = withContext(Dispatchers.IO) { Finder.suggest(text.trim()) }.filter { !Parental.blockedText(context, it) }
    }
    var span by remember { mutableStateOf("all") }
    val shown = model.hits.filter { model.kind == "all" || (model.kind == "audio" && (it.audio || it.source == "YouTube")) || (model.kind == "video" && !it.audio) }.filter {
        val seconds = hitSeconds(it)
        when (span) {
            "short" -> seconds != null && seconds < 240
            "middle" -> seconds != null && seconds in 240..1200
            "long" -> seconds != null && seconds > 1200
            else -> true
        }
    }
    val activeCount = DownloadHub.items.collectAsState().value.count { it.state == "running" || it.state == "queued" }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { onBack() }, modifier = Modifier.size(36.dp)) {
                Icon(Ic.back, contentDescription = "Retour", tint = InkMain, modifier = Modifier.size(20.dp))
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text("Chercher une vidéo ou une chanson", color = Grey, maxLines = 1) },
                leadingIcon = { Icon(Ic.search, contentDescription = null, tint = InkSoft) },
                trailingIcon = {
                    if (text.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { text = "" }, modifier = Modifier.size(32.dp)) {
                            Icon(Ic.close, contentDescription = "Effacer", tint = InkSoft, modifier = Modifier.size(18.dp))
                        }
                        Box(Modifier.padding(end = 6.dp, start = 2.dp)) { Round(Ic.search, "Chercher", Orange, Navy) { submit(text) } }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }
            )
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { model.screen = "download" }, contentAlignment = Alignment.Center) {
                Icon(Ic.download, contentDescription = "Téléchargements", tint = InkMain, modifier = Modifier.size(24.dp))
                if (activeCount > 0) {
                    Text(
                        activeCount.toString(),
                        color = Navy,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Orange).padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        }
        if (focused) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(suggestions) { word ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { submit(word) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Ic.search, contentDescription = null, tint = InkSoft, modifier = Modifier.size(20.dp))
                        Text(word, color = InkMain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all" to "Tout", "audio" to "Chansons", "video" to "Vidéos").forEach { (value, label) ->
                FilterChip(selected = model.kind == value, onClick = { model.kind = value }, label = { Text(label, maxLines = 1, softWrap = false) })
            }
            listOf("short" to "Moins de 4 min", "middle" to "4 à 20 min", "long" to "Plus de 20 min").forEach { (value, label) ->
                FilterChip(selected = span == value, onClick = { span = if (span == value) "all" else value }, label = { Text(label, maxLines = 1, softWrap = false) })
            }
        }
        if (model.searching) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Orange, trackColor = InkTile)
        if (model.searchNote.isNotEmpty()) Text(model.searchNote, color = InkAlert)
        if (model.sourceNote.isNotEmpty()) Text(model.sourceNote, color = InkSoft, fontSize = 13.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(26.dp)) {
            items(shown) { hit ->
                VideoCard(hit, model, "results")
            }
            item {
                OutlinedButton(onClick = {
                    Tube.pages = minOf(Tube.pages + 1, 4)
                    refresh += 1
                }, modifier = Modifier.fillMaxWidth()) {
                    Text("Voir plus de résultats", color = InkMain, maxLines = 1, softWrap = false)
                }
            }
            item {
                OutlinedButton(onClick = { refresh += 1 }, modifier = Modifier.fillMaxWidth()) {
                    Text("Actualiser les résultats", color = InkMain, maxLines = 1, softWrap = false)
                }
            }
        }
        if (!Kids.on) Row(
            Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Voir aussi sur", color = InkSoft, fontSize = 13.sp, maxLines = 1, softWrap = false)
            val words = URLEncoder.encode(model.query, "UTF-8")
            listOf(
                "TikTok" to "https://www.tiktok.com/search?q=$words",
                "Le web" to "https://duckduckgo.com/?q=$words"
            ).forEach { (label, address) ->
                OutlinedButton(onClick = { model.openWeb(address) }) { Text(label, color = InkMain, maxLines = 1, softWrap = false) }
            }
        }
        }
    }
}

@Composable
fun SampleScreen(model: AppModel, onBack: () -> Unit, onChoose: (String) -> Unit) {
    val hit = model.hit ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    val off = Sources.disabled(hit.source)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TopBar("Aperçu") { onBack() }
        Thumbnail(hit.image, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Text(hit.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(hit.note, color = Sky, fontSize = 15.sp)
        if (off) Text(Sources.sentence(hit.source, SourceException("disabled", 0, "")), color = Alert)
        if (problem.isNotEmpty()) Text(problem, color = Alert)
        Button(
            onClick = {
                busy = true
                problem = ""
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
                    busy = false
                    if (address == null) {
                        val locked = hit.watch || hit.source in Status.info.watchOnly
                        problem = if (reason.isNotEmpty()) reason else (if (locked) "Lecture impossible pour l'instant. Réessaie plus tard." else "Impossible de lire ce contenu ici. Tu peux quand même le télécharger.") +
                            (if (Tube.lastError.isNotEmpty()) " (" + Tube.lastError + ")" else "")
                    } else {
                        val kind = if (hit.audio) "audio" else "video"
                        Taste.add(context, hit.title)
                        Playback.open(context, listOf(Item(Uri.parse(address), hit.title, "$kind/*", 0L, kind, false)), 0)
                        Playback.track(hit)
                        model.watchFrom = "sample"
                        model.screen = "watch"
                    }
                }
            },
            enabled = !busy && !off,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
        ) {
            Text(if (busy) "Préparation du lecteur..." else if (hit.audio) "Écouter" else "Regarder", fontSize = 17.sp)
        }
        if (hit.watch || hit.source in Status.info.watchOnly) {
            Text("Visionnage uniquement : le téléchargement n'est pas proposé pour ce contenu.", color = Sky, fontSize = 14.sp)
        } else {
            Button(onClick = {
                Sources.hint(hit)
                onChoose(hit.url)
            }, enabled = !off, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("Choisir le format et télécharger", fontSize = 17.sp)
            }
        }
    }
}
