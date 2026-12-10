package com.padesco.downloader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue

@Composable
fun pressScale(source: InteractionSource, pressed: Float = 0.94f): State<Float> {
    val down by source.collectIsPressedAsState()
    return animateFloatAsState(
        if (down) pressed else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "press"
    )
}
