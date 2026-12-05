package com.padesco.downloader

import androidx.compose.material3.Icon
import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.launch

fun motionEnabled(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

@Composable
fun rememberClock(still: Float = 10f): Float {
    val context = LocalContext.current
    val moving = remember { motionEnabled(context) }
    var time by remember { mutableStateOf(if (moving) 0f else still) }
    LaunchedEffect(Unit) {
        if (moving) {
            val begin = withFrameMillis { it }
            while (true) {
                withFrameMillis { time = (it - begin) / 1000f }
            }
        }
    }
    return time
}

fun step(time: Float, start: Float, length: Float): Float = ((time - start) / length).coerceIn(0f, 1f)

fun easeOut(x: Float): Float = 1f - (1f - x).pow(3)

fun easeBack(x: Float): Float = 1f + 2.9f * (x - 1f).pow(3) + 1.9f * (x - 1f).pow(2)

private fun easeBounce(value: Float): Float {
    val n = 7.5625f
    val d = 2.75f
    var x = value
    if (x < 1 / d) return n * x * x
    if (x < 2 / d) {
        x -= 1.5f / d
        return n * x * x + .75f
    }
    if (x < 2.5f / d) {
        x -= 2.25f / d
        return n * x * x + .9375f
    }
    x -= 2.625f / d
    return n * x * x + .984375f
}

fun DrawScope.mark(center: Offset, side: Float, shift: Float = 0f, dot: Float = 1f) {
    val u = side / 100f
    val left = center.x - side / 2
    val top = center.y - side / 2
    fun at(x: Float, y: Float) = Offset(left + x * u, top + y * u)
    drawRoundRect(Color(0xFF0E1B40), Offset(left, top), Size(side, side), CornerRadius(24 * u))
    drawLine(Color.White, at(50f, 18f + shift), at(50f, 64f + shift), 10 * u, StrokeCap.Round)
    drawLine(Color.White, at(31f, 47f + shift), at(50f, 66f + shift), 10 * u, StrokeCap.Round)
    drawLine(Color.White, at(69f, 47f + shift), at(50f, 66f + shift), 10 * u, StrokeCap.Round)
    drawLine(Sky, at(24f, 82f), at(60f, 82f), 9 * u, StrokeCap.Round)
    drawCircle(Color(0xFFFFAC2E), 6 * u * dot.coerceAtLeast(0f), at(77f, 82f))
}

@Composable
fun Backdrop() {
    val time = rememberClock(0f)
    Canvas(Modifier.fillMaxSize()) {
        for (i in 0 until 26) {
            val x = ((i * 211) % 720) / 720f * size.width
            val y = ((i * 367 + time * (18 + i % 5 * 9)) % 1280) / 1280f * size.height
            drawCircle(Sky.copy(alpha = .16f), (1 + i % 3).dp.toPx(), Offset(x, y))
        }
    }
}

@Composable
fun Intro() {
    val context = LocalContext.current
    var done by remember { mutableStateOf(Opening.shown || !motionEnabled(context)) }
    if (done) return
    LaunchedEffect(Unit) { Sfx.play("intro") }
    val time = rememberClock()
    LaunchedEffect(time > 2.3f) {
        if (time > 2.3f) {
            Opening.shown = true
            done = true
        }
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = 1f - step(time, 2f, .3f) }.background(Navy).clickable {
            Opening.shown = true
            done = true
        },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(220.dp)) {
                val fall = easeBounce(step(time, 0f, .9f))
                val ring = step(time, .85f, .8f)
                if (ring > 0f && ring < 1f) drawCircle(Sky.copy(alpha = (1f - ring) * .5f), size.width * (.3f + ring * .25f))
                mark(Offset(center.x, center.y - (1f - fall) * size.height * 2), size.width * .62f, 0f, easeBack(step(time, .9f, .5f)))
            }
            val slide = easeOut(step(time, 1.1f, .5f))
            Text("PDL", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Bold, modifier = Modifier.graphicsLayer {
                translationX = (1f - slide) * 600f
                alpha = slide
            })
            Text("Padesco Digital Studio", color = Sky, modifier = Modifier.graphicsLayer { alpha = step(time, 1.5f, .4f) })
        }
    }
}

object Opening {
    var shown = false
}

@Composable
fun Wipe(screen: String) {
    val context = LocalContext.current
    var first by remember { mutableStateOf(screen) }
    var begin by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf(0f) }
    LaunchedEffect(screen) {
        if (screen != first) begin = true
        first = screen
        if (begin && motionEnabled(context) && screen != "player" && screen != "watch") {
            val start = withFrameMillis { it }
            var progress = 0f
            while (progress < 1f) {
                withFrameMillis { progress = ((it - start) / 350f).coerceAtMost(1f) }
                amount = 1f - progress
            }
        }
        amount = 0f
    }
    if (amount > 0f) {
        Canvas(Modifier.fillMaxSize()) {
            val band = size.width / 6
            for (i in 0 until 6) {
                drawRect(Blue.copy(alpha = .85f), Offset(i * band, 0f), Size(band * (amount * 1.4f - i * .07f).coerceIn(0f, 1f), size.height))
            }
        }
    }
}

@Composable
fun DownloadStage(status: DownloadStatus, busy: Boolean) {
    val time = rememberClock()
    val parts = if (status.parts.isNotEmpty()) status.parts else emptyList()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(120.dp)) {
            val running = status.quiet < 20
            mark(center, size.width, if (running) (time * 60f) % 46f - 22f else 0f, 1f + .25f * sin(time * 9f))
        }
        Text(
            if (busy) "..." else "${status.percent.toInt()} %",
            color = Navy,
            fontSize = 40.sp,
            fontWeight = FontWeight.Bold
        )
        Canvas(Modifier.fillMaxWidth().height(if (parts.isEmpty()) 18.dp else 110.dp).padding(top = 6.dp)) {
            val round = CornerRadius(9.dp.toPx())
            if (parts.isEmpty()) {
                drawRoundRect(Selected, Offset.Zero, size, round)
                if (busy) {
                    val x = (time * .6f) % 1f * size.width * .7f
                    drawRoundRect(Blue, Offset(x, 0f), Size(size.width * .3f, size.height), round)
                } else {
                    drawRoundRect(Blue, Offset.Zero, Size(size.width * (status.percent / 100f).coerceIn(0f, 1f), size.height), round)
                }
            } else {
                val gap = 6.dp.toPx()
                val width = (size.width - gap * (parts.size - 1)) / parts.size
                parts.forEachIndexed { index, raw ->
                    val value = raw.coerceIn(0f, 1f)
                    val x = index * (width + gap)
                    drawRoundRect(Selected, Offset(x, 0f), Size(width, size.height), round)
                    val filled = size.height * value
                    drawRoundRect(if (value >= 1f) Navy else Blue, Offset(x, size.height - filled), Size(width, filled), round)
                    if (value > 0f && value < 1f) {
                        for (j in 0 until 3) {
                            val y = (time * 140f + j * 40f + index * 17f) % (size.height - filled + 1f)
                            drawCircle(Blue.copy(alpha = .6f), 3.dp.toPx(), Offset(x + width / 2, y))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Finale() {
    val time = rememberClock()
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val middle = Offset(size.width / 2, size.height * .45f)
        val unit = size.height / 190f
        for (i in 0 until 26) {
            val angle = i * 2.4f
            val reach = easeOut(step(time, .2f, 1.1f)) * (70 + i % 5 * 14) * unit
            drawCircle(
                (if (i % 2 == 0) Blue else Sky).copy(alpha = 1f - step(time, .8f, .7f)),
                (3 + i % 3) * unit,
                Offset(middle.x + cos(angle) * reach, middle.y + sin(angle) * reach)
            )
        }
        drawCircle(Blue, 55 * unit * easeBack(step(time, 0f, .6f)).coerceAtLeast(0f), middle)
        val line = step(time, .25f, .4f)
        val a = Offset(middle.x - 24 * unit, middle.y + 2 * unit)
        val b = Offset(middle.x - 7 * unit, middle.y + 19 * unit)
        val c = Offset(middle.x + 26 * unit, middle.y - 18 * unit)
        val half = (line * 2).coerceAtMost(1f)
        drawLine(Color.White, a, Offset(a.x + (b.x - a.x) * half, a.y + (b.y - a.y) * half), 10 * unit, StrokeCap.Round)
        if (line > .5f) {
            val rest = (line - .5f) * 2
            drawLine(Color.White, b, Offset(b.x + (c.x - b.x) * rest, b.y + (c.y - b.y) * rest), 10 * unit, StrokeCap.Round)
        }
        val fly = step(time, .9f, .9f)
        if (fly < 1f) {
            val side = Size(34 * unit * (1 - fly * .8f), 42 * unit * (1 - fly * .8f))
            val x = size.width / 2 + sin(fly * PI.toFloat()) * size.width * .3f + size.width * .2f * fly
            val y = size.height * .7f + size.height * .3f * fly
            drawRoundRect(Navy, Offset(x - side.width / 2, y - side.height / 2), side, CornerRadius(6 * unit))
        }
    }
}

@Composable
fun UpButton(onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.BottomEnd) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).background(Blue).clickable { onClick() },
            contentAlignment = Alignment.Center
        ) { Icon(Ic.up, contentDescription = "Remonter", tint = Color.White, modifier = Modifier.size(26.dp)) }
    }
}

@Composable
fun ToTop(scroll: ScrollState) {
    val scope = rememberCoroutineScope()
    val show by remember { derivedStateOf { scroll.value > 400 } }
    if (show) UpButton { scope.launch { scroll.animateScrollTo(0) } }
}

@Composable
fun ToTopList(list: LazyListState) {
    val scope = rememberCoroutineScope()
    val show by remember { derivedStateOf { list.firstVisibleItemIndex > 3 } }
    if (show) UpButton { scope.launch { list.animateScrollToItem(0) } }
}
