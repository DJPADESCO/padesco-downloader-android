package com.padesco.downloader

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri

data class Recent(val url: String, val title: String)

object Bonus {
    private const val PAGE = "https://github.com/DJPADESCO/padesco-downloader-android/releases/latest"

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun recents(context: Context): List<Recent> =
        (prefs(context).getString("recent", "") ?: "").split("\n")
            .filter { it.contains("\t") }
            .map { Recent(it.substringBefore("\t"), it.substringAfter("\t")) }

    fun remember(context: Context, url: String, title: String) {
        val list = listOf(Recent(url, title.replace(Regex("[\\t\\n\\r]"), " "))) + recents(context).filter { it.url != url }
        prefs(context).edit().putString("recent", list.take(5).joinToString("\n") { it.url + "\t" + it.title }).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove("recent").apply()
    }

    fun count(context: Context, bytes: Long) {
        val store = prefs(context)
        store.edit()
            .putInt("count", store.getInt("count", 0) + 1)
            .putLong("bytes", store.getLong("bytes", 0L) + bytes)
            .apply()
    }

    fun stats(context: Context): String {
        val total = prefs(context).getInt("count", 0)
        if (total == 0) return ""
        return "$total fichier(s) téléchargé(s) · ${formatSize(prefs(context).getLong("bytes", 0L))}"
    }

    fun favorites(context: Context): Set<String> = prefs(context).getStringSet("favorites", emptySet())?.toSet() ?: emptySet()

    fun toggle(context: Context, key: String): Set<String> {
        val current = favorites(context)
        val next = if (key in current) current - key else current + key
        prefs(context).edit().putStringSet("favorites", next).apply()
        return next
    }

    fun firstRun(context: Context): Boolean {
        if (prefs(context).getBoolean("welcomed", false)) return false
        prefs(context).edit().putBoolean("welcomed", true).apply()
        return true
    }

    fun metered(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true

    fun link(text: String?): String? = text?.let { Regex("https?://\\S+").find(it)?.value }

    fun shareApp(context: Context) {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "PDL, le téléchargeur de Padesco Digital Studio : $PAGE")
        context.startActivity(Intent.createChooser(intent, "Partager PDL"))
    }

    fun whatsapp(context: Context, uri: Uri, mime: String): Boolean {
        for (name in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_SEND)
                        .setType(mime)
                        .setPackage(name)
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return true
            } catch (e: Exception) {
                continue
            }
        }
        return false
    }

    fun spoken(media: Media, old: Choice, new: Choice): String {
        val sameKind = old.kind == new.kind
        return when (new.kind) {
            "audio" -> when {
                sameKind && old.format == new.format && old.bitrate != new.bitrate -> "debit_${new.bitrate}"
                new.format == "original" -> "choix_audio"
                new.format in listOf("mp3", "m4a", "aac", "opus", "vorbis", "flac", "wav") -> "choix_${new.format}"
                else -> "choix"
            }
            "video" -> {
                if (sameKind && old.quality == new.quality && old.format != new.format) {
                    "fmt_${new.format}"
                } else {
                    val row = media.rows.firstOrNull { it.height == new.quality }
                    val side = if (row != null && row.width > 0) minOf(row.width, row.height) else new.quality ?: 0
                    if (side in listOf(144, 240, 360, 480, 720, 1080, 1440, 2160)) "choix_$side" else "choix_video"
                }
            }
            "image" -> if (new.format == "jpg" || new.format == "png") "fmt_${new.format}" else "choix_image"
            else -> "choix"
        }
    }

    fun advice(media: Media, tier: Tier, pro: Boolean): String = when {
        media.type == "playlist" -> "playlist"
        media.type == "file" -> "fichier"
        pro -> "analyse"
        media.rows.any { (if (it.width > 0) minOf(it.width, it.height) else it.height) == tier.height } -> "tel_${tier.height}"
        else -> "reco"
    }
}
