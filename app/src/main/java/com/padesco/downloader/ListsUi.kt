package com.padesco.downloader

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ListPickerHost() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Lists.load(context) }
    val hit = Lists.pickFor ?: return
    var creating by remember(hit) { mutableStateOf(Lists.all.isEmpty()) }
    var name by remember(hit) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { Lists.pickFor = null },
        title = { Text("Ajouter à une liste") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(hit.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                if (!creating) {
                    Lists.all.forEach { list ->
                        TextButton(
                            onClick = {
                                val added = Lists.add(context, list.id, hit)
                                Lists.pickFor = null
                                Toast.makeText(context, if (added) "Ajouté à « " + list.name + " »" else "Déjà dans cette liste", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(list.name + " (" + list.hits.size + ")", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    TextButton(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text("Nouvelle liste") }
                } else {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("Nom de la liste") })
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = {
                    val made = Lists.create(context, name, hit)
                    Lists.pickFor = null
                    Toast.makeText(context, "Ajouté à « " + made.name + " »", Toast.LENGTH_SHORT).show()
                }) { Text("Créer") }
            }
        },
        dismissButton = { TextButton(onClick = { Lists.pickFor = null }) { Text("Annuler") } }
    )
}

@Composable
fun MyLists(model: AppModel) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Lists.load(context) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Mes listes", color = InkMain, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { creating = true }) { Text("Nouvelle") }
        }
        if (Lists.all.isEmpty()) {
            Text("Appui long sur une vidéo pour la ranger dans une liste.", color = InkSoft, fontSize = 14.sp)
        }
        Lists.all.forEach { list ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable {
                    Lists.openId = list.id
                    model.screen = "list"
                }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(list.name, color = InkMain, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(list.hits.size.toString() + " titres", color = InkSoft, fontSize = 13.sp)
            }
        }
    }
    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("Nouvelle liste") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("Nom de la liste") }) },
            confirmButton = {
                TextButton(onClick = {
                    Lists.create(context, name, null)
                    name = ""
                    creating = false
                }) { Text("Créer") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Annuler") } }
        )
    }
}

@Composable
fun ListScreen(model: AppModel) {
    val context = LocalContext.current
    val list = Lists.find(Lists.openId)
    if (list == null) {
        LaunchedEffect(Unit) { model.goBack() }
        return
    }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var rename by remember(list.id) { mutableStateOf(list.name) }
    var deleting by remember { mutableStateOf(false) }

    fun play(hit: Hit, shuffled: Boolean) {
        Listing.start(list, hit, shuffled)
        model.hit = hit
        model.sampleFrom = "list"
        model.screen = "sample"
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Round(Ic.back, "Retour") { model.goBack() }
            Text(list.name, color = InkMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box {
                Text(
                    "⋮",
                    color = InkMain,
                    fontSize = 24.sp,
                    modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 4.dp)
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Renommer") }, onClick = {
                        menu = false
                        renaming = true
                    })
                    DropdownMenuItem(text = { Text("Supprimer la liste") }, onClick = {
                        menu = false
                        deleting = true
                    })
                }
            }
        }
        Text(list.hits.size.toString() + " titres", color = InkSoft, fontSize = 13.sp)
        if (list.hits.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { play(list.hits.first(), false) }) { Text("Lire", maxLines = 1) }
                OutlinedButton(onClick = { play(list.hits.random(), true) }) { Text("Aléatoire", color = InkMain, maxLines = 1) }
                FilterChip(
                    selected = Listing.repeat != "off",
                    onClick = { Listing.repeat = when (Listing.repeat) { "off" -> "all"; "all" -> "one"; else -> "off" } },
                    label = { Text(when (Listing.repeat) { "all" -> "Répéter la liste"; "one" -> "Répéter le titre"; else -> "Répéter" }, maxLines = 1, softWrap = false) }
                )
            }
            OutlinedButton(onClick = { Lists.downloadAll(list) }, modifier = Modifier.fillMaxWidth()) {
                Text("Télécharger la liste", color = InkMain, maxLines = 1)
            }
        } else {
            Text("Cette liste est vide. Appui long sur une vidéo pour l'ajouter ici.", color = InkSoft, fontSize = 14.sp)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list.hits, key = { it.url }) { hit ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier.weight(1f).clickable { play(hit, false) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Thumbnail(hit.image, Modifier.width(112.dp).aspectRatio(16f / 9f))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(hit.title, color = InkMain, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val line = listOfNotNull(hitAuthor(hit).ifEmpty { null }, hitDuration(hit)).joinToString(" · ")
                            if (line.isNotEmpty()) Text(line, color = InkSoft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        "✕",
                        color = InkSoft,
                        fontSize = 18.sp,
                        modifier = Modifier.clip(CircleShape).clickable { Lists.removeHit(context, list.id, hit.url) }.padding(10.dp)
                    )
                }
            }
        }
    }
    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Renommer la liste") },
            text = { OutlinedTextField(value = rename, onValueChange = { rename = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    Lists.rename(context, list.id, rename)
                    renaming = false
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Annuler") } }
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Supprimer cette liste ?") },
            text = { Text("Les vidéos ne sont pas supprimées, seulement la liste.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    Lists.delete(context, list.id)
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Annuler") } }
        )
    }
}
