package com.padesco.downloader

import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Preview(item: Item, side: Int, scale: ContentScale, modifier: Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(item.uri, Size(side, side), null).asImageBitmap()
                } else if (item.kind == "image") {
                    val options = BitmapFactory.Options().apply { inSampleSize = 4 }
                    context.contentResolver.openInputStream(item.uri)?.use {
                        BitmapFactory.decodeStream(it, null, options)?.asImageBitmap()
                    }
                } else {
                    null
                }
            } catch (e: Exception) {
                null
            }
        }
    }
    Box(modifier.background(NavyLight), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(bitmap = image, contentDescription = null, contentScale = scale, modifier = Modifier.fillMaxSize())
        } else {
            Text(if (item.kind == "audio") "♪" else "▶", color = Sky, fontSize = 24.sp)
        }
    }
}

@Composable
fun LibraryScreen(model: AppModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf<Item?>(null) }
    var renaming by remember { mutableStateOf<Item?>(null) }
    var deleting by remember { mutableStateOf<Item?>(null) }
    var name by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var order by remember { mutableStateOf("recent") }
    var favorites by remember { mutableStateOf(Bonus.favorites(context)) }

    fun reload() {
        scope.launch {
            model.files = withContext(Dispatchers.IO) {
                try {
                    Library.load(context)
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
    }

    LaunchedEffect(Unit) { reload() }

    val matching = model.files.filter {
        (if (model.filter == "favorite") it.uri.toString() in favorites else it.kind == model.filter) &&
            it.name.contains(query.trim(), ignoreCase = true)
    }
    val shown = when (order) {
        "size" -> matching.sortedByDescending { it.size }
        "name" -> matching.sortedBy { it.name.lowercase() }
        else -> matching
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Mes fichiers", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("video" to "Vidéos", "audio" to "Musique", "image" to "Images", "file" to "Autres", "favorite" to "★").forEach { (value, label) ->
                FilterChip(selected = model.filter == value, onClick = { model.filter = value }, label = { Text(label) })
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Rechercher", color = Sky) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("recent" to "Récents", "size" to "Taille", "name" to "Nom").forEach { (value, label) ->
                FilterChip(selected = order == value, onClick = { order = value }, label = { Text(label) })
            }
        }
        if (notice.isNotEmpty()) Text(notice, color = Alert)
        if (shown.isEmpty()) Text("Rien ici pour l'instant.", color = Sky)
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(shown, key = { it.uri.toString() }) { item ->
                Reveal {
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (item.kind == "file") {
                            if (!Library.show(context, item)) notice = "Aucune application pour ouvrir ce fichier."
                        } else {
                            model.playing = shown
                            model.start = shown.indexOf(item)
                            model.screen = "watch"
                        }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Preview(item, 256, ContentScale.Crop, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(formatSize(item.size), color = Sky, fontSize = 12.sp)
                    }
                    TextButton(onClick = { favorites = Bonus.toggle(context, item.uri.toString()) }) {
                        Text(if (item.uri.toString() in favorites) "★" else "☆", color = Sky, fontSize = 20.sp)
                    }
                    TextButton(onClick = { menu = item }) { Text("⋮", color = Sky, fontSize = 22.sp) }
                }
                }
            }
        }
    }
    ToTopList(list)

    menu?.let { item ->
        AlertDialog(
            onDismissRequest = { menu = null },
            title = { Text(item.name, maxLines = 2, fontSize = 16.sp) },
            text = {
                Column {
                    TextButton(onClick = {
                        menu = null
                        if (!Library.share(context, item)) notice = "Envoi impossible."
                    }) { Text("Envoyer") }
                    TextButton(onClick = {
                        menu = null
                        if (!Bonus.whatsapp(context, item.uri, item.mime)) notice = "WhatsApp n'est pas disponible."
                    }) { Text("Envoyer sur WhatsApp") }
                    TextButton(onClick = {
                        menu = null
                        if (!Library.edit(context, item)) notice = "Aucun éditeur disponible."
                    }) { Text("Modifier") }
                    TextButton(onClick = {
                        menu = null
                        name = item.name.substringBeforeLast('.')
                        renaming = item
                    }) { Text("Renommer") }
                    TextButton(onClick = {
                        menu = null
                        deleting = item
                    }) { Text("Supprimer", color = Alert) }
                }
            },
            confirmButton = { TextButton(onClick = { menu = null }) { Text("Fermer") } }
        )
    }

    renaming?.let { item ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Renommer") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    renaming = null
                    notice = if (Library.rename(context, item, name)) "" else "Renommage impossible."
                    reload()
                }) { Text("Valider") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Annuler") } }
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer ce fichier ?") },
            text = { Text(item.name) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    notice = if (Library.delete(context, item)) "" else "Suppression impossible."
                    reload()
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WatchScreen(model: AppModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val list = model.playing
    val pager = rememberPagerState(initialPage = model.start.coerceAtLeast(0)) { list.size }

    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val item = list[page]
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (item.kind == "image") {
                    Preview(item, 1440, ContentScale.Fit, Modifier.fillMaxSize())
                } else if (pager.settledPage == page) {
                    NativeVideo(
                        item.uri.toString(),
                        emptyMap(),
                        onDone = { if (page + 1 < list.size) scope.launch { pager.animateScrollToPage(page + 1) } }
                    ) {}
                }
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x99000000)).padding(12.dp)
                ) {
                    Text(item.name, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row {
                        TextButton(onClick = { Library.share(context, item) }) { Text("Envoyer", color = Sky) }
                        TextButton(onClick = { Bonus.whatsapp(context, item.uri, item.mime) }) { Text("WhatsApp", color = Sky) }
                        TextButton(onClick = { Library.edit(context, item) }) { Text("Modifier", color = Sky) }
                        if (list.size > 1) {
                            Text("  Glisse ↑", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        TextButton(onClick = onBack) { Text("← Fermer", color = Sky) }
    }
}
