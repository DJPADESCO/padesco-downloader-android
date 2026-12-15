package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ShopScreen(model: AppModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var catalog by remember { mutableStateOf<ShopCatalog>(Shop.catalogs[0]) }
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<ShopApp>>(emptyList()) }
    var next by remember { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var installing by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }

    fun load(reset: Boolean) {
        val word = query
        if (word.isBlank() || loading) return
        val chosen = catalog
        val start = if (reset) 0 else (next ?: return)
        scope.launch {
            loading = true
            note = ""
            if (reset) apps = emptyList()
            try {
                val page = withContext(Dispatchers.IO) { chosen.search(word, start) }
                val found = page.apps.filter { Shop.allowed(context, it) }
                apps = if (reset) found else apps + found.filter { fresh -> apps.none { it.pkg == fresh.pkg } }
                next = page.next
                if (apps.isEmpty()) note = "Aucune application trouvée. Essaie d'autres mots."
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                note = Errors.explain(context, e)
            } finally {
                loading = false
            }
        }
    }

    fun search(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        text = clean
        query = clean
        load(true)
    }

    fun install(app: ShopApp) {
        if (installing != null) return
        val source = Shop.catalogs.firstOrNull { it.id == app.source } ?: return
        installing = app.pkg
        progress = 0f
        note = ""
        scope.launch {
            try {
                val opened = withContext(Dispatchers.IO) { Shop.install(context, app, source) { progress = it } }
                note = if (opened) "Valide l'installation sur l'écran d'Android." else "Autorise PDL à installer des applications, puis touche Installer."
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                note = Errors.explain(context, e)
            } finally {
                installing = null
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour") { model.goBack() }
            Text("Applications", color = InkMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Text("Applications gratuites de F-Droid et du magasin officiel d'Aptoide.", color = InkSoft, fontSize = 13.sp)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Chercher une application", color = Grey, maxLines = 1) },
            leadingIcon = { Icon(Ic.search, contentDescription = null, tint = InkSoft) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search(text) }),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Shop.catalogs.forEach { item ->
                FilterChip(
                    selected = catalog.id == item.id,
                    onClick = {
                        catalog = item
                        load(true)
                    },
                    label = { Text(item.label, maxLines = 1, softWrap = false) }
                )
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Shop.themes.forEach { theme ->
                FilterChip(selected = false, onClick = { search(theme) }, label = { Text(theme, maxLines = 1, softWrap = false) })
            }
        }
        if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Orange, trackColor = InkTile)
        if (note.isNotEmpty()) Text(note, color = InkAlert, fontSize = 13.sp)
        if (apps.isEmpty() && !loading && note.isEmpty()) {
            Text("Cherche une application ou choisis un thème.", color = InkSoft, fontSize = 14.sp)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(apps, key = { it.source + it.pkg }) { app ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Thumbnail(app.icon, Modifier.size(52.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(app.name, color = InkMain, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (app.summary.isNotEmpty()) Text(app.summary, color = InkSoft, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val detail = listOfNotNull(if (app.size > 0) formatSize(app.size) else null, Shop.catalogs.firstOrNull { it.id == app.source }?.label).joinToString(" · ")
                        Text(detail, color = InkSoft, fontSize = 11.sp, maxLines = 1)
                        if (installing == app.pkg) {
                            LinearProgressIndicator(
                                progress = { (progress / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = Orange,
                                trackColor = Selected
                            )
                        }
                    }
                    Button(onClick = { install(app) }, enabled = installing == null) {
                        Text(if (installing == app.pkg) progress.toInt().toString() + " %" else "Installer", maxLines = 1, softWrap = false)
                    }
                }
            }
            if (next != null) {
                item {
                    OutlinedButton(onClick = { load(false) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                        Text("Voir plus", color = InkMain, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
