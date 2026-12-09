package com.padesco.downloader

import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

class ShortsBatch(val hits: List<Hit>, val failures: Map<String, String>, val active: Int)

object ShortsSources {
    private const val MAX_SECONDS = 180L

    private val queries = listOf(
        "humour africain", "football", "danse afrobeats", "astuce", "comédie", "cuisine rapide",
        "sport", "voyage", "animaux", "musique", "bricolage", "mode", "football africain", "défi"
    )

    private val names = listOf("YouTube", "Dailymotion", "PeerTube")

    @Volatile
    var boost: List<String> = emptyList()

    @Volatile
    var weak: Set<String> = emptySet()
    private var order = queries.shuffled()
    private val rounds = HashMap<String, Int>()
    private val pages = HashMap<String, Pair<SearchExtractor, Page?>>()

    @Synchronized
    fun reset() {
        order = queries.shuffled()
        rounds.clear()
        pages.clear()
    }

    @Synchronized
    private fun next(source: String): List<Pair<String, Int>> {
        val round = rounds[source] ?: 0
        rounds[source] = round + 1
        val extra = boost
        return (0 until 2).map { step ->
            val k = round * 2 + step
            if (extra.isNotEmpty() && ShortsRank.profileIndex(k)) {
                val slot = ShortsRank.profileSlot(k)
                extra[slot % extra.size] to slot / extra.size
            } else if (extra.isNotEmpty()) {
                val slot = ShortsRank.discoverySlot(k)
                order[slot % order.size] to slot / order.size
            } else {
                order[k % order.size] to k / order.size
            }
        }
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private inline fun <T> gather(source: String, body: (String, Int) -> List<T>): List<T> {
        val out = ArrayList<T>()
        var failure: Exception? = null
        next(source).forEach { (query, page) ->
            try {
                out.addAll(body(query, page))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
            }
        }
        val last = failure
        if (out.isEmpty() && last != null) throw last
        return out
    }

    suspend fun fetch(): ShortsBatch = coroutineScope {
        val failures = ConcurrentHashMap<String, String>()
        val active = names.filter { !Sources.disabled(it) }
        val lists = active.map { name ->
            async(Dispatchers.IO) {
                try {
                    when (name) {
                        "YouTube" -> youtube()
                        "Dailymotion" -> dailymotion()
                        else -> peertube()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures[name] = Sources.sentence(name, e).ifEmpty { "$name ne répond pas correctement." }
                    emptyList<Hit>()
                } catch (e: LinkageError) {
                    failures[name] = "$name est indisponible sur cet appareil."
                    emptyList<Hit>()
                }
            }
        }.awaitAll()
        val ranked = active.zip(lists).sortedBy { if (it.first in weak) 1 else 0 }.map { it.second.shuffled() }
        ShortsBatch(interleave(ranked), failures, active.size)
    }

    private fun interleave(lists: List<List<Hit>>): List<Hit> {
        val out = ArrayList<Hit>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (index in 0 until longest) lists.forEach { if (index < it.size) out.add(it[index]) }
        return out
    }

    private fun youtubeItems(query: String, page: Int): List<StreamInfoItem> {
        val saved = synchronized(this) { pages[query] }
        val items = if (page == 0 || saved == null) {
            val extractor = ServiceList.YouTube.getSearchExtractor(query)
            extractor.fetchPage()
            val first = extractor.initialPage
            synchronized(this) { pages[query] = extractor to first.nextPage }
            first.items
        } else {
            val extractor = saved.first
            val token = saved.second ?: return emptyList()
            val more = extractor.getPage(token)
            synchronized(this) { pages[query] = extractor to more.nextPage }
            more.items
        }
        return items.filterIsInstance<StreamInfoItem>()
    }

    private fun vertical(url: String): Boolean {
        val info = StreamInfo.getInfo(url)
        if (info.isShortFormContent) return true
        return (info.videoStreams + info.videoOnlyStreams).any { it.width > 0 && it.height > it.width }
    }

    private suspend fun youtube(): List<Hit> = coroutineScope {
        Tube.prepare()
        val items = gather("YouTube") { query, page -> youtubeItems(query + " #shorts", page) }.distinctBy { it.url }
        val flagged = items.filter { it.isShortFormContent && it.duration <= MAX_SECONDS }
        val doubtful = items.filter { !it.isShortFormContent && it.duration in 1..90L }.take(4)
        val checked = doubtful.map { item ->
            async(Dispatchers.IO) {
                try {
                    if (vertical(item.url)) item else null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                } catch (e: LinkageError) {
                    null
                }
            }
        }.awaitAll().filterNotNull()
        ShortsStats.add("YouTube", "found", items.size)
        ShortsStats.add("YouTube", "shorts", flagged.size + checked.size)
        (flagged + checked).map { item ->
            val address = youtubeId(item.url)?.let { "https://www.youtube.com/watch?v=$it" } ?: item.url
            Hit(
                item.name,
                address,
                Finder.note("YouTube", item.duration, item.uploaderName),
                item.thumbnails.maxByOrNull { it.height }?.url,
                address,
                false,
                "YouTube",
                item.viewCount,
                frAgo(item.textualUploadDate)
            )
        }
    }

    private fun dailymotion(): List<Hit> = gather("Dailymotion") { query, page ->
        val fields = "id,title,url,thumbnail_480_url,duration,owner.screenname,views_total,created_time,aspect_ratio"
        val list = JSONObject(
            Sources.get("https://api.dailymotion.com/videos?search=${encode(query)}&fields=$fields&limit=30&page=${page + 1}", "Dailymotion", 10000, 20000)
        ).getJSONArray("list")
        val out = ArrayList<Hit>()
        for (index in 0 until list.length()) {
            val item = list.getJSONObject(index)
            val ratio = item.optDouble("aspect_ratio", 0.0)
            val seconds = item.optLong("duration")
            if (ratio <= 0.0 || ratio >= 1.0 || seconds <= 0L || seconds > MAX_SECONDS) continue
            out.add(
                Hit(
                    item.optString("title"),
                    item.getString("url"),
                    Finder.note("Dailymotion", seconds, item.optString("owner.screenname")),
                    item.optString("thumbnail_480_url").ifEmpty { null },
                    "https://www.dailymotion.com/embed/video/" + item.getString("id"),
                    false,
                    "Dailymotion",
                    item.optLong("views_total", -1),
                    item.optLong("created_time").takeIf { it > 0 }?.let { agoSince(it) } ?: ""
                )
            )
        }
        ShortsStats.add("Dailymotion", "found", list.length())
        ShortsStats.add("Dailymotion", "shorts", out.size)
        out
    }

    private fun peertubeRatio(item: JSONObject): Double = try {
        val host = URL(item.getString("url")).host
        JSONObject(Sources.get("https://$host/api/v1/videos/" + item.getString("uuid"), "PeerTube", 5000, 6000)).optDouble("aspectRatio", 0.0)
    } catch (e: Exception) {
        0.0
    }

    private fun peertube(): List<Hit> {
        var checks = 0
        return gather("PeerTube") { query, page ->
            val data = JSONObject(
                Sources.get("https://sepiasearch.org/api/v1/search/videos?search=${encode(query)}&count=30&start=${page * 30}&nsfw=false&durationMax=$MAX_SECONDS", "PeerTube", 10000, 20000)
            ).getJSONArray("data")
            val out = ArrayList<Hit>()
            for (index in 0 until data.length()) {
                val item = data.getJSONObject(index)
                val seconds = item.optLong("duration")
                if (seconds <= 0L || seconds > MAX_SECONDS) continue
                var ratio = item.optDouble("aspectRatio", 0.0)
                if (ratio <= 0.0 && checks < 4) {
                    checks += 1
                    ratio = peertubeRatio(item)
                }
                if (ratio <= 0.0 || ratio >= 1.0) continue
                val address = item.getString("url")
                out.add(
                    Hit(
                        item.optString("name"),
                        address,
                        Finder.note("PeerTube", seconds, item.optJSONObject("account")?.optString("displayName")),
                        item.optString("thumbnailUrl").ifEmpty { null },
                        item.optString("embedUrl").ifEmpty { address },
                        false,
                        "PeerTube",
                        item.optLong("views", -1),
                        agoIso(item.optString("publishedAt"))
                    )
                )
            }
            ShortsStats.add("PeerTube", "found", data.length())
            ShortsStats.add("PeerTube", "shorts", out.size)
            out
        }
    }
}
