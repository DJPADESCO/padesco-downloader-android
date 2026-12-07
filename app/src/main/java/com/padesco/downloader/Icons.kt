package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

object Ic {
    private fun make(data: String, solid: Boolean = false): ImageVector =
        ImageVector.Builder(
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).addPath(
            pathData = PathParser().parsePathString(data).toNodes(),
            fill = if (solid) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ).build()

    private const val STAR = "M12 3l2.7 5.6 6.1 0.8 -4.5 4.2 1.1 6.1L12 16.8 6.6 19.7l1.1 -6.1 -4.5 -4.2 6.1 -0.8z"

    val download = make("M12 4v10M7 10l5 5 5 -5M5 20h14")
    val folder = make("M3 7a2 2 0 0 1 2 -2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2z")
    val search = make("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M20 20l-4 -4")
    val settings = make("M4 7h10M18 7h2M4 17h2M10 17h10M14 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M6 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0")
    val paste = make("M8 5h8a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2H8a2 2 0 0 1 -2 -2V7a2 2 0 0 1 2 -2M9 5V3h6v2")
    val video = make("M5 6h9a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2M16 10l5 -3v10l-5 -3")
    val note = make("M9 18V5l11 -2v13M3 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M14 16a3 3 0 1 0 6 0a3 3 0 1 0 -6 0")
    val image = make("M5 4h14a2 2 0 0 1 2 2v12a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V6a2 2 0 0 1 2 -2M3 17l5 -5 4 4 3 -3 6 6M14.5 9h0.01")
    val file = make("M6 3h8l5 5v13H6zM14 3v5h5")
    val star = make(STAR)
    val starFull = make(STAR, true)
    val more = make("M12 5h0.01M12 12h0.01M12 19h0.01")
    val play = make("M7 4l13 8 -13 8z", true)
    val back = make("M15 5l-7 7 7 7")
    val next = make("M9 5l7 7 -7 7")
    val up = make("M5 15l7 -7 7 7")
    val close = make("M6 6l12 12M18 6L6 18")
    val check = make("M5 13l4 4L19 7")
    val dot = make("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0", true)
    val circle = make("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0")
    val share = make("M15 5a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M3 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M15 19a3 3 0 1 0 6 0a3 3 0 1 0 -6 0M8.6 10.5l6.8 -4M8.6 13.5l6.8 4")
    val sound = make("M4 9v6h4l5 4V5L8 9zM17 9a4 4 0 0 1 0 6")
    val home = make("M3 11l9-8 9 8M5 10v10h5v-6h4v6h5V10")
    val refresh = make("M21 12a9 9 0 1 1 -3 -6.7M21 4v5h-5")
    val shield = make("M12 3l8 3v6c0 5 -3.5 8 -8 9c-4.5 -1 -8 -4 -8 -9V6z")
    val info = make("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 11v6M12 7h0.01")
    val parts = make("M6 4v16M12 4v16M18 4v16")
    val sort = make("M7 4v16M3 16l4 4 4 -4M14 6h7M14 12h5M14 18h3")
    val star2 = make("M12 4l2 6 6 2 -6 2 -2 6 -2 -6 -6 -2 6 -2z")

    val pause = make("M8 5v14M16 5v14")
    val previous = make("M19 5L9 12l10 7zM5 5v14", true)
    val forward = make("M5 5l10 7 -10 7zM19 5v14", true)
    val skipBack = make("M3 12a9 9 0 1 0 3 -6.7M3 4v5h5")
    val skipForward = make("M21 12a9 9 0 1 1 -3 -6.7M21 4v5h-5")
    val queue = make("M4 6h12M4 12h8M4 18h8M15 13v6l5 -3z")
    val down = make("M6 9l6 6 6 -6")
    val pip = make("M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1H4a1 1 0 0 1 -1 -1V6a1 1 0 0 1 1 -1M12 12h7v5h-7z")
    val repeat = make("M17 2l4 4 -4 4M3 11v-1a4 4 0 0 1 4 -4h14M7 22l-4 -4 4 -4M21 13v1a4 4 0 0 1 -4 4H3")
    val shuffle = make("M2 18h1.4c1.3 0 2.5 -0.6 3.3 -1.7l6.1 -8.6c0.7 -1.1 2 -1.7 3.3 -1.7H22M18 2l4 4 -4 4M2 6h1.9c1.5 0 2.9 0.9 3.6 2.2M22 18h-5.9c-1.3 0 -2.6 -0.7 -3.3 -1.8l-0.5 -0.8M18 14l4 4 -4 4")
    val speed = make("M12 14l4 -4M3.3 17a9 9 0 1 1 17.4 0")
    val rotate = make("M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H7a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2M11 18h2")
    val expand = make("M8 3H5a2 2 0 0 0 -2 2v3M21 8V5a2 2 0 0 0 -2 -2h-3M3 16v3a2 2 0 0 0 2 2h3M16 21h3a2 2 0 0 0 2 -2v-3")
    val lock = make("M6 11h12a1 1 0 0 1 1 1v8a1 1 0 0 1 -1 1H6a1 1 0 0 1 -1 -1v-8a1 1 0 0 1 1 -1M8 11V7a4 4 0 0 1 8 0v4")

    // Icônes ajoutées pour la nouvelle navigation (MAJ 3)
    val menu = make("M4 6h16M4 12h16M4 18h16")
    val compass = make("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M15.5 8.5l-2 5 -5 2 2 -5z")
    val gamepad = make("M7 8h10a5 5 0 0 1 5 5v1a3 3 0 0 1 -5.2 2L15 14H9l-1.8 2A3 3 0 0 1 2 14v-1a5 5 0 0 1 5 -5M8 10v4M6 12h4M16 11h0.01M18 13h0.01")
    val shorts = make("M8 3h8a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H8a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2M10.5 9.5l4 2.5 -4 2.5z")
    val globe = make("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3 -3 15 0 18")
    val plus = make("M12 5v14M5 12h14")
    val trash = make("M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1 -13M9 7V4h6v3")
    val kids = make("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M8 14a4 4 0 0 0 8 0M9 9.5h0.01M15 9.5h0.01")
    val bulb = make("M9 18h6M10 21h4M12 3a6 6 0 0 0 -4 10.5V15h8v-1.5A6 6 0 0 0 12 3")
    val volumeOff = make("M4 9v6h4l5 4V5L8 9zM17 9l4 6M21 9l-4 6")
    val heart = make("M12 20s-7 -4.5 -7 -10a4 4 0 0 1 7 -2.5A4 4 0 0 1 19 10c0 5.500 -7 10 -7 10z")
    val heartFull = make("M12 20s-7 -4.5 -7 -10a4 4 0 0 1 7 -2.5A4 4 0 0 1 19 10c0 5.500 -7 10 -7 10z", true)

    fun kind(value: String): ImageVector = when (value) {
        "audio" -> note
        "image" -> image
        "file" -> file
        else -> video
    }
}

@Composable
fun Round(icon: ImageVector, description: String, background: Color = NavyLight, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(background).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp)) }
}
