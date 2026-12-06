package com.padesco.downloader

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

object Extra {
    @Volatile
    var jamendoId = ""

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun open(address: String, read: Int = 15000): HttpURLConnection {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = read
        connection.setRequestProperty("User-Agent", "PDL/${BuildConfig.VERSION_NAME} (Padesco Digital Studio)")
        return connection
    }

    private fun parallel(count: Int, work: (Int) -> List<Hit>): List<Hit> {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val futures = (0 until count).map { index ->
                pool.submit(Callable<List<Hit>> {
                    try {
                        work(index)
                    } catch (e: Exception) {
                        emptyList()
                    }
                })
            }
            return futures.flatMap {
                try {
                    it.get(25, TimeUnit.SECONDS)
                } catch (e: Exception) {
                    emptyList()
                }
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private fun seconds(text: String): Long {
        val parts = text.trim().split(":").map { it.toLongOrNull() ?: return 0L }
        return parts.fold(0L) { total, part -> total * 60 + part }
    }

    // Dates RSS (RFC 822) et Atom (ISO 8601).
    private fun anyDate(text: String): String {
        val clean = text.trim()
        if (clean.isEmpty()) return ""
        try {
            val parsed = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH).parse(clean)
            if (parsed != null) return agoSince(parsed.time / 1000)
        } catch (e: Exception) {
        }
        try {
            return agoSince(java.time.OffsetDateTime.parse(clean).toEpochSecond())
        } catch (e: Exception) {
        }
        return ""
    }

    // Lit un flux RSS (item / enclosure) ou Atom (entry / link rel="enclosure").
    private fun episodes(feed: String, show: String, art: String?, wanted: Int): List<Hit> {
        val connection = open(feed.replace("http://", "https://"), 10000)
        val found = ArrayList<Hit>()
        try {
            if (connection.responseCode != 200) return emptyList()
            val parser = android.util.Xml.newPullParser()
            parser.setInput(connection.inputStream, null)
            var inItem = false
            var itemDepth = 0
            var title = ""
            var enclosure = ""
            var kind = ""
            var length = ""
            var date = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && found.size < wanted) {
                if (event == XmlPullParser.START_TAG) {
                    val name = parser.name
                    if (!inItem) {
                        if (name == "item" || name == "entry") {
                            inItem = true
                            itemDepth = parser.depth
                            title = ""
                            enclosure = ""
                            kind = ""
                            length = ""
                            date = ""
                        }
                    } else if (parser.depth == itemDepth + 1) {
                        when (name) {
                            "title" -> title = parser.nextText()
                            "enclosure" -> {
                                enclosure = parser.getAttributeValue(null, "url") ?: ""
                                kind = parser.getAttributeValue(null, "type") ?: ""
                            }
                            "link" -> if (parser.getAttributeValue(null, "rel") == "enclosure") {
                                enclosure = parser.getAttributeValue(null, "href") ?: ""
                                kind = parser.getAttributeValue(null, "type") ?: ""
                            }
                            "pubDate", "published", "dc:date" -> date = parser.nextText()
                            "updated" -> {
                                val value = parser.nextText()
                                if (date.isEmpty()) date = value
                            }
                            "itunes:duration", "duration" -> length = parser.nextText()
                        }
                    }
                } else if (event == XmlPullParser.END_TAG && inItem && parser.depth == itemDepth && (parser.name == "item" || parser.name == "entry")) {
                    inItem = false
                    val playable = enclosure.startsWith("http") && (kind.isEmpty() || kind.startsWith("audio") || kind.startsWith("video"))
                    if (playable) {
                        val address = enclosure.replace("http://", "https://")
                        val total = seconds(length)
                        found.add(
                            Hit(
                                title.trim().ifEmpty { show },
                                address,
                                listOfNotNull("Podcast", show, total.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) }).joinToString(" · "),
                                art,
                                address,
                                !kind.startsWith("video"),
                                "Podcasts",
                                -1,
                                anyDate(date)
                            )
                        )
                    }
                }
                event = parser.next()
            }
        } catch (e: Exception) {
        } finally {
            connection.disconnect()
        }
        return found
    }

    private val podcastCache = HashMap<String, Pair<Long, List<Hit>>>()

    // Résultats mis en cache 10 minutes : l'API iTunes est limitée à environ 20 appels par minute.
    fun podcasts(query: String, shows: Int = 6, fresh: Boolean = false): List<Hit> {
        val key = shows.toString() + "|" + query.trim().lowercase(Locale.ROOT)
        if (!fresh) {
            val cached = synchronized(podcastCache) { podcastCache[key] }
            if (cached != null && System.currentTimeMillis() - cached.first < 10L * 60L * 1000L) return cached.second
        }
        val results = JSONObject(Sources.get("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=$shows&country=FR&term=${encode(query)}", "Podcasts"))
            .optJSONArray("results") ?: return emptyList()
        val list = (0 until results.length()).map { results.getJSONObject(it) }.filter { it.optString("feedUrl").startsWith("http") }
        val found = parallel(list.size) { index ->
            val show = list[index]
            episodes(show.getString("feedUrl"), show.optString("collectionName"), show.optString("artworkUrl600").ifEmpty { null }, 2)
        }
        if (found.isNotEmpty()) {
            synchronized(podcastCache) {
                if (podcastCache.size > 30) podcastCache.clear()
                podcastCache[key] = System.currentTimeMillis() to found
            }
        }
        return found
    }

    fun audius(query: String): List<Hit> {
        var failure: Exception? = null
        for (host in listOf("https://api.audius.co", "https://discoveryprovider.audius.co")) {
            try {
                val data = JSONObject(Sources.get("$host/v1/tracks/search?query=${encode(query)}&limit=15&app_name=PDL", "Audius")).optJSONArray("data") ?: return emptyList()
                return (0 until data.length()).mapNotNull { index ->
                    val item = data.getJSONObject(index)
                    // Pistes payantes ou non diffusables : on ne les propose pas.
                    if (!item.optBoolean("is_streamable", true) || item.optBoolean("is_stream_gated", false)) return@mapNotNull null
                    val id = item.getString("id")
                    val address = "$host/v1/tracks/$id/stream?app_name=PDL"
                    Hit(
                        item.optString("title"),
                        address,
                        Finder.note("Audius", item.optLong("duration"), item.optJSONObject("user")?.optString("name")),
                        item.optJSONObject("artwork")?.optString("480x480")?.ifEmpty { null },
                        address,
                        true,
                        "Audius",
                        item.optLong("play_count", -1),
                        agoIso(item.optString("release_date")),
                        true
                    )
                }
            } catch (e: Exception) {
                failure = e
                if (e is SourceException && e.kind == "quota") throw e
            }
        }
        throw failure ?: java.io.IOException("Audius")
    }

    private fun nasaHit(item: JSONObject): Hit? {
        val data = item.getJSONArray("data").getJSONObject(0)
        val type = data.optString("media_type")
        val manifest = item.optString("href").replace("http://", "https://")
        if (manifest.isEmpty()) return null
        val files = JSONArray(Sources.get(manifest, "NASA"))
        val urls = (0 until files.length()).map { files.getString(it).replace("http://", "https://") }
        val picked: String? = if (type == "audio") {
            urls.firstOrNull { it.endsWith(".mp3") } ?: urls.firstOrNull { it.endsWith(".m4a") }
        } else {
            // ~orig.mp4 en tout dernier recours : ces fichiers peuvent être très lourds.
            listOf("~medium.mp4", "~small.mp4", "~mobile.mp4", "~orig.mp4").firstNotNullOfOrNull { suffix -> urls.firstOrNull { it.endsWith(suffix) } }
        }
        val pick = picked ?: return null
        return Hit(
            data.optString("title"),
            pick,
            Finder.note("NASA", 0L, data.optString("center")),
            item.optJSONArray("links")?.optJSONObject(0)?.optString("href")?.replace("http://", "https://")?.ifEmpty { null },
            pick,
            type == "audio",
            "NASA",
            -1,
            data.optString("date_created").take(4)
        )
    }

    fun nasa(query: String, limit: Int = 10): List<Hit> {
        val items = JSONObject(Sources.get("https://images-api.nasa.gov/search?q=${encode(query)}&media_type=video,audio&page_size=12", "NASA"))
            .getJSONObject("collection").getJSONArray("items")
        val count = minOf(items.length(), limit)
        return parallel(count) { index -> listOfNotNull(nasaHit(items.getJSONObject(index))) }
    }

    private fun licenseLabel(item: JSONObject): String? {
        val code = item.optString("license").lowercase(Locale.ROOT)
        if (code.isEmpty()) return null
        val version = item.optString("license_version")
        return when (code) {
            "cc0" -> "CC0"
            "pdm" -> "Domaine public"
            else -> "CC " + code.uppercase(Locale.ROOT) + (if (version.isNotEmpty()) " $version" else "")
        }
    }

    // page_size reste à 15 : sans clé, Openverse n'accepte pas plus de 20 résultats par page.
    fun openverse(query: String, music: Boolean = false): List<Hit> {
        val results = JSONObject(Sources.get("https://api.openverse.org/v1/audio/?q=${encode(query)}&page_size=15" + (if (music) "&category=music" else ""), "Openverse"))
            .optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.getJSONObject(index)
            val address = item.optString("url")
            if (!address.startsWith("http")) return@mapNotNull null
            Hit(
                item.optString("title").ifEmpty { "Sans titre" },
                address.replace("http://", "https://"),
                listOfNotNull(
                    "Openverse",
                    item.optLong("duration").takeIf { it > 0 }?.let { formatDuration(it / 1000.0) },
                    licenseLabel(item),
                    item.optString("creator").ifEmpty { null }
                ).joinToString(" · "),
                item.optString("thumbnail").ifEmpty { null },
                address,
                true,
                "Openverse"
            )
        }
    }

    fun jamendo(query: String): List<Hit> {
        val id = jamendoId
        if (id.isBlank()) return emptyList()
        val json = JSONObject(Sources.get("https://api.jamendo.com/v3.0/tracks/?client_id=${encode(id)}&format=json&limit=15&search=${encode(query)}&audioformat=mp32&order=popularity_total", "Jamendo"))
        val head = json.optJSONObject("headers")
        if (head != null && head.optString("status") == "failed") throw SourceException("denied", 0, head.optString("error_message"))
        val results = json.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.getJSONObject(index)
            val address = item.optString("audio")
            if (!address.startsWith("http")) return@mapNotNull null
            Hit(
                item.optString("name"),
                address,
                Finder.note("Jamendo", item.optLong("duration"), item.optString("artist_name")),
                item.optString("image").ifEmpty { null },
                address,
                true,
                "Jamendo",
                -1,
                item.optString("releasedate").take(4),
                !item.optBoolean("audiodownload_allowed", false)
            )
        }
    }
}
