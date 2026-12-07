package com.padesco.downloader

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class NavItem(val id: String, val icon: ImageVector, val label: String)

val FloatingBarSpace = 84.dp

private fun group(screen: String): String? = when (screen) {
    "download" -> "download"
    "shorts" -> "shorts"
    "games" -> "games"
    "library", "settings", "privacy" -> null
    else -> "home"
}

@Composable
fun MenuButton(model: AppModel, modifier: Modifier = Modifier) {
    Box(modifier.tourTarget("home.menu")) { Round(Ic.menu, "Menu") { model.drawer = true } }
}

@Composable
fun FloatingBar(model: AppModel, downloading: Boolean, modifier: Modifier = Modifier) {
    val items = listOfNotNull(
        NavItem("home", Ic.home, "Accueil"),
        NavItem("download", Ic.download, "Téléchargements"),
        if (Features.shorts) NavItem("shorts", Ic.shorts, "Shorts") else null,
        if (Features.games) NavItem("games", Ic.gamepad, "Jeux") else null
    )
    val current = group(model.screen)
    val shape = RoundedCornerShape(30.dp)
    Box(modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(Color(0xFF16307F))
                .border(BorderStroke(1.dp, Color(0x33FFFFFF)), shape)
                .padding(horizontal = 6.dp)
                .tourTarget("nav.bar"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val chosen = current == item.id
                val grow by animateFloatAsState(if (chosen) 2.4f else 1f, spring(dampingRatio = 0.85f, stiffness = 380f), label = "grow")
                val fill by animateColorAsState(if (chosen) Blue else Color.Transparent, label = "fill")
                val tint by animateColorAsState(if (chosen) Color.White else Sky, label = "tint")
                Row(
                    Modifier
                        .weight(grow)
                        .fillMaxHeight()
                        .padding(horizontal = 3.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(fill)
                        .semantics {
                            role = Role.Tab
                            selected = chosen
                            contentDescription = item.label
                        }
                        .clickable {
                            if (model.screen != item.id) model.screen = item.id
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                        if (item.id == "download" && downloading) {
                            Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(Color(0xFF38C172), CircleShape))
                        }
                    }
                    AnimatedVisibility(
                        visible = chosen,
                        enter = fadeIn() + expandHorizontally(),
                        exit = fadeOut() + shrinkHorizontally()
                    ) {
                        Text(
                            item.label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp, end = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppDrawer(model: AppModel, actions: Actions, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val state = rememberDrawerState(DrawerValue.Closed)
    LaunchedEffect(model.drawer) { if (model.drawer) state.open() else state.close() }
    LaunchedEffect(state.currentValue) { model.drawer = state.currentValue == DrawerValue.Open }

    fun go(action: () -> Unit) {
        model.drawer = false
        action()
    }

    fun enterKids() {
        Kids.enable(context)
        Playback.close()
        model.screen = "home"
    }

    var kidsAsk by remember { mutableStateOf(false) }
    if (kidsAsk) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { kidsAsk = false },
            title = { Text("Protéger PDL Kids") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Parents : choisissez un code à 4 chiffres. Il protège la sortie de PDL Kids et ses réglages.")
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
                TextButton(onClick = {
                    if (code.length == 4) {
                        Parental.set(context, code)
                        model.parental = true
                        kidsAsk = false
                        enterKids()
                    }
                }) { Text("Créer le code") }
            },
            dismissButton = {
                TextButton(onClick = {
                    kidsAsk = false
                    enterKids()
                }) { Text("Entrer sans code") }
            }
        )
    }

    ModalNavigationDrawer(
        drawerState = state,
        gesturesEnabled = state.currentValue == DrawerValue.Open,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = Navy) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Logo()
                    }
                    Text(
                        "Version ${BuildConfig.VERSION_NAME}",
                        color = Sky,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 28.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    DrawerLine(Ic.folder, "Mes fichiers", model.screen == "library") { go { actions.files() } }
                    DrawerLine(Ic.kids, "PDL Kids", false) {
                        go { if (Parental.on(context)) enterKids() else kidsAsk = true }
                    }
                    DrawerLine(Ic.settings, "Réglages", model.screen == "settings") { go { actions.settings() } }
                }
            }
        },
        content = content
    )
}

@Composable
private fun DrawerLine(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = Blue,
            unselectedContainerColor = Color.Transparent,
            selectedTextColor = Color.White,
            unselectedTextColor = Color.White,
            selectedIconColor = Color.White,
            unselectedIconColor = Sky
        ),
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    )
}

@Composable
fun HomeCards(model: AppModel, actions: Actions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (Features.explorer) {
            Column(
                Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(Blue, Color(0xFF5B7CFF))))
                    .clickable { model.screen = "explore" }
                    .padding(16.dp)
                    .tourTarget("home.explorer"),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Icon(Ic.compass, contentDescription = null, tint = Color.White, modifier = Modifier.size(38.dp))
                Column {
                    Text("Explorer", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Sites, recherche, favoris", color = Color(0xCCFFFFFF), fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}
