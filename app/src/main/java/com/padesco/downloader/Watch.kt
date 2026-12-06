@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.padesco.downloader

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@Composable
private fun Control(icon: ImageVector, label: String, size: Int = 52, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(if (on) Blue else Color.Transparent).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size((size / 2).dp)) }
}

@Composable
private fun Option(text: String, on: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White,
        fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Blue else NavyLight)
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
fun WatchScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? Activity
    val player = Playback.controller
    var visible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var speed by remember { mutableStateOf(1f) }
    var repeat by remember { mutableStateOf(Player.REPEAT_MODE_OFF) }
    var shuffle by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(false) }
    var wide by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    var touched by remember { mutableStateOf(0) }
    var buffered by remember { mutableStateOf(0) }
    val video = Playback.video
    val item = Playback.current

    LaunchedEffect(Unit) { Playback.connect(context) }
    LaunchedEffect(player) {
        if (player != null) {
            speed = player.playbackParameters.speed
            repeat = player.repeatMode
            shuffle = player.shuffleModeEnabled
        }
        while (player != null) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            buffered = player.bufferedPercentage
            delay(500)
        }
    }
    LaunchedEffect(touched, visible, Playback.playing) {
        if (visible && video && Playback.playing) {
            delay(4000)
            visible = false
        }
    }
    LaunchedEffect(hint) {
        if (hint.isNotEmpty()) {
            delay(900)
            hint = ""
        }
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        Playback.watching = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && Playback.video) Playback.controller?.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            Playback.watching = false
            owner.lifecycle.removeObserver(observer)
            if (Playback.video) Playback.controller?.pause()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let {
                it.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                it.attributes = it.attributes.apply { screenBrightness = -1f }
            }
        }
    }
    LaunchedEffect(video, Playback.playing) {
        if (video && Playback.playing) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
    Box(Modifier.weight(1f).fillMaxWidth()) {
        if (video) {
            AndroidView(
                factory = { PlayerView(it).apply { useController = false } },
                update = {
                    it.player = player
                    it.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.align(Alignment.Center).size(220.dp).clip(RoundedCornerShape(28.dp)).background(NavyLight), contentAlignment = Alignment.Center) {
                Icon(Ic.note, contentDescription = null, tint = Sky, modifier = Modifier.size(90.dp))
            }
        }
        if (Playback.inPip) return@Box
        Box(
            Modifier.fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = { visible = !visible },
                        onDoubleTap = { point ->
                            if (!locked) {
                                if (point.x < size.width / 2) {
                                    Playback.controller?.seekBack()
                                    hint = "- 10 s"
                                } else {
                                    Playback.controller?.seekForward()
                                    hint = "+ 10 s"
                                }
                            }
                        }
                    )
                }
                .pointerInput(locked, video) {
                    var left = false
                    var level = 0f
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    if (!locked && video) {
                        detectVerticalDragGestures(
                            onDragStart = { point ->
                                left = point.x < size.width / 2
                                level = if (left) {
                                    activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
                                } else {
                                    audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maximum
                                }
                            },
                            onVerticalDrag = { _, amount ->
                                level = (level - amount / size.height * 1.4f).coerceIn(0f, 1f)
                                if (left) {
                                    activity?.window?.let {
                                        it.attributes = it.attributes.apply { screenBrightness = level.coerceAtLeast(0.02f) }
                                    }
                                    hint = "Luminosité ${(level * 100).toInt()} %"
                                } else {
                                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * maximum), 0)
                                    hint = "Volume ${(level * 100).toInt()} %"
                                }
                            }
                        )
                    }
                }
        )
        if (hint.isNotEmpty()) {
            Text(hint, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Color(0xCC000000)).padding(14.dp))
        }
        if (Playback.preparing || (Playback.buffering && Playback.errorText.isEmpty() && !Playback.failed)) {
            Column(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color(0xCC000000)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(color = Sky)
                Text(
                    if (Playback.preparing) "Préparation du flux..." else if (buffered in 1..99) "Chargement $buffered %" else "Chargement...",
                    color = Color.White,
                    fontSize = 14.sp
                )
            }
        }
        if (Playback.errorText.isNotEmpty() || Playback.failed) {
            Column(
                Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp)).background(Color(0xCC000000)).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(Playback.errorText.ifEmpty { "Ce fichier ne peut pas être lu." }, color = Alert)
                TextButton(onClick = { Playback.retry(context) }) { Text("Réessayer", color = Color.White) }
            }
        }
        if (locked) {
            if (visible) {
                Box(Modifier.align(Alignment.CenterStart).padding(16.dp)) {
                    Option("Déverrouiller", true) { locked = false }
                }
            }
        } else if (visible) {
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99000000)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Control(Ic.back, "Retour", 44) { onBack() }
                Text(Playback.title, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (item != null) Control(Ic.share, "Envoyer", 44) { Library.share(context, item) }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDuration((drag?.let { (it * duration).toLong() } ?: position) / 1000.0), color = Color.White, fontSize = 13.sp)
                    Text(formatDuration(duration / 1000.0), color = Color.White, fontSize = 13.sp)
                }
                Slider(
                    value = drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    onValueChange = { drag = it },
                    onValueChangeFinished = {
                        drag?.let { player?.seekTo((it * duration).toLong()) }
                        drag = null
                        touched += 1
                    }
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    Control(Ic.previous, "Précédent") {
                        if (Playback.currentHit != null) Playback.previousHit(context) else player?.seekToPrevious()
                        touched += 1
                    }
                    TextButton(onClick = { player?.seekBack(); touched += 1 }) { Text("-10", color = Color.White, fontSize = 16.sp) }
                    Control(if (Playback.playing) Ic.pause else Ic.play, "Lecture", 68, true) { Playback.toggle(); touched += 1 }
                    TextButton(onClick = { player?.seekForward(); touched += 1 }) { Text("+10", color = Color.White, fontSize = 16.sp) }
                    Control(Ic.forward, "Suivant") {
                        if (Playback.currentHit != null) Playback.nextHit(context) else player?.seekToNext()
                        touched += 1
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Option("Vitesse ${if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()}x", speed != 1f) {
                        val speeds = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)
                        speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                        player?.setPlaybackSpeed(speed)
                        touched += 1
                    }
                    Option(
                        when (repeat) {
                            Player.REPEAT_MODE_ONE -> "Répéter 1"
                            Player.REPEAT_MODE_ALL -> "Répéter tout"
                            else -> "Répéter"
                        },
                        repeat != Player.REPEAT_MODE_OFF
                    ) {
                        repeat = when (repeat) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                        player?.repeatMode = repeat
                        touched += 1
                    }
                    Option("Aléatoire", shuffle) {
                        shuffle = !shuffle
                        player?.shuffleModeEnabled = shuffle
                        touched += 1
                    }
                }
                if (video) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Option("Pivoter", wide) {
                            wide = !wide
                            activity?.requestedOrientation =
                                if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                        Option("Remplir", zoom) { zoom = !zoom }
                        Option("Verrouiller") { locked = true }
                    }
                }
            }
        }
    }
    if (!wide && !Playback.inPip) RelatedPanel(Modifier.height(260.dp))
    }
}

@Composable
fun PhotoScreen(model: AppModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val list = model.playing
    val pager = rememberPagerState(initialPage = model.start.coerceAtLeast(0)) { list.size }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            Preview(list[page], 1440, ContentScale.Fit, Modifier.fillMaxSize())
        }
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99000000)).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Control(Ic.back, "Retour", 44) { onBack() }
            val item = list.getOrNull(pager.currentPage)
            Text(item?.let { cleanName(it.name) } ?: "", color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (item != null) Control(Ic.share, "Envoyer", 44) { Library.share(context, item) }
        }
    }
}

@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
            .background(Blue).clickable { onOpen() }.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(Playback.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Control(Ic.previous, "Précédent", 40) { Playback.controller?.seekToPrevious() }
        Control(if (Playback.playing) Ic.pause else Ic.play, "Lecture", 40) { Playback.toggle() }
        Control(Ic.forward, "Suivant", 40) { Playback.controller?.seekToNext() }
        Control(Ic.close, "Arrêter", 40) { Playback.close() }
    }
}
