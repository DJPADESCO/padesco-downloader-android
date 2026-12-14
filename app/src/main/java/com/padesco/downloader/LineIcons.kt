package com.padesco.downloader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

val DownloadLine: ImageVector = ImageVector.Builder(
    name = "DownloadLine",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).addPath(
    pathData = PathParser().parsePathString("M12,3 L12,15 M7,10.5 L12,15.5 L17,10.5 M4.5,16.5 L4.5,19.5 Q4.5,20.5 5.5,20.5 L18.5,20.5 Q19.5,20.5 19.5,19.5 L19.5,16.5").toNodes(),
    fill = null,
    stroke = SolidColor(Color.Black),
    strokeLineWidth = 1.9f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round
).build()
