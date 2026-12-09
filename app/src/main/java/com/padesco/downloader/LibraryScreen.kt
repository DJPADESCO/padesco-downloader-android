package com.padesco.downloader

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.ui.draw.shadow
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
    Box(modifier.background(InkTile), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(bitmap = image, contentDescription = null, contentScale = scale, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Ic.kind(item.kind), contentDescription = null, tint = InkSoft, modifier = Modifier.size(28.dp))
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
    var nearby by remember { mutableStateOf<Item?>(null) }
    val list = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var order by remember { mutableStateOf("recent") }
    var favorites by remember { mutableStateOf(Bonus.favorites(context)) }
    var searching by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    val needed = if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun reload() {
        scope.launch {
            model.files = withContext(Dispatchers.IO) {
                try {
                    Library.load(context, model.phone)
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            model.phone = true
            model.filter = "all"
            notice = ""
        } else {
            notice = "Sans ton autorisation, PDL ne peut pas voir les fichiers du téléphone."
        }
    }

    LaunchedEffect(model.phone) { reload() }

    val shown = remember(model.files, searching, query, model.filter, order, favorites) {
        val matching = model.files.filter {
            if (searching) {
                it.name.contains(query.trim(), ignoreCase = true)
            } else if (model.filter == "all") {
                true
            } else if (model.filter == "favorite") {
                it.uri.toString() in favorites
            } else {
                it.kind == model.filter
            }
        }
        when (order) {
            "size" -> matching.sortedByDescending { it.size }
            "name" -> matching.sortedBy { it.name.lowercase() }
            else -> matching
        }
    }

    fun closeSearch() {
        searching = false
        query = ""
    }

    BackHandler(enabled = searching) { closeSearch() }
    LaunchedEffect(searching) { if (searching) focus.requestFocus() }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (searching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Round(Ic.back, "Fermer la recherche") { closeSearch() }
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Que cherches-tu ?", color = InkSoft, fontSize = 20.sp) },
                    textStyle = TextStyle(color = InkMain, fontSize = 20.sp),
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Orange
                    ),
                    modifier = Modifier.weight(1f).focusRequester(focus)
                )
            }
            Text("${shown.size} résultat(s)", color = InkSoft, fontSize = 13.sp)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Mes fichiers", color = InkMain, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Round(Ic.sort, "Trier") {
                    order = when (order) {
                        "recent" -> "size"
                        "size" -> "name"
                        else -> "recent"
                    }
                }
                Round(Ic.search, "Rechercher") { searching = true }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = !model.phone, onClick = { model.phone = false }, label = { Text("Téléchargés", maxLines = 1, softWrap = false) })
                FilterChip(
                    selected = model.phone,
                    onClick = {
                        if (needed.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
                            model.phone = true
                            model.filter = "all"
                        } else {
                            ask.launch(needed)
                        }
                    },
                    label = { Text("Tout le téléphone", maxLines = 1, softWrap = false) }
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "Tout", "video" to "Vidéos", "audio" to "Musique", "favorite" to "Favoris", "image" to "Images", "file" to "Autres").forEach { (value, label) ->
                    FilterChip(selected = model.filter == value, onClick = { model.filter = value }, label = { Text(label) })
                }
            }
            Text(
                "Tri : " + when (order) {
                    "size" -> "taille"
                    "name" -> "nom"
                    else -> "récents"
                },
                color = InkSoft,
                fontSize = 13.sp
            )
        }
        if (notice.isNotEmpty()) Text(notice, color = InkAlert)
        if (shown.isEmpty()) Text(if (searching) "Aucun résultat." else "Rien ici pour l'instant.", color = InkSoft)
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shown, key = { it.uri.toString() }) { item ->
                Reveal {
                Row(
                    Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White).clickable {
                        if (item.kind == "file") {
                            if (!Library.show(context, item)) notice = "Aucune application pour ouvrir ce fichier."
                        } else if (item.kind == "image") {
                            val photos = shown.filter { it.kind == "image" }
                            model.playing = photos
                            model.start = photos.indexOf(item)
                            model.screen = "photo"
                        } else {
                            val playable = shown.filter { it.kind == item.kind }
                            Playback.open(context, playable, playable.indexOf(item))
                            model.watchFrom = "library"
                            model.screen = "watch"
                        }
                    }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Preview(item, 256, ContentScale.Crop, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(cleanName(item.name), color = InkMain, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(formatSize(item.size), color = InkSoft, fontSize = 14.sp)
                    }
                    val favorite = item.uri.toString() in favorites
                    IconButton(onClick = { favorites = Bonus.toggle(context, item.uri.toString()) }) {
                        Icon(if (favorite) Ic.starFull else Ic.star, contentDescription = "Favori", tint = if (favorite) Orange else InkMain)
                    }
                    IconButton(onClick = { menu = item }) {
                        Icon(Ic.more, contentDescription = "Options", tint = InkMain)
                    }
                }
                }
            }
        }
    }
    ToTopList(list)

    nearby?.let { item ->
        var ready by remember(item) { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(item) { ready = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { LocalShare.start(context, item) } }
        AlertDialog(
            onDismissRequest = {
                LocalShare.stop()
                nearby = null
            },
            title = { Text("Partager près de moi", fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (ready) {
                        null -> Text("Préparation...")
                        false -> Text("Active le Wi-Fi ou le point d'accès, puis réessaie.")
                        else -> {
                            Text("Ton ami se connecte au même Wi-Fi (ou à ton point d'accès) et ouvre ce lien dans son navigateur :")
                            Text(LocalShare.address, color = InkMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            },
            confirmButton = {
                PdlLinkButton(onClick = {
                    LocalShare.stop()
                    nearby = null
                }) { Text("Arrêter") }
            },
            dismissButton = {
                if (ready == true) {
                    PdlLinkButton(onClick = {
                        val clip = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clip.setPrimaryClip(android.content.ClipData.newPlainText("PDL", LocalShare.address))
                    }) { Text("Copier") }
                }
            }
        )
    }

    menu?.let { item ->
        AlertDialog(
            onDismissRequest = { menu = null },
            title = { Text(cleanName(item.name), maxLines = 2, fontSize = 16.sp) },
            text = {
                Column {
                    PdlLinkButton(onClick = {
                        menu = null
                        if (!Library.share(context, item)) notice = "Envoi impossible."
                    }) { Text("Envoyer") }
                    PdlLinkButton(onClick = {
                        menu = null
                        if (!Bonus.whatsapp(context, item.uri, item.mime)) notice = "WhatsApp n'est pas disponible."
                    }) { Text("Envoyer sur WhatsApp") }
                    PdlLinkButton(onClick = {
                        menu = null
                        nearby = item
                    }) { Text("Partager près de moi") }
                    PdlLinkButton(onClick = {
                        menu = null
                        if (!Library.edit(context, item)) notice = "Aucun éditeur disponible."
                    }) { Text("Modifier") }
                    if (item.own) {
                        PdlLinkButton(onClick = {
                            menu = null
                            name = item.name.substringBeforeLast('.')
                            renaming = item
                        }) { Text("Renommer") }
                        PdlLinkButton(onClick = {
                            menu = null
                            deleting = item
                        }) { Text("Supprimer", color = InkAlert) }
                    }
                }
            },
            confirmButton = { PdlLinkButton(onClick = { menu = null }) { Text("Fermer") } }
        )
    }

    renaming?.let { item ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Renommer") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                PdlLinkButton(onClick = {
                    renaming = null
                    notice = if (Library.rename(context, item, name)) "" else "Renommage impossible."
                    reload()
                }) { Text("Valider") }
            },
            dismissButton = { PdlLinkButton(onClick = { renaming = null }) { Text("Annuler") } }
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer ce fichier ?") },
            text = { Text(item.name) },
            confirmButton = {
                PdlLinkButton(onClick = {
                    deleting = null
                    notice = if (Library.delete(context, item)) "" else "Suppression impossible."
                    reload()
                }) { Text("Supprimer") }
            },
            dismissButton = { PdlLinkButton(onClick = { deleting = null }) { Text("Annuler") } }
        )
    }
}

