package com.padesco.downloader

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import org.json.JSONObject

data class ShopApp(
    val name: String,
    val summary: String,
    val icon: String?,
    val pkg: String,
    val source: String,
    val size: Long,
    val link: String,
    val md5: String
)

data class ShopPage(val apps: List<ShopApp>, val next: Int?)

private val packagePattern = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

private fun fetchText(address: String): String {
    if (!UrlGuard.isPublic(address)) throw IOException("adresse non publique")
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15000
    connection.readTimeout = 25000
    connection.setRequestProperty("User-Agent", "Mozilla/5.0")
    try {
        if (connection.responseCode !in 200..299) throw IOException("HTTP " + connection.responseCode)
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

interface ShopCatalog {
    val id: String
    val label: String
    fun search(query: String, offset: Int): ShopPage
    fun resolve(app: ShopApp): String
}

object FDroidCatalog : ShopCatalog {
    override val id = "fdroid"
    override val label = "F-Droid"

    override fun search(query: String, offset: Int): ShopPage {
        if (offset > 0) return ShopPage(emptyList(), null)
        val json = JSONObject(fetchText("https://search.f-droid.org/api/search_apps?lang=fr&q=" + URLEncoder.encode(query, "UTF-8")))
        val array = json.optJSONArray("apps") ?: return ShopPage(emptyList(), null)
        val list = ArrayList<ShopApp>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val pkg = item.optString("url").trimEnd('/').substringAfterLast('/')
            if (!packagePattern.matches(pkg)) continue
            val icon = item.optString("icon").takeIf { it.startsWith("https://") }
            list.add(ShopApp(item.optString("name").ifEmpty { pkg }, item.optString("summary"), icon, pkg, id, 0L, "", ""))
        }
        return ShopPage(list, null)
    }

    override fun resolve(app: ShopApp): String {
        val json = JSONObject(fetchText("https://f-droid.org/api/v1/packages/" + app.pkg))
        val code = json.optLong("suggestedVersionCode", 0L)
        if (code <= 0L) throw IOException("aucune version disponible")
        return "https://f-droid.org/repo/" + app.pkg + "_" + code + ".apk"
    }
}

object AptoideCatalog : ShopCatalog {
    override val id = "aptoide"
    override val label = "Aptoide"

    private val refused = Regex(
        "\\bmod\\b|hack|crack|unlock|vanced|gbwhats|whatsapp plus|fmwhats|yowhats|premium|pro apk|\\.apk|unlimited|cheat|free coins|patched|lucky",
        RegexOption.IGNORE_CASE
    )

    override fun search(query: String, offset: Int): ShopPage {
        val address = "https://ws75.aptoide.com/api/7/apps/search?limit=20&trusted=true&store_name=apps&offset=" + offset + "&query=" + URLEncoder.encode(query, "UTF-8")
        val data = JSONObject(fetchText(address)).optJSONObject("datalist") ?: return ShopPage(emptyList(), null)
        val array = data.optJSONArray("list") ?: return ShopPage(emptyList(), null)
        val list = ArrayList<ShopApp>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val file = item.optJSONObject("file") ?: continue
            val store = item.optJSONObject("store")?.optString("name") ?: ""
            val rank = file.optJSONObject("malware")?.optString("rank") ?: ""
            val pkg = item.optString("package")
            val link = file.optString("path")
            val md5 = file.optString("md5sum")
            val name = item.optString("name")
            if (store != "apps" || rank != "TRUSTED") continue
            if (!packagePattern.matches(pkg) || !link.startsWith("https://") || md5.length != 32) continue
            if (refused.containsMatchIn(name) || refused.containsMatchIn(pkg)) continue
            list.add(ShopApp(name.ifEmpty { pkg }, "", item.optString("icon").takeIf { it.startsWith("https://") }, pkg, id, item.optLong("size", 0L), link, md5))
        }
        val next = data.optInt("next", -1)
        val total = data.optInt("total", 0)
        return ShopPage(list, if (next in 1 until total && array.length() > 0) next else null)
    }

    override fun resolve(app: ShopApp): String = app.link
}

object Shop {
    val catalogs: List<ShopCatalog> = listOf(FDroidCatalog, AptoideCatalog)
    val themes = listOf("Navigateur", "Musique", "Vidéo", "Photos", "Notes", "Jeux", "Sécurité", "Outils", "Lecteur", "Messagerie")

    fun allowed(context: Context, app: ShopApp): Boolean =
        app.pkg != context.packageName && !Parental.blockedText(context, app.name + " " + app.summary)

    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun install(context: Context, app: ShopApp, catalog: ShopCatalog, onProgress: (Float) -> Unit): Boolean {
        val folder = File(context.cacheDir, "update/store")
        folder.mkdirs()
        folder.listFiles()?.forEach { it.delete() }
        val link = catalog.resolve(app)
        val name = app.pkg + ".apk"
        val part = Direct.download(link, folder, name, { false }, onProgress = onProgress)
        val apk = File(folder, name)
        if (!part.renameTo(apk)) throw IOException("fichier illisible")
        if (app.md5.isNotEmpty() && md5(apk) != app.md5.lowercase()) {
            apk.delete()
            throw IOException("Le fichier reçu ne correspond pas à l'original.")
        }
        return Updater.install(context, apk)
    }
}
