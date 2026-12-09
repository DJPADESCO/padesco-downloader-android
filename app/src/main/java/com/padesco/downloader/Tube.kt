package com.padesco.downloader

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

private object Web : Downloader() {
    private const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    override fun execute(request: Request): Response {
        val connection = URL(request.url()).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.requestMethod = request.httpMethod()
        connection.setRequestProperty("User-Agent", AGENT)
        request.headers().forEach { (name, values) ->
            connection.setRequestProperty(name, values.joinToString("; "))
        }
        request.dataToSend()?.let { data ->
            connection.doOutput = true
            connection.outputStream.use { it.write(data) }
        }
        val code = connection.responseCode
        val stream = if (code >= 400) connection.errorStream else connection.inputStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        val headers = HashMap<String, List<String>>()
        connection.headerFields.forEach { (name, values) ->
            if (name != null) headers[name.lowercase()] = values
        }
        return Response(code, connection.responseMessage ?: "", headers, body, connection.url.toString())
    }
}

class ShortSource(val video: String, val audio: String? = null)

object Tube {
    @Volatile
    private var ready = false

    @Volatile
    var lastError = ""

    fun prepare() = init()

    @Synchronized
    private fun init() {
        if (ready) return
        NewPipe.init(Web)
        ready = true
    }

    fun title(url: String): String? = try {
        val address = "https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(url, "UTF-8")
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 4000
        connection.readTimeout = 4000
        JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getString("title")
    } catch (e: Exception) {
        null
    }

    fun search(source: String, query: String, maxSeconds: Long = 0L): List<Hit> {
        init()
        val service = when (source) {
            "SoundCloud" -> ServiceList.SoundCloud
            "Bandcamp" -> ServiceList.Bandcamp
            else -> ServiceList.YouTube
        }
        val sound = source != "YouTube"
        val extractor = service.getSearchExtractor(query)
        extractor.fetchPage()
        return extractor.initialPage.items.filterIsInstance<StreamInfoItem>().filter { maxSeconds <= 0L || it.duration in 1..maxSeconds }.map { item ->
            val address = item.url
            val id = if (sound) null else youtubeId(address)
            Hit(
                item.name,
                address,
                listOfNotNull(
                    source,
                    item.duration.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) },
                    item.uploaderName?.ifEmpty { null }
                ).joinToString(" · "),
                item.thumbnails.maxByOrNull { it.height }?.url,
                if (id != null) "https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0" else address,
                sound,
                source,
                item.viewCount,
                frAgo(item.textualUploadDate)
            )
        }
    }

    fun stream(url: String, audio: Boolean, maxHeight: Int = 720): String? {
        var failure = ""
        repeat(2) {
            try {
                init()
                val info = StreamInfo.getInfo(url)
                val found = if (audio) {
                    info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                        .maxByOrNull { it.averageBitrate }?.content
                } else {
                    val progressive = info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                    progressive.filter { it.height <= maxHeight }.maxByOrNull { it.height }?.content
                        ?: info.hlsUrl?.takeIf { it.isNotEmpty() }
                        ?: progressive.minByOrNull { it.height }?.content
                }
                if (found != null) return found
                failure = "aucun flux lisible"
            } catch (e: Exception) {
                failure = e.javaClass.simpleName + " " + (e.message ?: "").take(60)
            } catch (e: LinkageError) {
                failure = e.javaClass.simpleName
            }
        }
        lastError = failure
        return null
    }

    fun pair(url: String, maxHeight: Int): ShortSource? = try {
        init()
        val info = StreamInfo.getInfo(url)
        val progressive = info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val video = progressive.filter { it.height <= maxHeight }.maxByOrNull { it.height }?.content
            ?: info.hlsUrl?.takeIf { it.isNotEmpty() }
            ?: progressive.minByOrNull { it.height }?.content
        val audio = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.maxByOrNull { it.averageBitrate }?.content
        video?.let { ShortSource(it, audio) }
    } catch (e: Exception) {
        null
    } catch (e: LinkageError) {
        null
    }

    fun pick(url: String, strategy: Int, maxHeight: Int): ShortSource? = try {
        init()
        val info = StreamInfo.getInfo(url)
        when (strategy) {
            0 -> {
                val progressive = info.videoStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                (progressive.filter { it.height <= maxHeight }.maxByOrNull { it.height } ?: progressive.minByOrNull { it.height })
                    ?.content?.let { ShortSource(it) }
            }
            1 -> info.hlsUrl?.takeIf { it.isNotEmpty() }?.let { ShortSource(it) }
            2 -> {
                val only = info.videoOnlyStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                val video = (only.filter { it.height <= maxHeight }.maxByOrNull { it.height } ?: only.minByOrNull { it.height })?.content
                val audio = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.maxByOrNull { it.averageBitrate }?.content
                if (video != null && audio != null) ShortSource(video, audio) else null
            }
            else -> null
        }
    } catch (e: Exception) {
        null
    } catch (e: LinkageError) {
        null
    }

    fun related(url: String): List<Hit> = try {
        init()
        StreamInfo.getInfo(url).relatedItems.filterIsInstance<StreamInfoItem>().map { item ->
            Hit(
                item.name,
                item.url,
                listOfNotNull(
                    "YouTube",
                    item.duration.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) },
                    item.uploaderName?.ifEmpty { null }
                ).joinToString(" · "),
                item.thumbnails.maxByOrNull { it.height }?.url,
                item.url,
                false,
                "YouTube",
                item.viewCount,
                frAgo(item.textualUploadDate)
            )
        }
    } catch (e: Exception) {
        emptyList()
    } catch (e: LinkageError) {
        emptyList()
    }

    fun analyze(id: String): Media? = try {
        init()
        val info = StreamInfo.getInfo("https://www.youtube.com/watch?v=$id")
        val seconds = info.duration
        val audios = info.audioStreams
        val bestAudio = audios.maxByOrNull { it.averageBitrate }
        val audioRate = bestAudio?.averageBitrate?.takeIf { it > 0 } ?: 128
        val audioSize = audioRate * 125L * seconds
        val videos = info.videoOnlyStreams + info.videoStreams
        val rows = videos.filter { it.height > 0 }
            .groupBy { it.height }
            .toSortedMap(reverseOrder())
            .map { (height, list) ->
                val best = list.maxByOrNull { it.bitrate }
                val bits = best?.bitrate?.takeIf { it > 0 }
                QualityRow(
                    height = height,
                    fps = best?.fps?.takeIf { it > 0 }?.toDouble(),
                    codec = best?.codec?.substringBefore('.')?.ifEmpty { null },
                    bitrate = bits?.let { it / 1000.0 },
                    size = bits?.let { it / 8L * seconds + audioSize },
                    width = best?.width ?: 0
                )
            }
        val preview = info.videoStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .maxByOrNull { it.height }
        if (rows.isEmpty()) {
            null
        } else {
            Media(
                type = "video",
                title = info.name,
                platform = "Youtube",
                thumbnail = info.thumbnails.maxByOrNull { it.height }?.url,
                duration = seconds.toDouble().takeIf { it > 0 },
                qualities = rows.map { it.height },
                rows = rows,
                hasAudio = audios.isNotEmpty() || info.videoStreams.isNotEmpty(),
                audioCodec = bestAudio?.codec,
                audioBitrate = audioRate.toDouble(),
                audioSize = audioSize.takeIf { it > 0 },
                preview = preview?.content
            )
        }
    } catch (e: Exception) {
        null
    } catch (e: LinkageError) {
        null
    }
}
