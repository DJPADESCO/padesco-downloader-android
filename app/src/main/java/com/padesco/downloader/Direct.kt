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

    private fun open(url: String, method: String, offset: Long = 0): HttpURLConnection {
        var current = url
        repeat(5) {
            if (!UrlGuard.isPublic(current)) throw IOException("adresse non publique")
            val connection = URL(current).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.setRequestProperty("User-Agent", AGENT)
            if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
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

    fun download(source: String, folder: File, name: String, shouldStop: () -> Boolean, onProgress: (Float) -> Unit): File {
        folder.mkdirs()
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
