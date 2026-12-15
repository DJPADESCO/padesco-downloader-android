package com.padesco.downloader

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import org.json.JSONObject

private class TvSource(val label: String, val url: String)

private class TvChannel(val name: String, val url: String, val logo: String, val group: String, val sources: List<String> = emptyList())

private val TvSources = listOf(
    TvSource("Togo", "https://iptv-org.github.io/iptv/countries/tg.m3u"),
    TvSource("Côte d'Ivoire", "https://iptv-org.github.io/iptv/countries/ci.m3u"),
    TvSource("Bénin", "https://iptv-org.github.io/iptv/countries/bj.m3u"),
    TvSource("Sénégal", "https://iptv-org.github.io/iptv/countries/sn.m3u"),
    TvSource("Cameroun", "https://iptv-org.github.io/iptv/countries/cm.m3u"),
    TvSource("France", "https://iptv-org.github.io/iptv/countries/fr.m3u"),
    TvSource("Films", "https://iptv-org.github.io/iptv/categories/movies.m3u"),
    TvSource("Séries", "https://iptv-org.github.io/iptv/categories/series.m3u"),
    TvSource("Monde", "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8")
)

private val TvSport = Regex("sport|foot|soccer|bein", RegexOption.IGNORE_CASE)

private val TvQuality = Regex("\\s*\\(\\d{3,4}[pi]\\)")

private val TvMemory = HashMap<String, List<TvChannel>>()

object TvFailures {
    private val times = HashMap<String, Long>()

    fun mark(url: String) {
        times[url] = System.currentTimeMillis()
    }

    fun clear(url: String) {
        times.remove(url)
    }

    fun unstable(url: String): Boolean {
        val time = times[url] ?: return false
        return System.currentTimeMillis() - time < 600000L
    }
}

object TvState {
    var open by mutableStateOf(false)
    internal var source by mutableStateOf(TvSources.first().label)
    internal var sport by mutableStateOf(false)
}

private fun tvAttribute(line: String, key: String): String =
    Regex(key + "=\"([^\"]*)\"").find(line)?.groupValues?.get(1) ?: ""

private fun parseTv(text: String): List<TvChannel> {
    val result = ArrayList<TvChannel>()
    var name = ""
    var logo = ""
    var group = ""
    var waiting = false
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.startsWith("#EXTINF")) {
            logo = tvAttribute(line, "tvg-logo")
            group = tvAttribute(line, "group-title")
            name = TvQuality.replace(line.substringAfterLast(",").trim(), "")
            waiting = true
        } else if (waiting && line.isNotEmpty() && !line.startsWith("#")) {
            if (line.startsWith("https://") && name.isNotEmpty()) result.add(TvChannel(name, line, logo, group))
            waiting = false
        }
    }
    return result
}

private const val TvCatalogUrl = "https://pdl-backend.vercel.app/tv.json"

private var TvCatalog: List<TvChannel>? = null

private fun loadCatalog(context: Context): List<TvChannel> {
    TvCatalog?.let { return it }
    val file = File(context.cacheDir, "tv-catalogue.json")
    val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < 21600000L
    val text = if (fresh) {
        file.readText()
    } else {
        try {
            Sources.get(TvCatalogUrl, "TV", 10000, 30000).also { file.writeText(it) }
        } catch (e: Exception) {
            if (file.exists()) file.readText() else throw e
        }
    }
    val array = JSONObject(text).getJSONArray("channels")
    val list = ArrayList<TvChannel>()
    for (i in 0 until array.length()) {
        val item = array.getJSONObject(i)
        val name = item.optString("name")
        val url = item.optString("url")
        if (name.isEmpty() || !url.startsWith("https://")) continue
        val tags = item.optJSONArray("sources")
        val labels = ArrayList<String>()
        if (tags != null) {
            for (j in 0 until tags.length()) labels.add(tags.getString(j))
        }
        list.add(TvChannel(name, url, item.optString("logo"), item.optString("group"), labels))
    }
    if (list.isEmpty()) throw SourceException("other", 0, "TV")
    TvCatalog = list
    return list
}

private fun loadTv(context: Context, source: TvSource): List<TvChannel> {
    TvMemory[source.label]?.let { return it }
    val catalog = try {
        loadCatalog(context)
    } catch (e: Exception) {
        null
    }
    if (catalog != null) {
        val tested = catalog.filter { source.label in it.sources }
        TvMemory[source.label] = tested
        return tested
    }
    val file = File(context.cacheDir, "tv-" + source.url.hashCode() + ".m3u")
    val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < 86400000L
    val text = if (fresh) {
        file.readText()
    } else {
        try {
            Sources.get(source.url, "TV", 10000, 30000).also { file.writeText(it) }
        } catch (e: Exception) {
            if (file.exists()) file.readText() else throw e
        }
    }
    val list = parseTv(text)
    if (list.isEmpty()) throw SourceException("other", 0, "TV")
    TvMemory[source.label] = list
    return list
}

private fun tvHit(channel: TvChannel): Hit = Hit(
    channel.name,
    channel.url,
    "TV en direct" + if (channel.group.isNotEmpty()) " · " + channel.group else "",
    if (channel.logo.isEmpty()) null else channel.logo,
    "",
    false,
    "TV",
    -1,
    "",
    true
)

internal fun tvHomeHits(context: Context): List<Hit> {
    val out = ArrayList<Hit>()
    for (label in listOf("Togo", "Côte d'Ivoire", "Bénin", "Sénégal", "Cameroun", "France")) {
        val source = TvSources.firstOrNull { it.label == label } ?: continue
        val list: List<TvChannel> = try {
            loadTv(context, source)
        } catch (e: Exception) {
            emptyList()
        }
        list
            .filter { it.logo.isNotEmpty() && !TvFailures.unstable(it.url) && !Parental.blockedText(context, it.name + " " + it.group) }
            .take(3)
            .forEach { out.add(tvHit(it)) }
    }
    return out
}

@Composable
fun TvScreen(model: AppModel) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var channels by remember { mutableStateOf<List<TvChannel>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    val source = TvSources.firstOrNull { it.label == TvState.source } ?: TvSources.first()

    BackHandler { TvState.open = false }

    LaunchedEffect(source.label, attempt) {
        failed = false
        channels = null
        val loaded = withContext(Dispatchers.IO) {
            try {
                loadTv(context, source)
            } catch (e: Exception) {
                null
            }
        }
        if (loaded == null) failed = true else channels = loaded
    }

    val current = channels
    val sport = TvState.sport
    val shown = remember(current, sport, query) {
        current?.filter { channel ->
            !Parental.blockedText(context, channel.name + " " + channel.group) &&
                (!sport || TvSport.containsMatchIn(channel.name + " " + channel.group)) &&
                (query.isBlank() || channel.name.contains(query.trim(), ignoreCase = true))
        }?.sortedBy { if (TvFailures.unstable(it.url)) 1 else 0 } ?: emptyList()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour") { TvState.open = false }
            Text("TV en direct", color = InkMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Rechercher une chaîne") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvSources.forEach { item ->
                TvChip(item.label, item.label == source.label) { TvState.source = item.label }
            }
            TvChip("Sport", sport) { TvState.sport = !TvState.sport }
        }
        if (current == null) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (failed) {
                    Text("Les chaînes sont momentanément indisponibles.", color = InkSoft, textAlign = TextAlign.Center)
                    OutlinedButton(onClick = { attempt += 1 }) { Text("Réessayer", fontWeight = FontWeight.Bold) }
                } else {
                    CircularProgressIndicator(color = InkSoft)
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = FloatingBarSpace + 24.dp)
            ) {
                if (shown.isEmpty()) {
                    item { Text("Aucune chaîne trouvée.", color = InkSoft) }
                }
                items(shown) { channel ->
                    TvRow(channel, TvFailures.unstable(channel.url)) {
                        TvFailures.clear(channel.url)
                        model.autoPlay = tvHit(channel)
                        model.screen = "watch"
                    }
                }
            }
        }
    }
}

@Composable
private fun TvChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (on) Blue else Navy)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TvRow(channel: TvChannel, unstable: Boolean, onClick: () -> Unit) {
    val logo by produceState<ImageBitmap?>(null, channel.logo) {
        value = if (channel.logo.isEmpty()) null else loadThumb(channel.logo)
    }
    Row(
        Modifier.fillMaxWidth().clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Navy), contentAlignment = Alignment.Center) {
            val image = logo
            if (image != null) {
                Image(bitmap = image, contentDescription = channel.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
            } else {
                Text(channel.name.take(2).uppercase(), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(channel.name, color = InkMain, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (unstable) {
                Text("instable", color = Danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            } else if (channel.group.isNotEmpty()) {
                Text(channel.group, color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (unstable) {
            OutlinedButton(onClick = onClick) { Text("Réessayer", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
