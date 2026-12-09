package com.padesco.downloader

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val InkAlert: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface == PagePaper) Danger else Alert
