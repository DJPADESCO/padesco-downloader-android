package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

internal val PagePaper = Color(0xFFF3F6FD)
internal val PageMist = Color(0xFFAEB6CC)
private val PageDeep = Color(0xFFE6ECF8)
private val PageLine = Color(0xFFB8C3DD)

private val LightPages = setOf("home", "result", "download", "me", "library", "settings", "privacy", "explore", "results", "games", "films")

private val LightScheme = lightColorScheme(
    primary = Orange,
    onPrimary = Navy,
    secondary = Navy,
    onSecondary = Color.White,
    background = PagePaper,
    onBackground = Navy,
    surface = PagePaper,
    onSurface = Navy,
    surfaceVariant = PageDeep,
    onSurfaceVariant = Grey,
    outline = PageLine,
    outlineVariant = PageDeep,
    secondaryContainer = Color(0xFFFFF1D6),
    onSecondaryContainer = Navy,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = PageDeep
)

internal val InkMain: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface

internal val InkSoft: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

internal val InkTile: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant

@Composable
fun PageSkin(model: AppModel, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val light = !model.analyzing && model.screen in LightPages
    MaterialTheme(colorScheme = if (light) LightScheme else MaterialTheme.colorScheme) {
        Box(if (light) modifier.background(PagePaper) else modifier, content = content)
    }
}

@Composable
fun PdlLinkButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = InkMain),
        content = content
    )
}
