package com.padesco.downloader

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.annotation.RequiresApi
import android.content.res.Configuration
import android.util.Rational
import android.widget.Toast
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PIP_ACTION = "com.padesco.downloader.PIP"
private const val PIP_CODE = "pdl_pip"

private val TabOrder = listOf("home", "download", "games", "me")

private fun screenTransition(from: String, to: String): ContentTransform {
    val a = TabOrder.indexOf(from)
    val b = TabOrder.indexOf(to)
    val direction = when {
        a >= 0 && b >= 0 -> if (b > a) 1 else -1
        b >= 0 -> -1
        else -> 1
    }
    return (fadeIn(tween(200)) + slideInHorizontally(tween(220)) { it / 12 * direction }) togetherWith
        (fadeOut(tween(120)) + slideOutHorizontally(tween(220)) { -it / 12 * direction })
}

class MainActivity : ComponentActivity() {
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val needed = ArrayList<String>()
        if (Build.VERSION.SDK_INT < 29) needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (needed.isNotEmpty()) permissions.launch(needed.toTypedArray())
        DownloadState.open.value = intent?.getStringExtra("open")
        if (savedInstanceState == null) receive(intent)
        val bootPrefs = getSharedPreferences("padesco", 0)
        Extra.jamendoId = bootPrefs.getString("jamendoid", "") ?: ""
        WatchPrefs.load(this)
        Status.load(this)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(pipReceiver, IntentFilter(PIP_ACTION), Context.RECEIVER_NOT_EXPORTED)
            pipListening = true
        } else if (Build.VERSION.SDK_INT >= 26) {
            registerReceiver(pipReceiver, IntentFilter(PIP_ACTION))
            pipListening = true
        }
        val crashes = if (bootPrefs.getBoolean("booting", false)) bootPrefs.getInt("crashes", 0) + 1 else 0
        bootPrefs.edit().putInt("crashes", crashes).putBoolean("booting", true).apply()
        Safe.on = crashes >= 3
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            bootPrefs.edit().putInt("crashes", 0).putBoolean("booting", false).apply()
        }, 8000)
        UpdateAlert.schedule(this, !Safe.on)
        TextSize.mode = getSharedPreferences("padesco", 0).getString("textsize", "normal") ?: "normal"
        Sfx.init(this)
        Playback.connect(this)
        setContent {
            val base = LocalDensity.current
            val scale = when (TextSize.mode) {
                "small" -> minOf(base.fontScale, 0.9f)
                "large" -> base.fontScale
                else -> minOf(base.fontScale, 1.0f)
            }
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Orange,
                    onPrimary = Navy,
                    background = Navy,
                    surface = Navy,
                    onSurface = Color.White,
                    surfaceVariant = Color(0xFF141B30),
                    onSurfaceVariant = PageMist
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Navy) {
                    App()
                }
            }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        DownloadState.open.value = intent.getStringExtra("open")
        receive(intent)
    }

    private fun receive(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        Bonus.link(intent.getStringExtra(Intent.EXTRA_TEXT))?.let { DownloadState.shared.value = it }
    }

    private var leftAt = 0L

    private var pipListening = false

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(PIP_CODE, 0)) {
                1 -> Playback.skipPrevious(context)
                2 -> Playback.toggle()
                3 -> Playback.skipNext(context)
            }
        }
    }

    @RequiresApi(26)
    private fun pipAction(icon: Int, title: String, code: Int): RemoteAction {
        val send = PendingIntent.getBroadcast(
            this,
            code,
            Intent(PIP_ACTION).setPackage(packageName).putExtra(PIP_CODE, code),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), title, title, send)
    }

    @RequiresApi(26)
    private fun pipParams(): PictureInPictureParams {
        val size = Playback.controller?.videoSize
        val width = size?.width ?: 0
        val height = size?.height ?: 0
        val ratio = if (width > 0 && height > 0) (width.toDouble() / height).coerceIn(0.45, 2.3) else 16.0 / 9.0
        val playing = Playback.playing
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .setActions(
                listOf(
                    pipAction(R.drawable.ic_pip_previous, "Précédent", 1),
                    pipAction(if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play, if (playing) "Pause" else "Lecture", 2),
                    pipAction(R.drawable.ic_pip_next, "Suivant", 3)
                )
            )
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(WatchPrefs.autoPip && Playback.watching && Playback.video && playing)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    fun refreshPip() {
        if (Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            try {
                setPictureInPictureParams(pipParams())
            } catch (e: Exception) {
            }
        }
    }

    fun enterPip(): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            try {
                Playback.inPip = true
                if (enterPictureInPictureMode(pipParams())) return true
            } catch (e: Exception) {
            }
            Playback.inPip = false
        }
        return false
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (WatchPrefs.autoPip && Playback.watching && Playback.video && Playback.playing && !Playback.inPip) enterPip()
    }

    override fun onDestroy() {
        if (pipListening) {
            try {
                unregisterReceiver(pipReceiver)
            } catch (e: Exception) {
            }
            pipListening = false
        }
        super.onDestroy()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        Playback.inPip = isInPictureInPictureMode
    }

    override fun onStart() {
        super.onStart()
        DownloadState.returns.value += 1
        Voice.visible = true
        Voice.enabled = getSharedPreferences("padesco", 0).getBoolean("voice", true)
        val away = System.currentTimeMillis() - leftAt
        if (away > 10000L && intent?.action != Intent.ACTION_SEND && intent?.getStringExtra("open") == null) {
            window.decorView.postDelayed({ if (!Playback.playing) Voice.say(this, "bienvenue") }, 1200)
        }
    }

    override fun onStop() {
        super.onStop()
        Voice.visible = false
        Voice.stop()
        Sfx.pause()
        leftAt = System.currentTimeMillis()
        getSharedPreferences("padesco", 0).edit().putBoolean("booting", false).apply()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) ClipState.check(this)
    }
}

@Composable
fun App() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val model = remember {
        AppModel().apply {
            tier = Device.tier(context)
            mode = context.getSharedPreferences("padesco", 0).getString("mode", "simple") ?: "simple"
            parts = context.getSharedPreferences("padesco", 0).getBoolean("parts", true)
            Engine.parts = parts
            wifiOnly = context.getSharedPreferences("padesco", 0).getBoolean("wifionly", false)
            parental = Parental.on(context)
            Kids.load(context)
            Features.load(context)
            Adult.load(context)
            faves = Faves.load(context)
            alerts = context.getSharedPreferences("padesco", 0).getBoolean("updatealerts", true)
            news = context.getSharedPreferences("padesco", 0).getBoolean("newsalerts", true)
            voice = context.getSharedPreferences("padesco", 0).getBoolean("voice", true)
            effects = context.getSharedPreferences("padesco", 0).getBoolean("fx", true)
            Voice.enabled = voice
            recents = Bonus.recents(context)
        }
    }
    val status by DownloadState.flow.collectAsState()
    val freshInstall = remember { !context.getSharedPreferences("padesco", 0).getBoolean("guide", false) }
    val clip by ClipState.link.collectAsState()
    val motion = remember { motionEnabled(context) }
    val power = context.getSystemService(PowerManager::class.java)
    val optimized = power != null && !power.isIgnoringBatteryOptimizations(context.packageName)

    LaunchedEffect(Unit) {
        model.interrupted = JobStore.wasInterrupted(context) && DownloadState.flow.value.state == "idle"
        if (DownloadState.queue.value.isEmpty() && DownloadState.flow.value.state != "running") {
            DownloadState.queue.value = JobStore.loadQueue(context)
        }
        model.engineBusy = true
        model.engine = "Préparation du moteur..."
        try {
            withContext(Dispatchers.IO) { Engine.ensureInit(context) }
            model.engine = ""
            model.ready = true
            if (Engine.updateDue(context) && Errors.online(context) && DownloadState.flow.value.state != "running") {
                withContext(Dispatchers.IO) {
                    try {
                        Engine.update(context, true)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                    }
                }
            }
        } catch (e: Exception) {
            model.engine = "Le moteur n'a pas pu démarrer : ${e.message}"
        } finally {
            model.engineBusy = false
        }
    }

    val target by DownloadState.open.collectAsState()
    LaunchedEffect(target) {
        when (target) {
            "library" -> {
                model.filter = when ((model.lastRequest ?: JobStore.last(context))?.choice?.kind) {
                    "audio" -> "audio"
                    "image" -> "image"
                    "file" -> "file"
                    else -> "video"
                }
                model.screen = "library"
            }
            "download" -> if (DownloadState.flow.value.state != "idle") model.screen = "download"
            "watch" -> model.screen = "watch"
        }
        if (target != null) DownloadState.open.value = null
    }

    fun installUpdate() {
        val release = model.release ?: return
        if (model.updatePercent != null) return
        model.updatePercent = 0
        scope.launch {
            var failures = 0
            try {
                var apk = model.apk
                while (apk == null) {
                    if (!Errors.online(context)) {
                        model.updateWaiting = true
                        delay(3000)
                        continue
                    }
                    model.updateWaiting = false
                    try {
                        apk = withContext(Dispatchers.IO) {
                            Updater.download(context.applicationContext, release) { model.updatePercent = it.toInt() }
                        }
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        failures += 1
                        if (failures >= 20) throw e
                        model.updateWaiting = true
                        delay(5000)
                    }
                }
                model.apk = apk
                if (!Updater.install(context, apk)) {
                    model.updateNote = "Autorise PDL à installer, puis touche Installer."
                    model.message = model.updateNote
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                model.updateNote = "Mise à jour impossible pour le moment."
                model.message = model.updateNote
            } finally {
                model.updatePercent = null
                model.updateWaiting = false
            }
        }
    }

    var checkedAt by remember { mutableStateOf(0L) }

    fun checkUpdate(manual: Boolean) {
        if (!BuildConfig.SELF_UPDATE || model.updatePercent != null) return
        val now = System.currentTimeMillis()
        if (!manual && now - checkedAt < 60000L) return
        checkedAt = now
        if (manual) model.updateNote = "Vérification..."
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) { Updater.check(context.applicationContext) }
                if (found?.version != model.release?.version) model.apk = null
                model.release = found
                if (manual) {
                    model.updateNote = if (found == null) "PDL est à jour · ${BuildConfig.VERSION_NAME}" else "Nouvelle version disponible."
                }
                if (found != null && model.apk == null && DownloadState.flow.value.state != "running" && Updater.started(context, found)) installUpdate()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                checkedAt = 0L
                if (manual) model.updateNote = "Vérification impossible (" + (e.message ?: e.javaClass.simpleName).take(60) + ")"
            }
        }
    }

    model.recheck = { checkUpdate(true) }
    LaunchedEffect(Unit) {
        Status.load(context)
        Status.refresh(context)
    }

    val returns by DownloadState.returns.collectAsState()
    LaunchedEffect(returns) { checkUpdate(false) }

    fun startJob(request: JobRequest) {
        model.lastRequest = request
        model.url = ""
        model.interrupted = false
        model.message = ""
        DownloadState.flow.value = DownloadStatus("running", 0f, "Démarrage...")
        DownloadState.pending = request
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        if (model.screen == "result") {
            model.goBack()
            Quiet.say("T\u00e9l\u00e9chargement lanc\u00e9 \u00b7 retrouve-le dans T\u00e9l\u00e9chargements")
        } else {
            model.screen = "download"
        }
    }

    fun download() {
        val current = model.media ?: return
        val urls = if (current.type == "playlist") {
            current.entries.filterIndexed { index, _ -> index in model.picked }.map { it.url }
        } else {
            null
        }
        val request = JobRequest(model.url.trim(), current, model.choice, urls)
        if (model.wifiOnly && Bonus.metered(context)) {
            model.message = "Wi-Fi seulement est activé. Connecte-toi à un Wi-Fi."
            return
        }
        if (DownloadState.flow.value.state == "running") {
            DownloadState.queue.value = DownloadState.queue.value + request
            JobStore.saveQueue(context, DownloadState.queue.value)
            Quiet.say("Ajout\u00e9 \u00e0 la file d'attente \u00b7 retrouve-le dans T\u00e9l\u00e9chargements")
            model.url = ""
            if (model.screen == "result") model.goBack()
            return
        }
        scope.launch {
            model.preparing = true
            model.message = ""
            val prepared = withContext(Dispatchers.IO) { Engine.prepare(request) }
            model.preparing = false
            if (prepared.error != null) {
                model.message = prepared.error
                return@launch
            }
            val size = when {
                request.media.type == "file" -> request.media.size ?: 0L
                request.choice.kind == "audio" -> request.media.audioSize ?: 0L
                else -> request.media.rows.firstOrNull { it.height == request.choice.quality }?.size ?: 0L
            }
            val warnings = if (Bonus.metered(context) && size > 50L * 1024 * 1024) {
                prepared.warnings + "Tu utilises tes données mobiles : environ ${formatSize(size)}."
            } else {
                prepared.warnings
            }
            if (warnings.isNotEmpty()) {
                model.warnings = warnings
                model.pendingRequest = request
                return@launch
            }
            startJob(request)
        }
    }

    fun analyze() {
        if (Kids.on) return
        val link = model.url.trim()
        if (link.isEmpty()) return
        if (Parental.blockedAddress(context, link) || Parental.blockedText(context, link)) {
            model.message = "Bloqué par le contrôle parental."
            return
        }
        if (!link.startsWith("http", ignoreCase = true)) {
            model.message = ""
            model.query = link
            model.screen = "results"
            return
        }
        val job = scope.launch {
            model.analyzing = true
            model.message = ""
            model.media = null
            model.found = ""
            model.finished = false
            Voice.link(context, link)
            val began = System.currentTimeMillis()
            if (youtubeId(link) != null) {
                launch {
                    model.found = withContext(Dispatchers.IO) { Tube.title(link) } ?: ""
                }
            }
            try {
                val result = Sources.named(link, withContext(Dispatchers.IO) { Engine.analyze(link) })
                model.seconds = (System.currentTimeMillis() - began) / 1000.0
                model.media = result
                model.choice = defaultChoice(result, model.mode == "pro", model.tier)
                model.picked = result.entries.indices.toSet()
                model.moreOptions = false
                model.finished = true
                Voice.say(context, Bonus.advice(result, model.tier, model.mode == "pro"))
                Bonus.remember(context, link, result.title)
                model.recents = Bonus.recents(context)
                delay(700)
                model.screen = "result"
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                model.message = if (e is IllegalArgumentException) {
                    e.message ?: "Le lien n'est pas valide."
                } else {
                    Errors.explain(context, e)
                }
                model.screen = "home"
            } finally {
                model.analyzing = false
            }
        }
        model.cancelAnalyze = {
            job.cancel()
            model.analyzing = false
            model.finished = false
        }
    }

    fun startQuiet(request: JobRequest) {
        model.lastRequest = request
        model.interrupted = false
        DownloadState.flow.value = DownloadStatus("running", 0f, "D\u00e9marrage...")
        DownloadState.pending = request
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        Quiet.say("T\u00e9l\u00e9chargement lanc\u00e9 \u00b7 retrouve-le dans T\u00e9l\u00e9chargements")
    }

    fun downloadQuiet(request: JobRequest) {
        if (model.wifiOnly && Bonus.metered(context)) {
            Toast.makeText(context, "Wi-Fi seulement est activ\u00e9. Connecte-toi \u00e0 un Wi-Fi.", Toast.LENGTH_LONG).show()
            return
        }
        if (DownloadState.flow.value.state == "running") {
            DownloadState.queue.value = DownloadState.queue.value + request
            JobStore.saveQueue(context, DownloadState.queue.value)
            Quiet.say("Ajout\u00e9 \u00e0 la file d'attente \u00b7 retrouve-le dans T\u00e9l\u00e9chargements")
            return
        }
        scope.launch {
            val prepared = withContext(Dispatchers.IO) { Engine.prepare(request) }
            val problem = prepared.error
            if (problem != null) {
                Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
                return@launch
            }
            val size = when {
                request.media.type == "file" -> request.media.size ?: 0L
                request.choice.kind == "audio" -> request.media.audioSize ?: 0L
                else -> request.media.rows.firstOrNull { it.height == request.choice.quality }?.size ?: 0L
            }
            val warnings = if (Bonus.metered(context) && size > 50L * 1024 * 1024) {
                prepared.warnings + "Tu utilises tes donn\u00e9es mobiles : environ ${formatSize(size)}."
            } else {
                prepared.warnings
            }
            if (warnings.isNotEmpty()) {
                model.warnings = warnings
                model.pendingRequest = request
                return@launch
            }
            startQuiet(request)
        }
    }

    fun analyzeQuiet(link: String, title: String) {
        if (Kids.on) return
        if (Parental.blockedAddress(context, link) || Parental.blockedText(context, link)) {
            Toast.makeText(context, "Bloqu\u00e9 par le contr\u00f4le parental.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!model.ready) {
            Toast.makeText(context, "Le moteur d\u00e9marre encore. R\u00e9essaie dans un instant.", Toast.LENGTH_SHORT).show()
            return
        }
        if (Quiet.jobs.any { it.link == link }) return
        val job = QuietJob(link, title)
        Quiet.jobs.add(job)
        job.task = scope.launch {
            try {
                val result = Sources.named(link, withContext(Dispatchers.IO) { Engine.analyze(link) })
                val choice = defaultChoice(result, model.mode == "pro", model.tier)
                val urls = if (result.type == "playlist") result.entries.map { it.url } else null
                val request = JobRequest(link, result, choice, urls)
                Bonus.remember(context, link, result.title)
                model.recents = Bonus.recents(context)
                if (result.title.isNotBlank()) job.title = result.title
                job.start = { downloadQuiet(request) }
                job.choose = {
                    model.url = link
                    model.media = result
                    model.choice = choice
                    model.picked = result.entries.indices.toSet()
                    model.moreOptions = false
                    model.screen = "result"
                }
                job.state = "ready"
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                job.message = if (e is IllegalArgumentException) {
                    e.message ?: "Le lien n'est pas valide."
                } else {
                    Errors.explain(context, e)
                }
                job.state = "error"
            }
        }
    }
    Quiet.analyze = { link, title -> analyzeQuiet(link, title) }
    Quiet.openDownloads = { model.screen = "download" }

    fun updateEngine(nightly: Boolean = true) {
        scope.launch {
            model.ready = false
            model.engineBusy = true
            model.engine = "Mise à jour du moteur..."
            val ok = withContext(Dispatchers.IO) {
                try {
                    Engine.update(context, nightly)
                    true
                } catch (e: Exception) {
                    false
                }
            }
            model.engine = if (ok) "Moteur mis à jour." else "Mise à jour impossible. Vérifie ta connexion."
            model.engineBusy = false
            model.ready = true
        }
    }

    val shared by DownloadState.shared.collectAsState()
    LaunchedEffect(shared, model.ready) {
        val link = shared
        if (link != null && model.ready) {
            DownloadState.shared.value = null
            analyzeQuiet(link, link)
        }
    }

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("padesco", 0)
        if (!prefs.getBoolean("related_v2", false)) {
            WatchPrefs.setRelated(context, true)
            prefs.edit().putBoolean("related_v2", true).apply()
        }
    }

    val auto = model.autoPlay
    LaunchedEffect(auto) {
        if (auto != null) {
            model.autoPlay = null
            val same = Playback.currentHit?.url == auto.url && Playback.active && Playback.errorText.isEmpty() && !Playback.failed
            if (!same) {
                Playback.controller?.pause()
                Playback.playHit(context, auto)
            }
        }
    }

    val actions = Actions(
        analyze = { analyze() },
        paste = {
            clipboard.getText()?.text?.trim()?.let {
                model.url = it
                if (model.ready && !model.analyzing) analyze()
            }
        },
        mode = { value ->
            model.mode = value
            context.getSharedPreferences("padesco", 0).edit().putString("mode", value).apply()
            model.media?.let { model.choice = defaultChoice(it, value == "pro", model.tier) }
        },
        install = { installUpdate() },
        recent = { link ->
            model.url = link
            if (model.ready && !model.analyzing && DownloadState.flow.value.state != "running") analyze()
        },
        clearRecents = {
            Bonus.clear(context)
            model.recents = emptyList()
        },
        shareApp = { Bonus.shareApp(context) },
        voice = { value ->
            model.voice = value
            Voice.enabled = value
            context.getSharedPreferences("padesco", 0).edit().putBoolean("voice", value).apply()
        },
        effects = { value ->
            model.effects = value
            Sfx.enabled = value
            context.getSharedPreferences("padesco", 0).edit().putBoolean("fx", value).apply()
        },
        notifications = {
            val intent = if (Build.VERSION.SDK_INT >= 26) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + context.packageName))
            }
            context.startActivity(intent)
        },
        files = {
            model.filter = when (model.lastRequest?.choice?.kind) {
                "audio" -> "audio"
                "image" -> "image"
                "file" -> "file"
                else -> "video"
            }
            model.screen = "library"
        },
        parts = { value ->
            model.parts = value
            Engine.parts = value
            context.getSharedPreferences("padesco", 0).edit().putBoolean("parts", value).apply()
        },
        download = { download() },
        retry = { (model.lastRequest ?: JobStore.last(context))?.let { startJob(it) } },
        stop = {
            context.startService(
                Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_STOP)
            )
        },
        back = { model.screen = "home" },
        showProgress = { model.screen = "download" },
        newDownload = {
            DownloadState.flow.value = DownloadStatus()
            model.media = null
            model.url = ""
            model.message = ""
            model.screen = "home"
        },
        play = { model.screen = "player" },
        update = { updateEngine() },
        battery = { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
        resume = { JobStore.last(context)?.let { startJob(it) } },
        ignore = {
            JobStore.end(context)
            DownloadState.queue.value = emptyList()
            JobStore.saveQueue(context, emptyList())
            model.interrupted = false
        },
        checkUpdate = { checkUpdate(true) },
        settings = { model.screen = "settings" }
    )

    BackHandler(enabled = model.drawer || model.screen != "home") {
        if (model.drawer) {
            model.drawer = false
            return@BackHandler
        }
        model.goBack()
    }

    if (Kids.on) {
        KidsApp(model)
        return
    }

    val full = model.screen in listOf("player", "watch", "photo", "sample", "web") || (model.screen == "games" && (GameState.current != null || GameState.site != null))
    AppDrawer(model, actions) {
        PageSkin(model, Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                if (!model.analyzing && model.screen !in listOf("player", "watch", "photo", "sample", "settings", "web")) {
                    UpdateBanner(model, status.state == "running", actions)
                }
                Box(Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = if (model.analyzing) "analyze" else model.screen,
                        transitionSpec = {
                            if (motion) screenTransition(initialState, targetState) else fadeIn(tween(90)) togetherWith fadeOut(tween(90))
                        },
                        label = "screen"
                    ) { screen ->
                        when (screen) {
                            "analyze" -> AnalyzeScreen(model)
                            "result" -> ResultScreen(model, status, actions)
                            "download" -> if (status.state == "idle") IdleDownloads(model) else ProgressScreen(model, status, actions)
                            "player" -> PlayerScreen(model) { model.goBack() }
                            "library" -> LibraryScreen(model)
                            "me" -> MeScreen(model, actions)
                            "settings" -> SettingsScreen(model, status.state == "running", actions)
                            "privacy" -> PrivacyScreen(model)
                            "watch" -> WatchScreen { model.goBack() }
                            "photo" -> PhotoScreen(model) { model.goBack() }
                            "results" -> ResultsScreen(model) { model.goBack() }
                            "explore" -> ExplorerScreen(model)
                            "shorts" -> ShortsScreen(model)
                            "games" -> GamesScreen(model)
                            "sample" -> SampleScreen(model, { model.goBack() }) { address ->
                                model.url = address
                                analyze()
                            }
                            "web" -> CatchScreen(model, { model.goBack() }) { address ->
                                model.url = address
                                analyze()
                            }
                            else -> HomeScreen(model, status, optimized, actions)
                        }
                    }
                }
                if (!model.analyzing && !full) {
                    if (Playback.active) MiniPlayer {
                        model.watchFrom = "library"
                        model.screen = "watch"
                    }
                    Spacer(Modifier.navigationBarsPadding().height(FloatingBarSpace))
                }
            }
            if (!model.analyzing && !full) {
                FloatingBar(model, status.state == "running", Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!context.getSharedPreferences("padesco", 0).getBoolean("guide", false)) model.guide = true
    }
    if (model.guide) {
        Guide {
            model.guide = false
            context.getSharedPreferences("padesco", 0).edit().putBoolean("guide", true).apply()
        }
    }

    Intro()

    LaunchedEffect(model.screen, model.guide, model.analyzing, model.drawer, Tour.active) {
        if (model.guide || model.analyzing || model.drawer || Tour.active != null || Kids.on) return@LaunchedEffect
        delay(1200)
        if (model.screen == "home") Tour.autoNews(context, freshInstall)
        Tour.auto(context, model.screen)
    }
    LaunchedEffect(model.screen) {
        val running = Tour.active
        if (running != null && running.screen != model.screen) Tour.active = null
    }
    TourHost()
    QuietHost()

    val link = clip
    if (link != null && !model.guide && model.screen == "home" && link != model.url) {
        AlertDialog(
            onDismissRequest = { ClipState.handle(context, link) },
            title = { Text("Utiliser le lien copié ?") },
            text = { Text(link, maxLines = 3) },
            confirmButton = {
                TextButton(onClick = {
                    model.url = link
                    ClipState.handle(context, link)
                    if (model.ready && !model.analyzing && status.state != "running") analyze()
                }) { Text("Analyser") }
            },
            dismissButton = {
                TextButton(onClick = { ClipState.handle(context, link) }) { Text("Non") }
            }
        )
    }

    model.warnings?.let { list ->
        AlertDialog(
            onDismissRequest = {
                model.warnings = null
                model.pendingRequest = null
            },
            title = { Text("Attention") },
            text = { Column { list.forEach { Text(it) } } },
            confirmButton = {
                TextButton(onClick = {
                    val request = model.pendingRequest
                    model.warnings = null
                    model.pendingRequest = null
                    if (request != null) startJob(request)
                }) { Text("Continuer") }
            },
            dismissButton = {
                TextButton(onClick = {
                    model.warnings = null
                    model.pendingRequest = null
                }) { Text("Annuler") }
            }
        )
    }
}
