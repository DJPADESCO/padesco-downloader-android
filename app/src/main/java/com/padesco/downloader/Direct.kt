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

    private fun open(url: String, method: String, offset: Long = 0, end: Long = -1): HttpURLConnection {
        var current = url
        repeat(5) {
            if (!UrlGuard.isPublic(current)) throw IOException("adresse non publique")
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = if (method == "HEAD") 6000 else 15000
            connection.readTimeout = if (method == "HEAD") 6000 else 30000
            connection.setRequestProperty("User-Agent", AGENT)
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

    private fun splittable(source: String): Long = try {
        val connection = open(source, "GET", 0, 0)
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

    private fun segmented(source: String, folder: File, name: String, total: Long, shouldStop: () -> Boolean, onProgress: (Float) -> Unit): File {
        val count = 4
        val size = total / count
        val pieces = (0 until count).map { File(folder, "$name.$total.$it") }
        val received = AtomicLong(pieces.sumOf { if (it.exists()) it.length() else 0L })
        val failure = AtomicReference<Exception?>(null)
        val threads = (0 until count).map { index ->
            thread {
                try {
                    val start = index * size
                    val end = if (index == count - 1) total - 1 else start + size - 1
                    val piece = pieces[index]
                    val have = if (piece.exists()) piece.length() else 0L
                    if (start + have <= end) {
                        val connection = open(source, "GET", start + have, end)
                        try {
                            if (connection.responseCode != 206) throw IOException("HTTP " + connection.responseCode)
                            connection.inputStream.use { input ->
                                FileOutputStream(piece, true).use { output ->
                                    val buffer = ByteArray(131072)
                                    while (failure.get() == null) {
                                        if (shouldStop()) throw CancellationException("arrêté")
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        output.write(buffer, 0, read)
                                        onProgress(received.addAndGet(read.toLong()) * 100f / total)
                                    }
                                }
                            }
                        } finally {
                            connection.disconnect()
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

    fun download(source: String, folder: File, name: String, shouldStop: () -> Boolean, onProgress: (Float) -> Unit): File {
        folder.mkdirs()
        if (Engine.parts && !File(folder, "$name.part").exists()) {
            val total = splittable(source)
            if (total > 4L * 1024 * 1024) return segmented(source, folder, name, total, shouldStop, onProgress)
        }
        val part = File(folder, "$name.part")
        val offset = if (part.exists()) part.length() else 0L
        val connection = open(source, "GET", offset)
        try {
            val code = connection.responseCode
            if (code == 416 && offset > 0) return part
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
                        if (total > 0) onProgress(received * 100f / total)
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
