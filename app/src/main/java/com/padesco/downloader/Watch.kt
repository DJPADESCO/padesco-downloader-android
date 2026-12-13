@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.padesco.downloader

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.Dialog

@Composable
private fun Control(icon: ImageVector, label: String, size: Int = 52, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(if (on) Blue else Color.Transparent).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size((size / 2).dp)) }
}

@Composable
private fun Skip10(forward: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (forward) Ic.skipForward else Ic.skipBack,
            contentDescription = if (forward) "Avancer de 10 secondes" else "Reculer de 10 secondes",
            tint = Color.White,
            modifier = Modifier.size(36.dp)
        )
        Text("10", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Option(text: String, on: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Blue else NavyLight)
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Text(text, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun Glass(icon: ImageVector, label: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color(0x40FFFFFF)).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size((size * 0.5f).dp)) }
}

@Composable
private fun MoreButton(onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Text("\u22EF", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun MenuLine(icon: ImageVector, text: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onClick() }.padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(text, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        if (value.isNotEmpty()) Text(value, color = Sky, fontSize = 14.sp)
    }
}

@Composable
private fun SeekBar(fraction: Float, onDrag: (Float) -> Unit, onDone: (Float) -> Unit) {
    val f = fraction.coerceIn(0f, 1f)
    val drag = rememberUpdatedState(onDrag)
    val done = rememberUpdatedState(onDone)
    Box(
        Modifier.fillMaxWidth().height(30.dp)
            .pointerInput(Unit) {
                detectTapGestures(onTap = { done.value((it.x / size.width).coerceIn(0f, 1f)) })
            }
            .pointerInput(Unit) {
                var last = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        last = (it.x / size.width).coerceIn(0f, 1f)
                        drag.value(last)
                    },
                    onDragEnd = { done.value(last) },
                    onDragCancel = { done.value(last) },
                    onHorizontalDrag = { change, _ ->
                        last = (change.position.x / size.width).coerceIn(0f, 1f)
                        drag.value(last)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF)))
        Box(Modifier.fillMaxWidth(f).height(3.dp).background(Sky))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(f.coerceAtLeast(0.001f)))
            Box(Modifier.size(13.dp).clip(CircleShape).background(Color.White))
            Spacer(Modifier.weight((1f - f).coerceAtLeast(0.001f)))
        }
    }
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
    val canPip = remember { Build.VERSION.SDK_INT >= 26 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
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
            (activity as? MainActivity)?.refreshPip()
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
    LaunchedEffect(Playback.playing, Playback.video, Playback.index, Playback.title, WatchPrefs.autoPip) {
        (activity as? MainActivity)?.refreshPip()
    }

    var menu by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val full = wide || landscape
    DisposableEffect(full, video) {
        val window = activity?.window
        if (window != null) {
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            if (full && video) {
                bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            } else {
                bars.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
    Column(Modifier.fillMaxSize()) {
    Box(if (full || Playback.currentHit == null) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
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
        } else if (!Playback.preparing) {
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
                    Option("D\u00e9verrouiller", true) { locked = false }
                }
            }
        } else if (visible) {
            if (!full) {
                Row(
                    Modifier.align(Alignment.TopStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Control(Ic.back, "Retour", 40) { onBack() }
                    Spacer(Modifier.weight(1f))
                    MoreButton { menu = true; touched += 1 }
                }
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(26.dp)
                ) {
                    Glass(Ic.previous, "Pr\u00e9c\u00e9dent", 40) {
                        Playback.skipPrevious(context)
                        touched += 1
                    }
                    Glass(if (Playback.playing) Ic.pause else Ic.play, "Lecture", 56) { Playback.toggle(); touched += 1 }
                    Glass(Ic.forward, "Suivant", 40) {
                        Playback.skipNext(context)
                        touched += 1
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000))))
                        .padding(start = 12.dp, end = 4.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(formatDuration((drag?.let { (it * duration).toLong() } ?: position) / 1000.0), color = Color.White, fontSize = 11.sp)
                        Text(" / " + formatDuration(duration / 1000.0), color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        if (video) {
                            Control(Ic.expand, "Plein \u00e9cran", 32) {
                                wide = true
                                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                        }
                    }
                    Box(Modifier.padding(end = 8.dp)) {
                        SeekBar(
                            fraction = drag ?: if (duration > 0) (position.toFloat() / duration) else 0f,
                            onDrag = { drag = it },
                            onDone = {
                                player?.seekTo((it * duration).toLong())
                                drag = null
                                touched += 1
                            }
                        )
                    }
                }
            } else {
            Row(
                Modifier.align(Alignment.TopStart).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Control(Ic.back, "Retour", 44) { onBack() }
                Text(Playback.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (item != null && !Kids.on) Control(Ic.share, "Envoyer", 44) { Library.share(context, item) }
                MoreButton { menu = true; touched += 1 }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 2.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDuration((drag?.let { (it * duration).toLong() } ?: position) / 1000.0), color = Color.White, fontSize = 12.sp)
                    Text(formatDuration(duration / 1000.0), color = Color.White, fontSize = 12.sp)
                }
                SeekBar(
                    fraction = drag ?: if (duration > 0) (position.toFloat() / duration) else 0f,
                    onDrag = { drag = it },
                    onDone = {
                        player?.seekTo((it * duration).toLong())
                        drag = null
                        touched += 1
                    }
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (video) Control(Ic.lock, "Verrouiller", 36) { locked = true } else Spacer(Modifier.size(36.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Control(Ic.previous, "Pr\u00e9c\u00e9dent", 36) {
                            Playback.skipPrevious(context)
                            touched += 1
                        }
                        Skip10(false) { player?.seekBack(); touched += 1 }
                        Control(if (Playback.playing) Ic.pause else Ic.play, "Lecture", 56) { Playback.toggle(); touched += 1 }
                        Skip10(true) { player?.seekForward(); touched += 1 }
                        Control(Ic.forward, "Suivant", 36) {
                            Playback.skipNext(context)
                            touched += 1
                        }
                    }
                    if (video) {
                        Control(Ic.rotate, "Pivoter", 36) {
                            wide = !wide
                            activity?.requestedOrientation =
                                if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    } else {
                        Spacer(Modifier.size(36.dp))
                    }
                }
            }
        }
            }
    }
    if (!full && !Playback.inPip) {
        val now = Playback.currentHit
        if (now != null) WatchBelow(now, Modifier.weight(1f)) else if (WatchPrefs.related) RelatedPanel(Modifier.height(260.dp))
    }
    }
    if (!full && !Playback.inPip) DownloadFab()
    }
    if (menu) {
        Dialog(onDismissRequest = { menu = false }) {
            Column(Modifier.clip(RoundedCornerShape(22.dp)).background(NavyLight).padding(8.dp)) {
                MenuLine(Ic.speed, "Vitesse", if (speed == speed.toInt().toFloat()) speed.toInt().toString() + "x" else speed.toString() + "x") {
                    val speeds = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)
                    speed = speeds[(speeds.indexOf(speed) + 1) % speeds.size]
                    player?.setPlaybackSpeed(speed)
                }
                MenuLine(
                    Ic.repeat,
                    "R\u00e9p\u00e9ter",
                    when (repeat) {
                        Player.REPEAT_MODE_ONE -> "Une fois"
                        Player.REPEAT_MODE_ALL -> "Tout"
                        else -> "Non"
                    }
                ) {
                    repeat = when (repeat) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    player?.repeatMode = repeat
                }
                MenuLine(Ic.shuffle, "Al\u00e9atoire", if (shuffle) "Oui" else "Non") {
                    shuffle = !shuffle
                    player?.shuffleModeEnabled = shuffle
                }
                if (Playback.currentHit != null) {
                    MenuLine(Ic.queue, "\u00c0 suivre", if (WatchPrefs.related) "Oui" else "Non") {
                        WatchPrefs.setRelated(context, !WatchPrefs.related)
                    }
                }
                if (video) {
                    MenuLine(Ic.rotate, "Pivoter", if (wide) "Paysage" else "Auto") {
                        wide = !wide
                        activity?.requestedOrientation =
                            if (wide) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        menu = false
                    }
                    MenuLine(Ic.expand, "Remplir l'\u00e9cran", if (zoom) "Oui" else "Non") { zoom = !zoom }
                    MenuLine(Ic.lock, "Verrouiller", "") {
                        locked = true
                        menu = false
                    }
                    if (canPip) MenuLine(Ic.pip, "Fen\u00eatre", "") {
                        menu = false
                        (activity as? MainActivity)?.enterPip()
                    }
                }
            }
        }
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
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
            .background(Navy).clickable { onOpen() }.padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(Playback.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Control(Ic.previous, "Précédent", 40) { Playback.skipPrevious(context) }
        Control(if (Playback.playing) Ic.pause else Ic.play, "Lecture", 40) { Playback.toggle() }
        Control(Ic.forward, "Suivant", 40) { Playback.skipNext(context) }
        Control(Ic.close, "Arrêter", 40) { Playback.close() }
    }
}
