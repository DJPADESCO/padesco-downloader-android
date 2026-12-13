package com.padesco.downloader

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class GameEntry(
    val id: String,
    val title: String,
    val category: String,
    val bytes: Long,
    val author: String,
    val zip: String,
    val libs: List<String>
)

class GameCatalog(val libBase: String, val games: List<GameEntry>)

object GameStore {
    const val HOST = "pdl.games"
    private const val CATALOG = "https://github.com/DJPADESCO/pdl-jeux/releases/download/jeux/catalogue.json"

    fun root(context: Context): File = File(context.filesDir, "games").also { it.mkdirs() }

    fun installed(context: Context, id: String): Boolean = File(root(context), "$id/index.html").exists()

    private fun open(address: String): HttpURLConnection {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.useCaches = false
        connection.instanceFollowRedirects = true
        return connection
    }

    private fun parse(text: String): GameCatalog {
        val json = JSONObject(text)
        val list = json.getJSONArray("games")
        val games = (0 until list.length()).map { index ->
            val item = list.getJSONObject(index)
            val libs = item.optJSONArray("libs")
            GameEntry(
                item.getString("id"),
                item.getString("title"),
                item.optString("category"),
                item.optLong("bytes"),
                item.optString("author"),
                item.getString("zip"),
                if (libs == null) emptyList() else (0 until libs.length()).map { libs.getString(it) }
            )
        }
        return GameCatalog(json.getString("libBase"), games)
    }

    fun catalog(context: Context): GameCatalog? {
        val cache = File(root(context), "catalogue.json")
        return try {
            val connection = open(CATALOG)
            if (connection.responseCode != 200) throw IOException("http " + connection.responseCode)
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            val result = parse(text)
            cache.writeText(text)
            result
        } catch (e: Exception) {
            try {
                if (cache.exists()) parse(cache.readText()) else null
            } catch (inner: Exception) {
                null
            }
        }
    }

    private fun fetch(address: String, target: File, progress: (Long) -> Unit) {
        val connection = open(address)
        if (connection.responseCode != 200) throw IOException("http " + connection.responseCode)
        connection.inputStream.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(65536)
                var done = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    done += count
                    progress(done)
                }
            }
        }
    }

    fun install(context: Context, game: GameEntry, libBase: String, progress: (Int) -> Unit): Boolean {
        return try {
            val root = root(context)
            val libs = File(root, "lib")
            libs.mkdirs()
            game.libs.forEach { name ->
                val target = File(libs, name)
                if (!target.exists()) {
                    val part = File(libs, "$name.part")
                    fetch("$libBase/$name", part) { }
                    part.renameTo(target)
                }
            }
            val archive = File(root, "${game.id}.zip.part")
            val total = if (game.bytes > 0L) game.bytes else 1L
            fetch(game.zip, archive) { done -> progress(((done * 90L) / total).toInt().coerceIn(0, 90)) }
            val temp = File(root, "${game.id}.tmp")
            temp.deleteRecursively()
            temp.mkdirs()
            val safe = temp.canonicalPath + File.separator
            ZipInputStream(archive.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val out = File(temp, entry.name).canonicalFile
                    if (!out.path.startsWith(safe)) continue
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            archive.delete()
            val dest = File(root, game.id)
            dest.deleteRecursively()
            temp.renameTo(dest)
            progress(100)
            File(dest, "index.html").exists()
        } catch (e: Exception) {
            false
        }
    }

    private fun mime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html"
        "js", "mjs" -> "application/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "webp" -> "image/webp"
        "mp3" -> "audio/mpeg"
        "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }

    fun serve(context: Context, path: String): WebResourceResponse {
        val root = root(context).canonicalFile
        val file = File(root, Uri.decode(path).trimStart('/')).canonicalFile
        if (!file.path.startsWith(root.path + File.separator) || !file.isFile) {
            return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
        val type = mime(file.name)
        val text = type.startsWith("text/") || type.contains("javascript") || type.contains("json")
        return WebResourceResponse(
            type,
            if (text) "utf-8" else null,
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-cache"),
            FileInputStream(file)
        )
    }
}
