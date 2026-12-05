package com.padesco.downloader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val steps = listOf(
    "PDL télécharge tes vidéos et tes musiques.",
    "Copie un lien dans YouTube, TikTok ou Facebook, puis colle-le ici. Ou écris un titre pour chercher.",
    "Choisis le format, puis retrouve ton fichier dans « Mes fichiers » pour le regarder ou l'envoyer."
)

@Composable
fun Guide(onDone: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    BackHandler { if (step > 0) step -= 1 else onDone() }
    Column(
        Modifier.fillMaxSize().background(Navy).pointerInput(Unit) { detectTapGestures {} }.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone) { Text("Passer", color = Sky) }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Drawing(step)
            Text(steps[step], color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        Text("${step + 1} / ${steps.size}", color = Sky)
        Button(
            onClick = { if (step < steps.size - 1) step += 1 else onDone() },
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Text(if (step < steps.size - 1) "Suivant" else "Commencer", fontSize = 17.sp)
        }
    }
}

@Composable
private fun Drawing(step: Int) {
    val time = rememberClock(1.4f)
    Canvas(Modifier.fillMaxWidth().height(260.dp)) {
        val phase = (time % 2.4f) / 2.4f
        when (step) {
            0 -> arriving(phase)
            1 -> pasting(phase)
            else -> choosing(phase)
        }
    }
}

private fun DrawScope.box(color: Color, x: Float, y: Float, width: Float, height: Float) {
    drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(14.dp.toPx()))
}

private fun DrawScope.line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float) {
    drawLine(color, Offset(x1, y1), Offset(x2, y2), 6.dp.toPx(), StrokeCap.Round)
}

private fun DrawScope.triangle(x: Float, y: Float, side: Float) {
    val path = Path()
    path.moveTo(x, y - side)
    path.lineTo(x + side * 1.5f, y)
    path.lineTo(x, y + side)
    path.close()
    drawPath(path, Color.White)
}

private fun DrawScope.note(x: Float, y: Float, unit: Float) {
    drawCircle(Color.White, unit, Offset(x, y))
    line(Color.White, x + unit * .8f, y, x + unit * .8f, y - unit * 3.2f)
    line(Color.White, x + unit * .8f, y - unit * 3.2f, x + unit * 2.2f, y - unit * 2.4f)
}

private fun DrawScope.arriving(phase: Float) {
    val unit = 12.dp.toPx()
    val middle = size.width / 2
    val fall = (phase / .75f).coerceAtMost(1f)
    val y = unit + fall * (size.height * .5f)
    box(Blue, middle - unit * 8, y, unit * 7, unit * 5)
    triangle(middle - unit * 5.3f, y + unit * 2.5f, unit)
    box(Blue, middle + unit, y, unit * 7, unit * 5)
    note(middle + unit * 3.6f, y + unit * 3.8f, unit * .8f)
    val base = size.height - unit
    line(Sky, middle - unit * 9, base - unit * 3, middle - unit * 9, base)
    line(Sky, middle - unit * 9, base, middle + unit * 9, base)
    line(Sky, middle + unit * 9, base, middle + unit * 9, base - unit * 3)
}

private fun DrawScope.finger(x: Float, y: Float, press: Float) {
    val unit = 12.dp.toPx()
    drawCircle(Color.White.copy(alpha = .35f * press), unit * (1.5f + press * 2f), Offset(x, y))
    drawCircle(Color.White, unit * 1.2f, Offset(x, y))
    box(Color.White, x - unit * .9f, y, unit * 1.8f, unit * 4)
}

private fun DrawScope.pasting(phase: Float) {
    val unit = 12.dp.toPx()
    val left = unit
    val width = size.width - unit * 2
    box(NavyLight, left, unit * 3, width, unit * 5)
    val button = left + width - unit * 4.5f
    box(Blue, button, unit * 3.75f, unit * 3.5f, unit * 3.5f)
    if (phase > .5f) {
        val grown = ((phase - .5f) / .3f).coerceAtMost(1f)
        line(Sky, left + unit * 1.5f, unit * 5.5f, left + unit * 1.5f + (width - unit * 8) * grown, unit * 5.5f)
    }
    val travel = (phase / .45f).coerceAtMost(1f)
    val press = if (phase in .45f..0.65f) 1f - (phase - .45f) / .2f else 0f
    finger(button + unit * 1.75f, unit * 15 - travel * unit * 9.5f, press)
}

private fun DrawScope.choosing(phase: Float) {
    val unit = 12.dp.toPx()
    val middle = size.width / 2
    val picked = phase > .35f
    box(if (picked) Blue else NavyLight, middle - unit * 8, unit, unit * 7, unit * 4)
    triangle(middle - unit * 5.3f, unit * 3, unit)
    box(NavyLight, middle + unit, unit, unit * 7, unit * 4)
    note(middle + unit * 3.6f, unit * 3.8f, unit * .7f)
    val folder = size.height - unit * 8
    box(Sky, middle - unit * 5, folder, unit * 4.5f, unit * 2)
    box(Sky, middle - unit * 5, folder + unit, unit * 10, unit * 6)
    if (picked) {
        val fall = ((phase - .35f) / .45f).coerceAtMost(1f)
        box(Blue, middle - unit * 1.5f, unit * 6 + fall * (folder - unit * 4), unit * 3, unit * 3)
    } else {
        finger(middle - unit * 4.5f, unit * 4, phase / .35f)
    }
}
