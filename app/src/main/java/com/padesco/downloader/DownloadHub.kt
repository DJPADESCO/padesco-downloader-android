package com.padesco.downloader

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DlItem(
    val id: Long,
    val request: JobRequest,
    val state: String,
    val percent: Float = 0f,
    val label: String = "",
    val received: Long = 0L,
    val total: Long = 0L,
    val speed: Long = 0L,
    val quiet: Int = 0,
    val parts: List<Float> = emptyList(),
    val result: String = ""
)

fun DlItem.status(): DownloadStatus = DownloadStatus(state, percent, label, received, total, speed, quiet, parts)

object DownloadHub {
    val items = MutableStateFlow<List<DlItem>>(emptyList())
    val limit = MutableStateFlow(3)
    val fast = MutableStateFlow(false)

    private class Run {
        val meter = JobMeter()

        @Volatile
        var stop = false

        @Volatile
        var label = "Démarrage..."
        var lastReceived = 0L
        var lastPercent = 0f
        var speed = 0L
        var quiet = 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val runs = ConcurrentHashMap<Long, Run>()
    private val counter = AtomicLong(0)
    private val lock = Any()
    private lateinit var app: Context
    private var ready = false
    private var ticker: Job? = null

    @Volatile
    private var last = DownloadStatus()

    fun init(context: Context) {
        synchronized(lock) {
            if (ready) return
            app = context.applicationContext
            val prefs = app.getSharedPreferences("padesco", Context.MODE_PRIVATE)
            limit.value = prefs.getInt("maxparallel", 3).coerceIn(1, 6)
            fast.value = prefs.getBoolean("fastdl", false)
            Direct.connections = if (fast.value) 10 else 6
            items.value = JobStore.loadQueue(app).map { DlItem(counter.incrementAndGet(), it, "stopped") }
            ready = true
        }
    }

    fun submit(context: Context, request: JobRequest, startService: Boolean = true) {
        init(context)
        synchronized(lock) {
            val same = items.value.firstOrNull {
                it.request.url == request.url && it.request.choice == request.choice && it.state != "done"
            }
            if (same == null) {
                items.update { it + DlItem(counter.incrementAndGet(), request, "queued") }
            } else if (same.state == "stopped" || same.state == "error") {
                requeue(same.id)
            }
            persist()
            syncFlow()
            pump()
        }
        if (startService) ensureService()
        ensureTicker()
    }

    fun resume(context: Context, id: Long) {
        init(context)
        synchronized(lock) {
            requeue(id)
            persist()
            syncFlow()
            pump()
        }
        ensureService()
        ensureTicker()
    }

    private fun requeue(id: Long) {
        items.update { list ->
            list.map {
                if (it.id == id && (it.state == "stopped" || it.state == "error")) it.copy(state = "queued", label = "", result = "", speed = 0L, quiet = 0) else it
            }
        }
    }

    fun stop(id: Long) {
        synchronized(lock) {
            val item = items.value.firstOrNull { it.id == id } ?: return
            if (item.state == "queued") {
                items.update { list -> list.map { if (it.id == id) it.copy(state = "stopped", label = "") else it } }
                persist()
                syncFlow()
            } else if (item.state == "running") {
                runs[id]?.let {
                    it.stop = true
                    it.meter.cancelProcess()
                }
            }
        }
    }

    fun stopAll() {
        synchronized(lock) {
            items.value.forEach { item ->
                if (item.state == "queued") {
                    items.update { list -> list.map { if (it.id == item.id) it.copy(state = "stopped", label = "") else it } }
                } else if (item.state == "running") {
                    runs[item.id]?.let {
                        it.stop = true
                        it.meter.cancelProcess()
                    }
                }
            }
            persist()
            syncFlow()
        }
    }

    fun remove(id: Long) {
        synchronized(lock) {
            items.update { list -> list.filter { !(it.id == id && it.state != "running" && it.state != "queued") } }
            persist()
            syncFlow()
        }
    }

    fun clear(states: Set<String>) {
        synchronized(lock) {
            items.update { list -> list.filter { it.state !in states } }
            persist()
            syncFlow()
        }
    }

    fun setLimit(context: Context, value: Int) {
        init(context)
        limit.value = value.coerceIn(1, 6)
        app.getSharedPreferences("padesco", Context.MODE_PRIVATE).edit().putInt("maxparallel", limit.value).apply()
        pump()
    }

    fun setFast(context: Context, value: Boolean) {
        init(context)
        fast.value = value
        Direct.connections = if (value) 10 else 6
        app.getSharedPreferences("padesco", Context.MODE_PRIVATE).edit().putBoolean("fastdl", value).apply()
    }

    private fun persist() {
        JobStore.saveQueue(app, items.value.filter { it.state == "queued" || it.state == "running" || it.state == "stopped" }.map { it.request })
    }

    private fun active(list: List<DlItem>): Boolean = list.any { it.state == "running" || it.state == "queued" }

    private fun pump() {
        synchronized(lock) {
            val snapshot = items.value
            var running = snapshot.count { it.state == "running" }
            for (item in snapshot) {
                if (running >= limit.value) break
                if (item.state == "queued") {
                    start(item)
                    running += 1
                }
            }
        }
    }

    private fun start(item: DlItem) {
        if (runs.isEmpty()) {
            Voice.enabled = app.getSharedPreferences("padesco", Context.MODE_PRIVATE).getBoolean("voice", true)
            Voice.say(app, "debut")
        }
        DownloadState.title = item.request.media.title
        val run = Run()
        runs[item.id] = run
        items.update { list ->
            list.map { if (it.id == item.id) it.copy(state = "running", label = "Démarrage...", percent = 0f, received = 0L, total = 0L, speed = 0L, quiet = 0) else it }
        }
        syncFlow()
        scope.launch { work(item, run) }
    }

    private fun work(item: DlItem, run: Run) {
        Meter.bind(run.meter)
        JobStore.begin(app, item.request)
        var outcome = "error"
        var message: String
        try {
            message = Worker.perform(app, item.request, { run.stop }, { percent, label ->
                run.label = label
                if (percent > 0f && run.meter.total == 0L) run.meter.percent = percent
            })
            outcome = "done"
        } catch (e: CancellationException) {
            outcome = "stopped"
            message = "Téléchargement arrêté."
        } catch (e: Exception) {
            message = Errors.explain(app, e)
        } finally {
            Meter.unbind()
        }
        finish(item, outcome, message)
    }

    private fun finish(item: DlItem, outcome: String, message: String) {
        var remaining: Boolean
        synchronized(lock) {
            runs.remove(item.id)
            val before = items.value.firstOrNull { it.id == item.id }
            val percent = if (outcome == "done") 100f else before?.percent ?: 0f
            items.update { list ->
                list.map {
                    if (it.id == item.id) it.copy(state = outcome, percent = percent, label = "", speed = 0L, quiet = 0, result = message) else it
                }
            }
            last = DownloadStatus(outcome, percent, message)
            persist()
            remaining = active(items.value)
            syncFlow()
        }
        if (!remaining) JobStore.end(app, outcome == "error")
        if (outcome != "stopped") notifyResult(item, outcome == "done", message)
        if (!remaining && outcome != "stopped") Voice.say(app, if (outcome == "done") "fin" else "echec")
        pump()
    }

    private fun syncFlow() {
        val list = items.value
        DownloadState.queue.value = list.filter { it.state == "queued" }.map { it.request }
        val running = list.filter { it.state == "running" }
        DownloadState.flow.value = when {
            running.isNotEmpty() -> {
                val first = running.first()
                DownloadStatus("running", first.percent, first.label.ifEmpty { "Démarrage..." }, first.received, first.total, first.speed, first.quiet, first.parts)
            }
            list.any { it.state == "queued" } -> DownloadStatus("running", 0f, "En attente")
            list.isEmpty() -> DownloadStatus()
            else -> last
        }
    }

    private fun ensureService() {
        try {
            ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
        } catch (e: Exception) {
        }
    }

    private fun ensureTicker() {
        synchronized(lock) {
            if (ticker?.isActive != true) ticker = scope.launch { tickLoop() }
        }
    }

    private suspend fun tickLoop() {
        while (true) {
            delay(1000)
            tickOnce()
            var finished = false
            synchronized(lock) {
                if (!active(items.value)) {
                    ticker = null
                    finished = true
                }
            }
            if (finished) return
        }
    }

    private fun tickOnce() {
        val fresh = HashMap<Long, DlItem>()
        items.value.forEach { item ->
            if (item.state != "running") return@forEach
            val run = runs[item.id] ?: return@forEach
            val meter = run.meter
            val received = meter.received
            val percent = meter.percent
            val moved = received != run.lastReceived || percent != run.lastPercent
            run.speed = if (received > run.lastReceived) received - run.lastReceived else if (moved) run.speed else 0L
            run.quiet = if (moved || !run.label.startsWith("Téléchargement")) 0 else run.quiet + 1
            run.lastReceived = received
            run.lastPercent = percent
            val shown = if (run.label == "Démarrage..." && (percent > 0f || received > 0L)) "Téléchargement" else run.label
            fresh[item.id] = item.copy(percent = percent, label = shown, received = received, total = meter.total, speed = run.speed, quiet = run.quiet, parts = meter.parts)
        }
        if (fresh.isEmpty()) return
        items.update { list -> list.map { current -> if (current.state == "running") fresh[current.id] ?: current else current } }
        syncFlow()
    }

    private fun notifyResult(item: DlItem, success: Boolean, message: String) {
        DownloadService.ensureChannels(app)
        val text = if (success) item.request.media.title else item.request.media.title + " : " + message + " Appuie pour reprendre."
        val built = NotificationCompat.Builder(app, DownloadService.CHANNEL_DONE)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (success) "Téléchargement terminé" else "Échec du téléchargement")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(DownloadService.openIntent(app, if (success) "library" else "download"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .build()
        app.getSystemService(NotificationManager::class.java).notify((System.currentTimeMillis() % 100000).toInt() + 10 + item.id.toInt(), built)
    }
}
