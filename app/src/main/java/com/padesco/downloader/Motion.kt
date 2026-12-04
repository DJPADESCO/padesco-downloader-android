package com.padesco.downloader

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.exp
import kotlinx.coroutines.delay

fun siteName(url: String): String {
    val host = Uri.parse(url).host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return "Lien"
    val known = listOf(
        "youtube.com" to "YouTube", "youtu.be" to "YouTube", "tiktok.com" to "TikTok",
        "facebook.com" to "Facebook", "fb.watch" to "Facebook", "instagram.com" to "Instagram",
        "twitter.com" to "X", "x.com" to "X", "dailymotion.com" to "Dailymotion",
        "vimeo.com" to "Vimeo", "soundcloud.com" to "SoundCloud"
    )
    return known.firstOrNull { host == it.first || host.endsWith("." + it.first) }?.second ?: host
}

@Composable
fun AnalyzeScreen(model: AppModel) {
    val link = model.url.trim()
    var estimate by remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        val begin = withFrameMillis { it }
        val expected = (if (model.seconds > 1.0) model.seconds else 6.0) * 1000
        while (true) {
            withFrameMillis { now -> estimate = (99 * (1 - exp(-2.3 * (now - begin) / expected))).toFloat() }
        }
    }
    val percent by animateFloatAsState(if (model.finished) 100f else estimate, tween(250), label = "percent")
    val turn = rememberInfiniteTransition(label = "sonar")
    val angle by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "angle")
    val wave by turn.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "wave")
    val step = when {
        model.finished -> "Analyse terminée"
        percent < 25 -> "Connexion au site..."
        percent < 60 -> "Lecture du lien..."
        else -> "Recherche des formats..."
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)
    ) {
        Appear(0) {
            Row(
                Modifier.clip(RoundedCornerShape(30.dp)).background(NavyLight).padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Thumbnail("https://" + (Uri.parse(link).host ?: "") + "/favicon.ico", Modifier.size(24.dp))
                Text(siteName(link), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.minDimension / 2
                for (i in 1..3) drawCircle(NavyLight, radius * i / 3, style = Stroke(2.dp.toPx()))
                drawCircle(Sky.copy(alpha = 1f - wave), radius * wave, style = Stroke(3.dp.toPx()))
                if (!model.finished) {
                    for (i in 0 until 12) {
                        drawArc(Sky.copy(alpha = 0.28f * (1f - i / 12f)), angle - i * 6f, 6f, true)
                    }
                }
            }
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(76.dp))
        }
        Text("${percent.toInt()} %", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold)
        Text(step, color = Sky, fontSize = 16.sp)
        if (model.found.isNotEmpty()) Appear(0) { Text(model.found, color = Color.White, maxLines = 2) }
    }
}

@Composable
fun Appear(index: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        shown = true
    }
    AnimatedVisibility(shown, enter = fadeIn(tween(250)) + slideInVertically(tween(300)) { it / 2 }) { content() }
}

@Composable
fun Ring(percent: Float, busy: Boolean) {
    val value by animateFloatAsState(percent, tween(400), label = "ring")
    val turn = rememberInfiniteTransition(label = "busy")
    val angle by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "angle")
    Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val stroke = Stroke(14.dp.toPx(), cap = StrokeCap.Round)
            val box = Size(size.width, size.height)
            drawArc(Selected, 0f, 360f, false, Offset.Zero, box, style = stroke)
            if (busy) {
                drawArc(Blue, angle, 90f, false, Offset.Zero, box, style = stroke)
            } else {
                drawArc(Blue, -90f, value * 3.6f, false, Offset.Zero, box, style = stroke)
            }
        }
        Text(if (busy) "..." else "${value.toInt()} %", color = Navy, fontSize = 32.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Success() {
    val scale = remember { Animatable(0f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) }
    Box(
        Modifier.size(110.dp).graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }.clip(RoundedCornerShape(55.dp)).background(Blue),
        contentAlignment = Alignment.Center
    ) { Text("✓", color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold) }
}
