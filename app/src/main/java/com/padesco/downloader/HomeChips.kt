package com.padesco.downloader

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object Countries {
    val list = listOf(
        "Togo", "Bénin", "Côte d'Ivoire", "Sénégal", "Cameroun", "Mali", "Burkina Faso", "Guinée", "Gabon",
        "Congo", "RD Congo", "Madagascar", "Maroc", "Algérie", "Tunisie", "Nigeria", "Ghana",
        "France", "Belgique", "Suisse", "Canada", "États-Unis"
    )

    fun name(context: Context): String {
        val saved = context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getString("country", null)
        if (saved != null) return saved
        return java.util.Locale.getDefault().getDisplayCountry(java.util.Locale.FRENCH).ifBlank { "France" }
    }

    fun set(context: Context, value: String) {
        context.getSharedPreferences("padesco", Context.MODE_PRIVATE).edit().putString("country", value).apply()
    }
}

@Composable
fun DiscoverChips() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var country by remember { mutableStateOf(Countries.name(context)) }
    var menu by remember { mutableStateOf(false) }
    if (!Features.discover || Safe.on) return
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box {
            OutlinedButton(onClick = { menu = true }) { Text(country + " ▾", color = InkMain, maxLines = 1, softWrap = false) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Countries.list.forEach { name ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = {
                            menu = false
                            country = name
                            Countries.set(context, name)
                            Discover.category = "Tout"
                            scope.launch { Discover.refresh(context) }
                        }
                    )
                }
            }
        }
        (listOf("Tout") + Discover.rows.map { it.first }).forEach { name ->
            FilterChip(
                selected = Discover.category == name,
                onClick = { Discover.category = name },
                label = { Text(name, maxLines = 1, softWrap = false) }
            )
        }
    }
}

@Composable
fun DiscoverRefresh() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    OutlinedButton(onClick = { scope.launch { Discover.refresh(context) } }, modifier = Modifier.fillMaxWidth()) {
        Text("Actualiser l'accueil", color = InkMain, maxLines = 1, softWrap = false)
    }
}

@Composable
fun HomeSuggestions(model: AppModel, actions: Actions) {
    val context = LocalContext.current
    var list by remember { mutableStateOf<List<String>>(emptyList()) }
    val text = model.url.trim()
    val typing = text.length >= 2 && !text.startsWith("http", true) && !Kids.on && !model.analyzing
    LaunchedEffect(text, typing) {
        if (!typing) {
            list = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        list = withContext(Dispatchers.IO) { Finder.suggest(text) }.filter { !Parental.blockedText(context, it) }
    }
    if (typing && list.isNotEmpty()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.forEach { word ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).clickable {
                        list = emptyList()
                        model.url = word
                        actions.analyze()
                    }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Ic.search, contentDescription = null, tint = InkSoft, modifier = Modifier.size(20.dp))
                    Text(word, color = InkMain, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
