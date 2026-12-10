package com.padesco.downloader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

@Composable
fun Rise(index: Int, content: @Composable () -> Unit) {
    val motion = motionEnabled(LocalContext.current)
    val shown = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motion) {
            delay(index * 60L)
            shown.animateTo(1f, tween(320))
        }
    }
    Box(Modifier.graphicsLayer {
        alpha = shown.value
        translationY = (1f - shown.value) * 48f
    }) { content() }
}
