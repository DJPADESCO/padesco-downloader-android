package com.padesco.downloader

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

class SearchEngine(val id: String, val name: String, val pattern: String)

class Site(val title: String, val url: String)

object Explorer {
    val engines = listOf(
        SearchEngine("google", "Google", "https://www.google.com/search?q="),
        SearchEngine("bing", "Bing", "https://www.bing.com/search?q="),
        SearchEngine("duck", "DuckDuckGo", "https://duckduckgo.com/?q="),
        SearchEngine("brave", "Brave", "https://search.brave.com/search?q="),
        SearchEngine("qwant", "Qwant", "https://www.qwant.com/?q="),
        SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q="),
        SearchEngine("yahoo", "Yahoo", "https://search.yahoo.com/search?p=")
    )

    private val defaults = listOf(
        Site("Wikipédia", "https://fr.m.wikipedia.org"),
        Site("YouTube", "https://m.youtube.com"),
        Site("Facebook", "https://m.facebook.com"),
        Site("Instagram", "https://www.instagram.com"),
        Site("TikTok", "https://www.tiktok.com"),
        Site("X", "https://x.com"),
        Site("Dailymotion", "https://www.dailymotion.com"),
        Site("Google Actualités", "https://news.google.com")
    )

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun engine(context: Context): SearchEngine {
        val id = prefs(context).getString("engine", "google")
        return engines.firstOrNull { it.id == id } ?: engines[0]
    }

    fun setEngine(context: Context, id: String) {
        prefs(context).edit().putString("engine", id).apply()
    }

    fun favorites(context: Context): List<Site> {
        val raw = prefs(context).getString("explorefaves", null) ?: return defaults
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { Site(array.getJSONObject(it).getString("title"), array.getJSONObject(it).getString("url")) }
        } catch (e: Exception) {
            defaults
        }
    }

    private fun saveFavorites(context: Context, list: List<Site>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("title", it.title).put("url", it.url)) }
        prefs(context).edit().putString("explorefaves", array.toString()).apply()
    }

    fun addFavorite(context: Context, address: String): List<Site> {
        val list = favorites(context)
        if (list.any { it.url == address }) return list
        val host = android.net.Uri.parse(address).host?.removePrefix("www.")?.removePrefix("m.") ?: address
        val next = list + Site(host, address)
        saveFavorites(context, next)
        return next
    }

    fun removeFavorite(context: Context, address: String): List<Site> {
        val next = favorites(context).filter { it.url != address }
        saveFavorites(context, next)
        return next
    }

    fun resetFavorites(context: Context): List<Site> {
        prefs(context).edit().remove("explorefaves").apply()
        return defaults
    }

    fun history(context: Context): List<String> =
        (prefs(context).getString("explorehistory", "") ?: "").split("\n").filter { it.isNotBlank() }

    fun addHistory(context: Context, text: String) {
        val next = (listOf(text) + history(context).filter { it != text }).take(12)
        prefs(context).edit().putString("explorehistory", next.joinToString("\n")).apply()
    }

    fun clearHistory(context: Context) {
        prefs(context).edit().remove("explorehistory").apply()
    }

    fun resolve(context: Context, typed: String): String {
        val text = typed.trim()
        val looksLikeAddress = !text.contains(" ") && (text.startsWith("http://", true) || text.startsWith("https://", true) || Regex("^([\\w-]+\\.)+[a-zA-Z]{2,}(:\\d+)?(/.*)?$").matches(text))
        if (looksLikeAddress) return if (text.startsWith("http", true)) text else "https://$text"
        val engine = engine(context)
        val open = if (Adult.allowed(context)) when (engine.id) {
            "google" -> "&safe=off"
            "bing" -> "&adlt=off"
            "duck" -> "&kp=-2"
            "yahoo" -> "&vm=p"
            else -> ""
        } else ""
        return engine.pattern + URLEncoder.encode(text, "UTF-8") + open
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExplorerScreen(model: AppModel) {
    val context = LocalContext.current
    var typed by remember { mutableStateOf("") }
    var engine by remember { mutableStateOf(Explorer.engine(context)) }
    var favorites by remember { mutableStateOf(Explorer.favorites(context)) }
    var history by remember { mutableStateOf(Explorer.history(context)) }
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var adultAsk by remember { mutableStateOf(false) }
    if (adultAsk) AdultDialog { adultAsk = false }

    fun open(address: String, label: String) {
        if (Parental.blockedAddress(context, address) || Parental.blockedText(context, label)) {
            note = if (Adult.allowed(context)) "Bloqué par le contrôle parental." else "Bloqué : contenus adultes désactivés. Active-les avec l'interrupteur plus bas."
            return
        }
        note = ""
        Explorer.addHistory(context, label)
        history = Explorer.history(context)
        model.openWeb(address)
    }

    fun go() {
        if (typed.isBlank()) return
        open(Explorer.resolve(context, typed), typed.trim())
    }

    if (adding) {
        var address by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Ajouter un favori") },
            text = {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    placeholder = { Text("exemple.com") },
                    singleLine = true
                )
            },
            confirmButton = {
                PdlLinkButton(onClick = {
                    val full = Explorer.resolve(context, address)
                    if (address.isNotBlank() && !full.startsWith(Explorer.engine(context).pattern)) {
                        favorites = Explorer.addFavorite(context, full)
                        adding = false
                    } else {
                        note = "Entre une adresse de site, par exemple exemple.com."
                        adding = false
                    }
                }) { Text("Ajouter") }
            },
            dismissButton = { PdlLinkButton(onClick = { adding = false }) { Text("Annuler") } }
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MenuButton(model)
            Text("Explorer", color = InkMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            placeholder = { Text("Chercher ou entrer une adresse", color = Grey) },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { go() }),
            leadingIcon = { Icon(Ic.globe, contentDescription = null, tint = InkSoft) },
            trailingIcon = {
                Box(Modifier.padding(end = 6.dp)) {
                    if (typed.isEmpty()) Round(Ic.search, "Chercher", Orange, Navy) { go() } else Round(Ic.close, "Effacer") { typed = "" }
                }
            },
            modifier = Modifier.fillMaxWidth().tourTarget("explore.field")
        )
        if (typed.isNotBlank()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Orange).clickable { go() }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Ic.search, contentDescription = null, tint = Navy, modifier = Modifier.size(20.dp))
                Text(
                    if (Explorer.resolve(context, typed).startsWith(engine.pattern)) "Chercher avec ${engine.name}" else "Ouvrir ce site",
                    color = Navy,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (note.isNotEmpty()) Text(note, color = InkAlert, fontWeight = FontWeight.Bold)

        Column(Modifier.tourTarget("explore.engines"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Moteur de recherche", color = InkMain, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Explorer.engines.forEach { item ->
                    FilterChip(
                        selected = engine.id == item.id,
                        onClick = {
                            Explorer.setEngine(context, item.id)
                            engine = item
                        },
                        label = { Text(item.name, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Contenus adultes (18+)", color = InkMain, fontWeight = FontWeight.Bold)
                Text(if (Adult.enabled) "Activés. Désactive-les ici à tout moment." else "Désactivés. Réservés aux majeurs.", color = InkSoft, fontSize = 13.sp)
            }
            Switch(checked = Adult.enabled, onCheckedChange = {
                note = ""
                if (it) adultAsk = true else Adult.disable(context)
            })
        }

        Column(Modifier.tourTarget("explore.favs"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Favoris", color = InkMain, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                PdlLinkButton(onClick = { editing = !editing }) { Text(if (editing) "Terminé" else "Modifier", color = InkMain) }
                Round(Ic.plus, "Ajouter un favori", Orange, Navy) { adding = true }
            }
            if (favorites.isEmpty()) {
                Text("Aucun favori. Touche + pour en ajouter.", color = InkSoft, fontSize = 14.sp)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                favorites.forEach { site ->
                    Row(
                        Modifier.shadow(2.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White)
                            .clickable {
                                if (editing) favorites = Explorer.removeFavorite(context, site.url) else open(site.url, site.title)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(28.dp).background(Navy, CircleShape), contentAlignment = Alignment.Center) {
                            Text(site.title.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                        Text(site.title, color = InkMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (editing) Icon(Ic.close, contentDescription = "Retirer", tint = InkAlert, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Récents", color = InkMain, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                PdlLinkButton(onClick = {
                    Explorer.clearHistory(context)
                    history = emptyList()
                }) { Text("Effacer", color = InkMain) }
            }
            history.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { open(Explorer.resolve(context, item), item) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Ic.search, contentDescription = null, tint = InkSoft, modifier = Modifier.size(20.dp))
                    Text(item, color = InkMain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Icon(Ic.next, contentDescription = null, tint = InkSoft, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
