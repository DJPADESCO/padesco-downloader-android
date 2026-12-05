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
import org.json.JSONObject

data class Release(val version: String, val url: String, val size: Long = 0L, val delta: String? = null, val deltaSize: Long = 0L) {
    val light: Boolean get() = delta != null
}

object Updater {
    private const val LATEST = "https://api.github.com/repos/DJPADESCO/padesco-downloader-android/releases/latest"

    fun check(context: Context): Release? {
        val connection = URL(LATEST).openConnection() as HttpURLConnection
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
