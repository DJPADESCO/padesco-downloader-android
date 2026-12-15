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
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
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

val FloatingBarSpace = 92.dp

private fun group(screen: String): String? = when (screen) {
    "download" -> "download"
    "games" -> "games"
    "films" -> "films"
    "me", "library", "settings", "privacy" -> "me"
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
        NavItem("films", Ic.film, "Films"),
        NavItem("download", Ic.download, "Fichiers"),
        if (Features.games) NavItem("games", Ic.gamepad, "Jeux") else null,
        NavItem("me", MePerson, "Moi")
    )
    val current = group(model.screen)
    val shape = RoundedCornerShape(30.dp)
    val index = items.indexOfFirst { it.id == current }
    val slot = animateFloatAsState(
        if (index >= 0) index.toFloat() else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "slot"
    )
    Box(modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(68.dp)
                .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(Navy)
                .border(BorderStroke(1.dp, Color(0x33FFFFFF)), shape)
                .tourTarget("nav.bar")
        ) {
            val slotWidth = (maxWidth - 12.dp) / items.size
            if (index >= 0) {
                Box(
                    Modifier
                        .offset { IntOffset((6.dp + slotWidth * slot.value + (slotWidth - 60.dp) / 2).roundToPx(), 11.dp.roundToPx()) }
                        .size(width = 60.dp, height = 32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Orange)
                )
            }
            Row(
                Modifier.fillMaxSize().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { item ->
                    val chosen = current == item.id
                    val tint by animateColorAsState(if (chosen) Navy else PageMist, label = "tint")
                    val source = remember { MutableInteractionSource() }
                    val scale = pressScale(source, 0.9f)
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = scale.value
                                scaleY = scale.value
                            }
                            .clip(RoundedCornerShape(24.dp))
                            .semantics {
                                role = Role.Tab
                                selected = chosen
                                contentDescription = item.label
                            }
                            .clickable(interactionSource = source, indication = LocalIndication.current) {
                                if (model.screen != item.id) model.screen = item.id
                            }
                            .padding(top = 11.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top
                    ) {
                        Box(Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                            Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                            if (item.id == "download" && downloading) {
                                Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(Color(0xFF38C172), CircleShape))
                            }
                        }
                        Text(
                            item.label,
                            color = tint,
                            fontSize = 10.sp,
                            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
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
                        color = PageMist,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 28.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    DrawerLine(Ic.kids, "PDL Kids", false) {
                        go { enterKids() }
                    }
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
            selectedContainerColor = Orange,
            unselectedContainerColor = Color.Transparent,
            selectedTextColor = Navy,
            unselectedTextColor = Color.White,
            selectedIconColor = Navy,
            unselectedIconColor = PageMist
        ),
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
    )
}

@Composable
fun HomeCards(model: AppModel, actions: Actions) {
    @Composable
    fun Tile(label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
        Column(
            Modifier.width(60.dp).clip(RoundedCornerShape(16.dp)).clickable { onClick() }.then(modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(color), contentAlignment = Alignment.Center) { content() }
            Text(label, color = InkMain, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (Features.explorer) {
            Tile("Explorer", Navy, Modifier.tourTarget("home.explorer"), { model.screen = "explore" }) {
                Icon(Ic.compass, contentDescription = null, tint = Orange, modifier = Modifier.size(26.dp))
            }
        }
        Tile("Applications", Navy, Modifier, { model.screen = "shop" }) {
            Icon(Ic.download, contentDescription = null, tint = Orange, modifier = Modifier.size(24.dp))
        }
        if (!Kids.on) {
            Tile("YouTube", Color(0xFFE53935), Modifier, { model.openWeb("https://m.youtube.com") }) {
                Text("▶", color = Color.White, fontSize = 24.sp)
                Thumbnail("https://www.google.com/s2/favicons?domain=youtube.com&sz=128", Modifier.fillMaxSize())
            }
            Tile("TikTok", Color(0xFF111111), Modifier, { model.openWeb("https://www.tiktok.com") }) {
                Text("♪", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Thumbnail("https://www.google.com/s2/favicons?domain=tiktok.com&sz=128", Modifier.fillMaxSize())
            }
            Tile("Facebook", Color(0xFF1877F2), Modifier, { model.openWeb("https://m.facebook.com") }) {
                Text("f", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Thumbnail("https://www.google.com/s2/favicons?domain=facebook.com&sz=128", Modifier.fillMaxSize())
            }
            Tile("Instagram", Color(0xFFC13584), Modifier, { model.openWeb("https://www.instagram.com") }) {
                Text("◎", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Thumbnail("https://www.google.com/s2/favicons?domain=instagram.com&sz=128", Modifier.fillMaxSize())
            }
            Tile("Sites", Color(0xFF5B6B8C), Modifier, { model.openWeb("https://duckduckgo.com") }) {
                Text("❖", color = Color.White, fontSize = 24.sp)
                Thumbnail("https://www.google.com/s2/favicons?domain=duckduckgo.com&sz=128", Modifier.fillMaxSize())
            }
        }
    }
}
