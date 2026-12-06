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

    private fun text(address: String): String {
        val connection = open(address)
        try {
            if (connection.responseCode != 200) throw java.io.IOException("HTTP " + connection.responseCode)
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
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

    private fun rfcDate(text: String): String = try {
        val parsed = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH).parse(text.trim())
        if (parsed == null) "" else agoSince(parsed.time / 1000)
    } catch (e: Exception) {
        ""
    }

    private fun episodes(feed: String, show: String, art: String?, wanted: Int): List<Hit> {
        val connection = open(feed.replace("http://", "https://"), 10000)
        val found = ArrayList<Hit>()
        try {
            if (connection.responseCode != 200) return emptyList()
            val parser = android.util.Xml.newPullParser()
            parser.setInput(connection.inputStream, null)
            var inItem = false
            var title = ""
            var enclosure = ""
            var kind = ""
            var length = ""
            var date = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT && found.size < wanted) {
                if (event == XmlPullParser.START_TAG) {
                    val name = parser.name
                    if (name == "item") {
                        inItem = true
                        title = ""
                        enclosure = ""
                        kind = ""
                        length = ""
                        date = ""
                    } else if (inItem) {
                        when (name) {
                            "title" -> title = parser.nextText()
                            "enclosure" -> {
                                enclosure = parser.getAttributeValue(null, "url") ?: ""
                                kind = parser.getAttributeValue(null, "type") ?: ""
                            }
                            "pubDate" -> date = parser.nextText()
                            "itunes:duration", "duration" -> length = parser.nextText()
                        }
                    }
                } else if (event == XmlPullParser.END_TAG && parser.name == "item") {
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
                                rfcDate(date)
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

    fun podcasts(query: String): List<Hit> {
        val results = JSONObject(text("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=6&country=FR&term=${encode(query)}"))
            .optJSONArray("results") ?: return emptyList()
        val shows = (0 until results.length()).map { results.getJSONObject(it) }.filter { it.optString("feedUrl").startsWith("http") }
        return parallel(shows.size) { index ->
            val show = shows[index]
            episodes(show.getString("feedUrl"), show.optString("collectionName"), show.optString("artworkUrl600").ifEmpty { null }, 2)
        }
    }

    fun audius(query: String): List<Hit> {
        var failure: Exception? = null
        for (host in listOf("https://api.audius.co", "https://discoveryprovider.audius.co")) {
            try {
                val data = JSONObject(text("$host/v1/tracks/search?query=${encode(query)}&limit=15&app_name=PDL")).optJSONArray("data") ?: return emptyList()
                return (0 until data.length()).map { index ->
                    val item = data.getJSONObject(index)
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
            }
        }
        throw failure ?: java.io.IOException("Audius")
    }

    private fun nasaHit(item: JSONObject): Hit? {
        val data = item.getJSONArray("data").getJSONObject(0)
        val type = data.optString("media_type")
        val manifest = item.optString("href").replace("http://", "https://")
        if (manifest.isEmpty()) return null
        val files = JSONArray(text(manifest))
        val urls = (0 until files.length()).map { files.getString(it).replace("http://", "https://") }
        val picked: String? = if (type == "audio") {
            urls.firstOrNull { it.endsWith(".mp3") } ?: urls.firstOrNull { it.endsWith(".m4a") }
        } else {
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

    fun nasa(query: String): List<Hit> {
        val items = JSONObject(text("https://images-api.nasa.gov/search?q=${encode(query)}&media_type=video,audio&page_size=12"))
            .getJSONObject("collection").getJSONArray("items")
        val count = minOf(items.length(), 10)
        return parallel(count) { index -> listOfNotNull(nasaHit(items.getJSONObject(index))) }
    }

    fun openverse(query: String): List<Hit> {
        val results = JSONObject(text("https://api.openverse.org/v1/audio/?q=${encode(query)}&page_size=15")).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { index ->
            val item = results.getJSONObject(index)
            val address = item.optString("url")
            if (!address.startsWith("http")) return@mapNotNull null
            val license = item.optString("license").uppercase().ifEmpty { null }?.let { "CC $it" }
            Hit(
                item.optString("title").ifEmpty { "Sans titre" },
                address.replace("http://", "https://"),
                listOfNotNull("Openverse", license, item.optString("creator").ifEmpty { null }).joinToString(" · "),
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
        val results = JSONObject(text("https://api.jamendo.com/v3.0/tracks/?client_id=${encode(id)}&format=json&limit=15&search=${encode(query)}&audioformat=mp32&order=popularity_total"))
            .optJSONArray("results") ?: return emptyList()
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
