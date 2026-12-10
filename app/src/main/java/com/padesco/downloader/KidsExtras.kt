package com.padesco.downloader

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val XInk = Color(0xFF0A1330)
private val XSoft = Color(0xFF5A6788)

object KidsTime {
    var limit by mutableStateOf(0)
    var used by mutableStateOf(0)
    var extra by mutableStateOf(0)
    var over by mutableStateOf(false)

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun today(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)
    }

    private fun rollover(context: Context) {
        val saved = prefs(context)
        val day = today()
        if (day > saved.getInt("kidsday", 0)) {
            saved.edit().putInt("kidsday", day).putInt("kidsused", 0).putInt("kidsextra", 0).apply()
        }
    }

    fun enabled(context: Context): Boolean = limit > 0 && Parental.on(context)

    private fun refresh(context: Context) {
        over = enabled(context) && used >= (limit + extra) * 60
    }

    fun load(context: Context) {
        rollover(context)
        val saved = prefs(context)
        limit = saved.getInt("kidslimit", 0).coerceIn(0, 600)
        used = saved.getInt("kidsused", 0).coerceAtLeast(0)
        extra = saved.getInt("kidsextra", 0).coerceAtLeast(0)
        refresh(context)
    }

    fun save(context: Context) {
        prefs(context).edit().putInt("kidsused", used).putInt("kidsextra", extra).apply()
    }

    fun tick(context: Context) {
        val before = prefs(context).getInt("kidsday", 0)
        rollover(context)
        if (prefs(context).getInt("kidsday", 0) != before) {
            used = 0
            extra = 0
        }
        used += 1
        refresh(context)
        if (used % 5 == 0 || over) save(context)
    }

    fun setLimit(context: Context, minutes: Int) {
        limit = minutes.coerceIn(0, 600)
        prefs(context).edit().putInt("kidslimit", limit).apply()
        refresh(context)
    }

    fun grant(context: Context, minutes: Int) {
        extra += minutes.coerceAtLeast(0)
        save(context)
        refresh(context)
    }

    fun reset(context: Context) {
        used = 0
        extra = 0
        save(context)
        refresh(context)
    }
}

object KidsSound {
    var melodies by mutableStateOf(true)
    private var player: MediaPlayer? = null
    private var jingle: MediaPlayer? = null
    private var last = -1

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context) {
        melodies = prefs(context).getBoolean("kidsmelodies", true)
    }

    fun setMelodies(context: Context, value: Boolean) {
        melodies = value
        prefs(context).edit().putBoolean("kidsmelodies", value).apply()
        if (!value) stopMelodies()
    }

    private fun audio(context: Context): AudioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun quiet(context: Context): Boolean = audio(context).ringerMode != AudioManager.RINGER_MODE_NORMAL

    private fun raw(context: Context, name: String): Int = context.resources.getIdentifier(name, "raw", context.packageName)

    fun playJingle(context: Context) {
        val app = context.applicationContext
        if (quiet(app)) return
        val id = raw(app, "kids_jingle")
        if (id == 0) return
        try {
            stopJingle()
            val p = MediaPlayer.create(app, id) ?: return
            p.setVolume(0.6f, 0.6f)
            p.setOnCompletionListener {
                it.release()
                if (jingle === it) jingle = null
            }
            jingle = p
            p.start()
        } catch (e: Exception) {
            jingle = null
        }
    }

    fun stopJingle() {
        val p = jingle
        jingle = null
        try {
            p?.stop()
        } catch (e: Exception) {
        }
        p?.release()
    }

    fun startMelodies(context: Context) {
        val app = context.applicationContext
        if (player != null || quiet(app)) return
        if (audio(app).isMusicActive) return
        next(app)
    }

    private fun next(app: Context) {
        val ids = (1..9).map { raw(app, "kids_melodie_$it") }.filter { it != 0 }
        if (ids.isEmpty()) return
        var pick = ids.random()
        if (ids.size > 1) {
            while (ids.indexOf(pick) == last) pick = ids.random()
        }
        last = ids.indexOf(pick)
        try {
            val p = MediaPlayer.create(app, pick) ?: return
            p.setVolume(0.25f, 0.25f)
            p.setOnCompletionListener {
                it.release()
                if (player === it) {
                    player = null
                    next(app)
                }
            }
            player = p
            p.start()
        } catch (e: Exception) {
            player = null
        }
    }

    fun stopMelodies() {
        val p = player
        player = null
        try {
            p?.stop()
        } catch (e: Exception) {
        }
        p?.release()
    }
}

@Composable
internal fun rememberResumed(): State<Boolean> {
    val owner = LocalLifecycleOwner.current
    val state = remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.value = true
            if (event == Lifecycle.Event.ON_PAUSE) state.value = false
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return state
}

@Composable
internal fun KidsClock(counting: Boolean) {
    val context = LocalContext.current
    val resumed = rememberResumed()
    val active by rememberUpdatedState(counting)
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            if (active && KidsTime.enabled(context) && (resumed.value || Playback.playing)) KidsTime.tick(context)
        }
    }
    DisposableEffect(Unit) { onDispose { KidsTime.save(context) } }
}

@Composable
internal fun KidsMelodies(allowed: Boolean) {
    val context = LocalContext.current
    val resumed = rememberResumed()
    val go = allowed && KidsSound.melodies && resumed.value
    LaunchedEffect(go) {
        if (go) KidsSound.startMelodies(context) else KidsSound.stopMelodies()
    }
    DisposableEffect(Unit) { onDispose { KidsSound.stopMelodies() } }
}

@Composable
internal fun KidsIntro(onDone: () -> Unit) {
    val context = LocalContext.current
    val grow = remember { Animatable(0.4f) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        KidsSound.playJingle(context)
        launch { fade.animateTo(1f, tween(450)) }
        grow.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        delay(1100L)
        onDone()
    }
    DisposableEffect(Unit) { onDispose { KidsSound.stopJingle() } }
    Column(
        Modifier.fillMaxSize().clickable { onDone() },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.graphicsLayer {
                scaleX = grow.value
                scaleY = grow.value
                alpha = fade.value
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(painterResource(R.drawable.kids_videos), contentDescription = null, modifier = Modifier.size(64.dp))
                Image(painterResource(R.drawable.kids_music), contentDescription = null, modifier = Modifier.size(64.dp))
                Image(painterResource(R.drawable.kids_books), contentDescription = null, modifier = Modifier.size(64.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("PDL Kids", color = XInk, fontSize = 44.sp, fontWeight = FontWeight.Black)
            Text("Bienvenue !", color = XSoft, fontSize = 18.sp)
        }
    }
}

@Composable
internal fun KidsTimeUp(onParent: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(Orange), contentAlignment = Alignment.Center) {
            Icon(Ic.lock, contentDescription = null, tint = Navy, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("C'est fini pour aujourd'hui", color = XInk, fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("À demain ! Si tu veux continuer, demande à un parent.", color = XSoft, fontSize = 17.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onParent, modifier = Modifier.height(56.dp)) { Text("Un parent", fontSize = 17.sp) }
    }
}

@Composable
internal fun KidsExtend(onClose: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Temps d'écran terminé") },
        text = { Text("Ajouter du temps pour aujourd'hui, ou quitter PDL Kids ?") },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                listOf(15, 30, 60).forEach { minutes ->
                    TextButton(onClick = {
                        KidsTime.grant(context, minutes)
                        onClose()
                    }) { Text("+ $minutes min") }
                }
                TextButton(onClick = onLeave) { Text("Quitter PDL Kids") }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler") } }
    )
}

@Composable
internal fun KidsExtraSettings() {
    val context = LocalContext.current
    val choices = listOf(0 to "Aucun", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "1 h", 90 to "1 h 30", 120 to "2 h")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Temps d'écran par jour", color = XInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            choices.forEach { (minutes, label) ->
                FilterChip(selected = KidsTime.limit == minutes, onClick = { KidsTime.setLimit(context, minutes) }, label = { Text(label, fontSize = 12.sp) })
            }
        }
        if (KidsTime.limit > 0) {
            Text("Aujourd'hui : " + (KidsTime.used / 60) + " min utilisées sur " + (KidsTime.limit + KidsTime.extra) + " min.", color = XSoft, fontSize = 12.sp)
            TextButton(onClick = { KidsTime.reset(context) }) { Text("Remettre le compteur à zéro", color = XInk) }
        } else {
            Text("Sans limite. Quand la durée est atteinte, l'écran « C'est fini pour aujourd'hui » apparaît et seul ton code permet de continuer.", color = XSoft, fontSize = 12.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mélodies de fond", color = XInk)
                Text("Douces, à volume bas. Elles s'arrêtent dès qu'une vidéo, une musique ou un jeu démarre. Coupées en mode silencieux.", color = XSoft, fontSize = 12.sp)
            }
            Switch(checked = KidsSound.melodies, onCheckedChange = { KidsSound.setMelodies(context, it) })
        }
    }
}
