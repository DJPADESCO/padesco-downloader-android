package com.padesco.downloader

import android.content.ContentResolver
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder

object LocalShare {
    private var server: ServerSocket? = null

    var address by mutableStateOf("")

    private fun localAddress(): String? {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        for (face in interfaces) {
            val name = face.name.lowercase()
            if (!face.isUp || face.isLoopback) continue
            if (!(name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("p2p"))) continue
            for (candidate in face.inetAddresses.toList()) {
                if (candidate is Inet4Address && candidate.isSiteLocalAddress) return candidate.hostAddress
            }
        }
        return null
    }

    fun start(context: Context, item: Item): Boolean {
        stop()
        val ip = localAddress() ?: return false
        val socket = try {
            ServerSocket(0)
        } catch (e: Exception) {
            return false
        }
        server = socket
        address = "http://$ip:${socket.localPort}"
        val resolver = context.applicationContext.contentResolver
        val thread = Thread {
            while (!socket.isClosed) {
                try {
                    val client = socket.accept()
                    Thread { serve(client, resolver, item) }.start()
                } catch (e: Exception) {
                    break
                }
            }
        }
        thread.isDaemon = true
        thread.start()
        return true
    }

    fun stop() {
        try {
            server?.close()
        } catch (e: Exception) {
        }
        server = null
        address = ""
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun serve(client: Socket, resolver: ContentResolver, item: Item) {
        try {
            client.use { socket ->
                socket.soTimeout = 15000
                val reader = socket.getInputStream().bufferedReader()
                val line = reader.readLine() ?: return
                while (true) {
                    val header = reader.readLine()
                    if (header.isNullOrEmpty()) break
                }
                val path = line.split(" ").getOrNull(1) ?: "/"
                val out = socket.getOutputStream()
                if (path.startsWith("/f")) {
                    val input = resolver.openInputStream(item.uri) ?: return
                    input.use { stream ->
                        val plain = item.name.map { if (it.code in 32..126 && it != '"') it else '_' }.joinToString("")
                        val encoded = URLEncoder.encode(item.name, "UTF-8").replace("+", "%20")
                        val length = if (item.size > 0) "Content-Length: ${item.size}\r\n" else ""
                        val head = "HTTP/1.1 200 OK\r\nContent-Type: ${item.mime.ifEmpty { "application/octet-stream" }}\r\n$length" +
                            "Content-Disposition: attachment; filename=\"$plain\"; filename*=UTF-8''$encoded\r\nConnection: close\r\n\r\n"
                        out.write(head.toByteArray(Charsets.ISO_8859_1))
                        stream.copyTo(out)
                        out.flush()
                    }
                } else {
                    val body = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                        "<title>PDL</title></head><body style=\"font-family:sans-serif;background:#0A1230;color:#fff;text-align:center;padding:40px 16px\">" +
                        "<h2>" + escape(item.name) + "</h2>" +
                        "<p><a href=\"/f\" style=\"display:inline-block;background:#1E56E0;color:#fff;padding:16px 28px;border-radius:14px;text-decoration:none;font-size:18px\">Télécharger</a></p>" +
                        "<p style=\"opacity:.7\">Partagé avec PADESCO DOWNLOADER</p></body></html>"
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
                    out.write(bytes)
                    out.flush()
                }
            }
        } catch (e: Exception) {
        }
    }
}
