package com.padesco.downloader

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

object UrlGuard {
    fun isPublic(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host ?: return false
        if (scheme != "http" && scheme != "https") return false
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (e: Exception) {
            return false
        }
        return addresses.isNotEmpty() && addresses.all { isGlobal(it) }
    }

    private fun isGlobal(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) return false
        val bytes = address.address
        if (bytes.size == 4) {
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            if (first == 0) return false
            if (first == 100 && second in 64..127) return false
        }
        if (bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC) return false
        return true
    }
}

object Direct {
    private const val AGENT = "Mozilla/5.0"

    private val force = ThreadLocal<Boolean>()

    var forceSplit: Boolean
        get() = force.get() == true
        set(value) {
            force.set(value)
        }

    @Volatile
    var connections = 6

    private fun open(url: String, method: String, offset: Long = 0, end: Long = -1, headers: Map<String, String> = emptyMap()): HttpURLConnection {
        var current = url
        repeat(5) {
            if (!UrlGuard.isPublic(current)) throw IOException("adresse non publique")
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = if (method == "HEAD") 6000 else 15000
            connection.readTimeout = if (method == "HEAD") 6000 else 30000
            connection.setRequestProperty("User-Agent", AGENT)
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (end >= 0) {
                connection.setRequestProperty("Range", "bytes=$offset-$end")
            } else if (offset > 0) {
                connection.setRequestProperty("Range", "bytes=$offset-")
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val next = connection.getHeaderField("Location") ?: throw IOException("redirection invalide")
                connection.disconnect()
                current = URL(URL(current), next).toString()
            } else {
                return connection
            }
        }
        throw IOException("trop de redirections")
    }

    private fun fileName(connection: HttpURLConnection): String {
        val disposition = connection.getHeaderField("Content-Disposition")
        val pattern = Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
        val fromHeader = disposition?.let { pattern.find(it)?.groupValues?.get(1) }
        val raw = fromHeader ?: connection.url.path.substringAfterLast('/')
        return try {
            URLDecoder.decode(raw, "UTF-8")
        } catch (e: Exception) {
            raw
        }
    }

    fun probe(url: String): Media? {
        val connection = try {
            open(url, "HEAD")
        } catch (e: Exception) {
            return null
        }
        try {
            if (connection.responseCode !in 200..299) return null
            val type = (connection.contentType ?: "").substringBefore(";").trim().lowercase()
            if (type.isEmpty() || type == "text/html" || type.contains("mpegurl") || type.contains("dash+xml")) return null
            val name = fileName(connection)
            val length = connection.getHeaderField("Content-Length")?.toLongOrNull()
            return Media(type = "file", title = name.ifEmpty { "fichier" }, mime = type, size = length)
        } finally {
            connection.disconnect()
        }
    }

    private fun splittable(source: String, headers: Map<String, String>): Long = try {
        val connection = open(source, "GET", 0, 0, headers)
        try {
            if (connection.responseCode == 206) {
                connection.getHeaderField("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: 0L
            } else {
                0L
            }
        } finally {
            connection.disconnect()
        }
    } catch (e: Exception) {
        0L
    }

    private fun segmented(source: String, folder: File, name: String, total: Long, headers: Map<String, String>, shouldStop: () -> Boolean, onProgress: (Float) -> Unit): File {
        val count = connections
        val meter = Meter.current
        val size = total / count
        val pieces = (0 until count).map { File(folder, "$name.$total.$count.$it.part") }
        val lengths = LongArray(count) { if (pieces[it].exists()) pieces[it].length() else 0L }
        val failure = AtomicReference<Exception?>(null)
        val lock = Any()
        fun full(index: Int) = if (index == count - 1) total - size * (count - 1) else size
        fun report() = synchronized(lock) {
            val done = lengths.sum()
            meter.set(done, total, (0 until count).map { lengths[it].toFloat() / full(it) })
            onProgress(done * 100f / total)
        }
        report()
        val threads = (0 until count).map { index ->
            thread {
                try {
                    val start = index * size
                    val end = start + full(index) - 1
                    val buffer = ByteArray(131072)
                    FileOutputStream(pieces[index], true).use { output ->
                        while (start + lengths[index] <= end && failure.get() == null) {
                            val from = start + lengths[index]
                            val to = minOf(end, from + 4L * 1024 * 1024 - 1)
                            val connection = open(source, "GET", from, to, headers)
                            try {
                                if (connection.responseCode != 206) throw IOException("HTTP " + connection.responseCode)
                                var got = 0L
                                connection.inputStream.use { input ->
                                    while (failure.get() == null) {
                                        if (shouldStop()) throw CancellationException("arrêté")
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        output.write(buffer, 0, read)
                                        got += read
                                        synchronized(lock) { lengths[index] += read.toLong() }
                                        report()
                                    }
                                }
                                if (got == 0L) throw IOException("aucune donnée")
                            } finally {
                                connection.disconnect()
                            }
                        }
                    }
                } catch (e: Exception) {
                    failure.compareAndSet(null, e)
                }
            }
        }
        threads.forEach { it.join() }
        failure.get()?.let { throw it }
        if (pieces.sumOf { it.length() } != total) throw IOException("téléchargement incomplet")
        val result = File(folder, "$name.part")
        FileOutputStream(result).use { output ->
            pieces.forEach { piece ->
                piece.inputStream().use { it.copyTo(output, 262144) }
                piece.delete()
            }
        }
        return result
    }

    fun download(source: String, folder: File, name: String, shouldStop: () -> Boolean, headers: Map<String, String> = emptyMap(), onProgress: (Float) -> Unit): File {
        folder.mkdirs()
        if ((Engine.parts || forceSplit) && !File(folder, "$name.part").exists()) {
            val total = splittable(source, headers)
            if (total > (if (forceSplit) 256L * 1024 else 4L * 1024 * 1024)) return segmented(source, folder, name, total, headers, shouldStop, onProgress)
        }
        val part = File(folder, "$name.part")
        val offset = if (part.exists()) part.length() else 0L
        val connection = open(source, "GET", offset, -1, headers)
        try {
            val code = connection.responseCode
            if (code == 416 && offset > 0) {
                val expected = connection.getHeaderField("Content-Range")?.substringAfter('/', "")?.toLongOrNull()
                if (expected != null && expected == offset) return part
                connection.disconnect()
                if (part.exists() && !part.delete()) throw IOException("fichier partiel impossible à supprimer")
                return download(source, folder, name, shouldStop, headers, onProgress)
            }
            if (code !in 200..299) throw IOException("HTTP $code")
            val resumed = offset > 0 && code == 206
            val length = connection.contentLengthLong
            val total = if (length > 0) length + (if (resumed) offset else 0L) else 0L
            var received = if (resumed) offset else 0L
            connection.inputStream.use { input ->
                FileOutputStream(part, resumed).use { output ->
                    val buffer = ByteArray(262144)
                    while (true) {
                        if (shouldStop()) throw CancellationException("arrêté")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        if (total > 0) {
                            Meter.set(received, total, emptyList())
                            onProgress(received * 100f / total)
                        }
                    }
                }
            }
            if (total > 0 && received < total) throw IOException("téléchargement incomplet")
            return part
        } finally {
            connection.disconnect()
        }
    }
}
