package com.padesco.downloader

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import org.json.JSONObject

private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key, "")

private fun fileSize(item: JSONObject): Long? =
    item.optLong("filesize", 0).takeIf { it > 0 } ?: item.optLong("filesize_approx", 0).takeIf { it > 0 }

object Engine {
    @Volatile
    var parts = true
        set(value) {
            field = true
        }

    private var cacheFolder: File? = null
    private val recent = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Media>>()
    private const val FRESH = 20L * 60L * 1000L

    private fun infoFile(url: String): File? =
        cacheFolder?.let { File(it, "info_" + Integer.toHexString(url.hashCode()) + ".json") }

    data class Prepared(val warnings: List<String>, val error: String?)

    @Volatile
    private var ready = false

    @Synchronized
    fun ensureInit(context: Context) {
        if (ready) return
        val app = context.applicationContext
        Trace.mark("Moteur : demarrage")
        YoutubeDL.getInstance().init(app)
        FFmpeg.getInstance().init(app)
        Aria2c.getInstance().init(app)
        Trace.mark("Moteur : pret")
        cacheFolder = app.cacheDir
        ready = true
    }

    fun updateDue(context: Context): Boolean {
        val last = context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getLong("engine_updated", 0L)
        return System.currentTimeMillis() - last > 12L * 3600L * 1000L
    }

    fun update(context: Context, nightly: Boolean) {
        ensureInit(context)
        val channel = if (nightly) YoutubeDL.UpdateChannel.NIGHTLY else YoutubeDL.UpdateChannel.STABLE
        YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, channel)
        context.getSharedPreferences("padesco", Context.MODE_PRIVATE)
            .edit().putLong("engine_updated", System.currentTimeMillis()).apply()
    }

    fun analyze(url: String): Media {
        Trace.reset(url.take(70))
        val scheme = url.substringBefore(":", "").lowercase()
        if (scheme != "http" && scheme != "https") throw IllegalArgumentException("Le lien n'est pas valide.")
        Trace.mark("Analyse : verification de l'adresse")
        if (!UrlGuard.isPublic(url)) throw IllegalArgumentException("Lien inaccessible ou non autorisé.")
        Trace.mark("Analyse : adresse verifiee")
        recent[url]?.let { (time, media) ->
            if (System.currentTimeMillis() - time < FRESH) return media
        }
        val id = if (url.contains("list=")) null else youtubeId(url)
        val found = if (id != null) {
            Trace.mark("Analyse : NewPipe")
            val quick = Tube.analyze(id)
            Trace.mark(if (quick != null) "Analyse : NewPipe ok" else "Analyse : NewPipe echec")
            quick ?: extract(url)
        } else {
            Trace.mark("Analyse : sonde directe")
            val probed = if (isPlatform(url)) null else Direct.probe(url)
            Trace.mark(if (probed != null) "Analyse : sonde ok" else "Analyse : sonde vide")
            probed ?: extract(url)
        }
        Trace.mark("Analyse : terminee")
        recent[url] = System.currentTimeMillis() to found
        return found
    }

    private fun isPlatform(url: String): Boolean {
        val host = android.net.Uri.parse(url).host?.lowercase() ?: return false
        return listOf("youtube.com", "youtu.be", "tiktok.com", "facebook.com", "fb.watch", "instagram.com", "twitter.com", "x.com", "dailymotion.com", "vimeo.com", "soundcloud.com")
            .any { host == it || host.endsWith(".$it") }
    }

    private fun extract(url: String): Media {
        val context = cacheFolder
        if (context == null) throw IllegalArgumentException("Le moteur n'est pas encore prêt, réessaie.")
        val request = YoutubeDLRequest(url)
        request.addOption("--dump-single-json")
        request.addOption("--flat-playlist")
        request.addOption("--no-warnings")
        request.addOption("--socket-timeout", "20")
        Trace.mark("Analyse : yt-dlp debut")
        val response = YoutubeDL.getInstance().execute(request)
        Trace.mark("Analyse : yt-dlp fin")
        val text = response.out.trim()
        val media = parse(JSONObject(text))
        if (media.type == "video") infoFile(url)?.writeText(text)
        return media
    }

    private fun parse(json: JSONObject): Media {
        val platform = json.text("extractor_key")
        val title = json.text("title").ifEmpty { "Sans titre" }
        val items = json.optJSONArray("entries")
        if (items != null) {
            val list = ArrayList<Entry>()
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val link = item.text("url").ifEmpty { item.text("webpage_url") }
                if (link.startsWith("http")) {
                    list.add(Entry(item.text("title").ifEmpty { "Sans titre" }, link))
                }
            }
            return Media(type = "playlist", title = title, platform = platform, entries = list)
        }
        val formats = ArrayList<JSONObject>()
        val array = json.optJSONArray("formats")
        if (array != null) {
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { formats.add(it) }
            }
        }
        val video = formats.filter { it.text("vcodec") != "none" && it.optInt("height", 0) > 0 }
        val audioOnly = formats.filter { it.text("vcodec") == "none" && it.text("acodec") != "none" }
        val bestAudio = audioOnly.maxByOrNull { it.optDouble("abr", 0.0) }
        val audioSize = bestAudio?.let { fileSize(it) } ?: 0L
        val heights = video.map { it.optInt("height", 0) }.distinct().sortedDescending()
        val rows = heights.map { height ->
            val matches = video.filter { it.optInt("height", 0) == height }
            val best = matches.maxWith(
                compareBy<JSONObject>({ it.optDouble("fps", 0.0) }, { it.optDouble("tbr", 0.0) })
            )
            var size = fileSize(best)
            if (size != null && best.text("acodec") == "none") size += audioSize
            QualityRow(
                height = height,
                fps = best.optDouble("fps", 0.0).takeIf { it > 0 },
                codec = best.text("vcodec").substringBefore('.').ifEmpty { null },
                bitrate = best.optDouble("tbr", 0.0).takeIf { it > 0 },
                size = size,
                width = best.optInt("width", 0)
            )
        }
        val playable = formats.filter {
            val protocol = it.text("protocol")
            (protocol == "https" || protocol == "http") && it.text("ext") == "mp4" &&
                it.text("vcodec") != "none" && it.text("acodec") != "none" && it.text("url").startsWith("http")
        }
        val preview = playable.filter { it.optInt("height", 0) <= 960 }.maxByOrNull { it.optInt("height", 0) }
            ?: playable.minByOrNull { it.optInt("height", 0) }
        val headers = HashMap<String, String>()
        preview?.optJSONObject("http_headers")?.let { source ->
            source.keys().forEach { key -> headers[key] = source.optString(key) }
        }
        preview?.text("cookies")?.takeIf { it.isNotEmpty() }?.let { raw ->
            val skipped = listOf("domain", "path", "expires", "secure", "httponly", "max-age", "samesite")
            headers["Cookie"] = raw.split(";").map { it.trim() }
                .filter { it.contains('=') && it.substringBefore('=').lowercase() !in skipped }
                .joinToString("; ")
        }
        return Media(
            type = "video",
            title = title,
            platform = platform,
            thumbnail = json.text("thumbnail").ifEmpty { null },
            duration = json.optDouble("duration", 0.0).takeIf { it > 0 },
            qualities = heights,
            rows = rows,
            hasAudio = formats.any { it.text("acodec") != "none" },
            audioCodec = bestAudio?.text("acodec")?.ifEmpty { null },
            audioBitrate = bestAudio?.optDouble("abr", 0.0)?.takeIf { it > 0 },
            audioSize = audioSize.takeIf { it > 0 },
            preview = preview?.text("url"),
            previewHeaders = headers
        )
    }

    fun prepare(request: JobRequest): Prepared {
        val media = request.media
        val choice = request.choice
        val free = StatFs(Environment.getExternalStorageDirectory().path).availableBytes
        val warnings = ArrayList<String>()
        if (media.type == "playlist") {
            val count = request.urls?.size ?: 0
            if (free < 1024L * 1024 * 1024) return Prepared(emptyList(), "Espace de stockage insuffisant.")
            if (count > 10) warnings.add("$count éléments : le téléchargement peut être long et occuper beaucoup d'espace.")
            if (choice.kind == "video" && (choice.quality == null || choice.quality > 1080)) {
                warnings.add("Au-dessus de 1080p, certains lecteurs peuvent avoir du mal.")
            }
            return Prepared(warnings, null)
        }
        var size = 0L
        var height = 0
        when {
            media.type == "file" -> size = media.size ?: 0L
            choice.kind == "video" -> {
                val row = media.rows.firstOrNull { it.height == choice.quality } ?: media.rows.firstOrNull()
                size = row?.size ?: 0L
                height = choice.quality ?: media.qualities.firstOrNull() ?: 0
            }
            choice.kind == "audio" -> {
                size = media.audioSize ?: 0L
                if (choice.format == "wav" || choice.format == "flac") {
                    size = maxOf(size, ((media.duration ?: 0.0) * 192000).toLong())
                }
            }
        }
        if (size * 2.2 > free) return Prepared(emptyList(), "Espace de stockage insuffisant.")
        if (size > 500L * 1024 * 1024) warnings.add("Fichier volumineux : environ ${size / 1048576} Mo.")
        if (choice.kind == "video" && height > 1080) warnings.add("Au-dessus de 1080p, certains lecteurs peuvent avoir du mal.")
        if (choice.kind == "video" && choice.format == "avi") warnings.add("La conversion en AVI peut être longue et réduire la qualité.")
        return Prepared(warnings, null)
    }

    private fun configure(request: YoutubeDLRequest, choice: Choice, folder: File) {
        request.addOption("--no-playlist")
        request.addOption("--windows-filenames")
        request.addOption("--no-warnings")
        request.addOption("--newline")
        request.addOption("--socket-timeout", "20")
        request.addOption("--embed-metadata")
        if (choice.kind == "video") {
            val limit = choice.quality?.let { "[height<=$it]" } ?: ""
            request.addOption("-f", "bv*$limit+ba/b$limit")
            request.addOption("-o", File(folder, "%(title).80B [%(id)s] %(height)sp.%(ext)s").absolutePath)
            if (choice.format == "mp4") request.addOption("-S", "res,vcodec:h264,acodec:m4a")
            if (choice.format == "mp4" || choice.format == "mkv") {
                request.addOption("--merge-output-format", choice.format)
                request.addOption("--remux-video", choice.format)
            }
            if (choice.format == "avi") request.addOption("--recode-video", "avi")
        } else {
            val preferred = when (choice.format) {
                "m4a" -> "bestaudio[ext=m4a]/"
                "opus" -> "bestaudio[acodec=opus]/"
                else -> ""
            }
            request.addOption("-f", "${preferred}bestaudio/best")
            val suffix = if (choice.format == "mp3") " ${choice.bitrate}k" else ""
            request.addOption("-o", File(folder, "%(title).80B [%(id)s]$suffix.%(ext)s").absolutePath)
            if (choice.format != "original") {
                request.addOption("-x")
                request.addOption("--audio-format", choice.format)
                if (choice.format == "mp3") request.addOption("--audio-quality", "${choice.bitrate}K")
            }
        }
    }

    fun prefetch(url: String, choice: Choice, folder: File, shouldStop: () -> Boolean, onProgress: (Float) -> Unit) {
        folder.mkdirs()
        val request = YoutubeDLRequest(url)
        configure(request, choice, folder)
        request.addOption("--dump-single-json")
        Trace.mark("Parties : yt-dlp extraction debut")
        val text = YoutubeDL.getInstance().execute(request).out.trim()
        Trace.mark("Parties : yt-dlp extraction fin")
        val json = JSONObject(text)
        val target = json.text("_filename").ifEmpty { json.text("filename") }
        if (target.isEmpty()) return
        val requested = json.optJSONArray("requested_formats")
        val formats = if (requested != null) (0 until requested.length()).map { requested.getJSONObject(it) } else listOf(json)
        if (formats.any { it.text("protocol") !in listOf("http", "https") || it.text("url").isEmpty() }) return
        File(folder, "info.pdljson").writeText(text)
        formats.forEach { format ->
            val file = if (requested == null) {
                File(target)
            } else {
                File(target.substringBeforeLast('.') + ".f" + format.text("format_id") + "." + format.text("ext"))
            }
            val headers = HashMap<String, String>()
            format.optJSONObject("http_headers")?.let { source ->
                source.keys().forEach { key -> headers[key] = source.optString(key) }
            }
            Trace.mark("Parties : fichier " + format.text("ext") + " debut")
            val part = Direct.download(format.text("url"), folder, file.name, shouldStop, headers, onProgress)
            Trace.mark("Parties : fichier " + format.text("ext") + " fin")
            if (!part.renameTo(file)) throw java.io.IOException("fichier illisible")
        }
    }

    fun downloadItem(url: String, choice: Choice, folder: File, processId: String, onProgress: (Float, String) -> Unit): File {
        folder.mkdirs()
        val ready = File(folder, "info.pdljson").takeIf { it.exists() }
        val saved = ready ?: infoFile(url)?.takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() < FRESH }
        try {
            run(url, saved, parts && ready != null, choice, folder, processId, onProgress)
        } catch (e: Exception) {
            if (e.javaClass.simpleName == "CanceledException" || (saved == null && !parts)) throw e
            saved?.delete()
            folder.listFiles()?.forEach { it.delete() }
            Meter.reset()
            run(url, null, false, choice, folder, processId, onProgress)
        }
        val done = folder.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".aria2") && !it.name.endsWith(".pdljson") && !it.name.contains(".temp.") }
            ?.maxByOrNull { it.length() }
        return done ?: throw IllegalStateException("fichier final introuvable")
    }

    private fun run(url: String, saved: File?, split: Boolean, choice: Choice, folder: File, processId: String, onProgress: (Float, String) -> Unit) {
        val request = if (saved != null) {
            YoutubeDLRequest(emptyList<String>()).apply { addOption("--load-info-json", saved.absolutePath) }
        } else {
            YoutubeDLRequest(url)
        }
        configure(request, choice, folder)
        if (split) {
            request.addOption("--concurrent-fragments", "4")
            request.addOption("--progress")
            request.addOption("--downloader", "libaria2c.so")
            request.addOption("--external-downloader-args", "aria2c:\"-x 8 -s 8 -k 1M --summary-interval=1\"")
        }
        Trace.mark("yt-dlp telechargement debut (sans fiche : " + (saved == null) + ", aria2 : " + split + ")")
        YoutubeDL.getInstance().execute(
            request = request,
            processId = processId,
            callback = { progress, _, line ->
                Meter.read(line, progress)
                val processing = line.startsWith("[Merger]") || line.startsWith("[ExtractAudio]") ||
                    line.startsWith("[VideoRemuxer]") || line.startsWith("[VideoConvertor]") ||
                    line.startsWith("[Metadata]")
                onProgress(progress, if (processing) "Traitement du fichier..." else "")
            }
        )
        Trace.mark("yt-dlp telechargement fin")
    }
}
