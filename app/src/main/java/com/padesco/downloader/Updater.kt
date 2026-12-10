package com.padesco.downloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

data class Release(val version: String, val url: String, val size: Long = 0L, val delta: String? = null, val deltaSize: Long = 0L) {
    val light: Boolean get() = delta != null
}

object Updater {
    private const val LATEST = "https://api.github.com/repos/DJPADESCO/padesco-downloader-android/releases/latest"

    private const val SITE = "https://github.com/DJPADESCO/padesco-downloader-android/releases"

    private const val PREVIEWS = "https://api.github.com/repos/DJPADESCO/padesco-downloader-android/releases?per_page=10"

    fun check(context: Context): Release? {
        if (context.packageName.endsWith(".preview")) {
            return try {
                viaPreview(context)
            } catch (first: Exception) {
                try {
                    viaPreviewWeb(context)
                } catch (second: Exception) {
                    throw IOException((first.message ?: first.javaClass.simpleName) + " / " + (second.message ?: second.javaClass.simpleName))
                }
            }
        }
        return try {
            viaApi(context)
        } catch (first: Exception) {
            try {
                viaWeb(context)
            } catch (second: Exception) {
                throw IOException((first.message ?: first.javaClass.simpleName) + " / " + (second.message ?: second.javaClass.simpleName))
            }
        }
    }

    private fun reach(address: String): Long {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "PDL/" + BuildConfig.VERSION_NAME)
        connection.setRequestProperty("Range", "bytes=0-0")
        return try {
            val code = connection.responseCode
            if (code != 200 && code != 206) return -1L
            val range = connection.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
            range ?: maxOf(connection.contentLengthLong, 0L)
        } finally {
            connection.disconnect()
        }
    }

    private fun viaWeb(context: Context): Release? {
        val connection = URL("$SITE/latest").openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "PDL/" + BuildConfig.VERSION_NAME)
        val tag = try {
            val code = connection.responseCode
            if (code !in 300..399) throw IOException("web " + code)
            (connection.getHeaderField("Location") ?: throw IOException("web sans lien")).substringAfterLast("/tag/").trim()
        } finally {
            connection.disconnect()
        }
        val version = tag.removePrefix("v")
        if (version.isEmpty() || !newer(version, BuildConfig.VERSION_NAME)) return null
        val base = "$SITE/download/$tag/"
        val abi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
        var fullUrl: String? = null
        var fullSize = 0L
        for (name in listOfNotNull(abi?.let { "PDL-$it.pkg" }, "PDL.apk")) {
            val size = reach(base + name)
            if (size >= 0) {
                fullUrl = base + name
                fullSize = size
                break
            }
        }
        if (fullUrl == null) throw IOException("web sans fichier")
        var deltaUrl: String? = null
        var deltaSize = 0L
        if (abi != null) {
            try {
                val installed = Delta.sha256(File(context.applicationInfo.sourceDir)).take(16)
                val address = base + "$installed-$abi.delta"
                val size = reach(address)
                if (size >= 0) {
                    deltaUrl = address
                    deltaSize = size
                }
            } catch (e: Exception) {
            }
        }
        return Release(version, fullUrl, fullSize, deltaUrl, deltaSize)
    }

    private fun viaPreview(context: Context): Release? {
        val connection = URL(PREVIEWS).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "PDL/" + BuildConfig.VERSION_NAME)
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (connection.responseCode != 200) throw IOException("HTTP " + connection.responseCode)
            val list = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
            var json: JSONObject? = null
            var best = -1
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                val tag = item.getString("tag_name")
                if (tag.startsWith("test-")) {
                    val value = tag.removePrefix("test-").toIntOrNull() ?: continue
                    if (value > best) {
                        best = value
                        json = item
                    }
                }
            }
            val chosen = json ?: return null
            val number = best
            val own = BuildConfig.VERSION_NAME.substringAfterLast('.').toIntOrNull() ?: 0
            if (number <= own) return null
            val assets = chosen.getJSONArray("assets")
            val found = HashMap<String, Pair<String, Long>>()
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                found[asset.getString("name")] = asset.getString("browser_download_url") to asset.optLong("size")
            }
            val full = found["PDL-preview.apk"] ?: return null
            val delta = try {
                val installed = Delta.sha256(File(context.applicationInfo.sourceDir)).take(16)
                found["$installed-arm64-v8a.delta"]
            } catch (e: Exception) {
                null
            }
            val version = BuildConfig.VERSION_NAME.substringBeforeLast('.') + "." + number
            return Release(version, full.first, full.second, delta?.first, delta?.second ?: 0L)
        } finally {
            connection.disconnect()
        }
    }

    private fun viaPreviewWeb(context: Context): Release? {
        val connection = URL("$SITE.atom").openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("User-Agent", "PDL/" + BuildConfig.VERSION_NAME)
        val text = try {
            if (connection.responseCode != 200) throw IOException("web " + connection.responseCode)
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
        val number = Regex("/releases/tag/test-(\\d+)").findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull() ?: return null
        val own = BuildConfig.VERSION_NAME.substringAfterLast('.').toIntOrNull() ?: 0
        if (number <= own) return null
        val base = "$SITE/download/test-$number/"
        val fullUrl = base + "PDL-preview.apk"
        val fullSize = reach(fullUrl)
        if (fullSize < 0) throw IOException("web sans fichier")
        var deltaUrl: String? = null
        var deltaSize = 0L
        try {
            val installed = Delta.sha256(File(context.applicationInfo.sourceDir)).take(16)
            val address = base + "$installed-arm64-v8a.delta"
            val size = reach(address)
            if (size >= 0) {
                deltaUrl = address
                deltaSize = size
            }
        } catch (e: Exception) {
        }
        val version = BuildConfig.VERSION_NAME.substringBeforeLast('.') + "." + number
        return Release(version, fullUrl, fullSize, deltaUrl, deltaSize)
    }

    private fun viaApi(context: Context): Release? {
        val connection = URL(LATEST).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "PDL/" + BuildConfig.VERSION_NAME)
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (connection.responseCode != 200) throw IOException("HTTP " + connection.responseCode)
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val version = json.getString("tag_name").removePrefix("v")
            if (!newer(version, BuildConfig.VERSION_NAME)) return null
            val assets = json.getJSONArray("assets")
            val found = HashMap<String, Pair<String, Long>>()
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                found[asset.getString("name")] = asset.getString("browser_download_url") to asset.optLong("size")
            }
            val abi = Build.SUPPORTED_ABIS.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
            val full = found["PDL-$abi.pkg"] ?: found["PDL.apk"] ?: return null
            val delta = if (abi == null) null else try {
                val installed = Delta.sha256(File(context.applicationInfo.sourceDir)).take(16)
                found["$installed-$abi.delta"]
            } catch (e: Exception) {
                null
            }
            return Release(version, full.first, full.second, delta?.first, delta?.second ?: 0L)
        } finally {
            connection.disconnect()
        }
    }

    private fun folder(context: Context, release: Release) = File(context.cacheDir, "update/" + release.version)

    fun started(context: Context, release: Release): Boolean =
        folder(context, release).listFiles()?.isNotEmpty() == true

    private fun newer(remote: String, local: String): Boolean {
        val a = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val b = local.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File {
        val folder = folder(context, release)
        folder.parentFile?.listFiles()?.filter { it.name != release.version }?.forEach { it.deleteRecursively() }
        val apk = File(folder, "PDL.apk")
        if (apk.exists()) return apk
        val delta = release.delta
        val broken = File(folder, "sans-correctif")
        if (delta != null && !broken.exists()) {
            val patch = File(folder, "correctif")
            if (!patch.exists()) {
                val part = Direct.download(delta, folder, "correctif", { false }, onProgress = onProgress)
                if (!part.renameTo(patch)) throw IOException("correctif illisible")
            }
            try {
                val built = File(folder, "reconstruit")
                Delta.apply(File(context.applicationInfo.sourceDir), patch, built)
                if (built.renameTo(apk)) return apk
            } catch (e: Exception) {
                patch.delete()
                broken.createNewFile()
            }
        }
        val part = Direct.download(release.url, folder, "PDL.apk", { false }, onProgress = onProgress)
        if (!part.renameTo(apk)) throw IOException("fichier de mise à jour illisible")
        return apk
    }

    fun install(context: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
        return true
    }
}
