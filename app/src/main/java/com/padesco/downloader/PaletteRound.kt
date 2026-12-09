package com.padesco.downloader

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val RoundFill: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface == PagePaper) Navy else MaterialTheme.colorScheme.surfaceVariant
