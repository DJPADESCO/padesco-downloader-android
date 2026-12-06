package com.padesco.downloader

import android.webkit.MimeTypeMap
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

// kind : "quota", "denied", "missing", "server", "disabled" ou "other"
class SourceException(val kind: String, val code: Int, message: String) : IOException(message)

object Sources {
    // Identifiants stables utilisés dans status.json (disabledSources), indépendants des noms affichés.
    private val ids = mapOf(
        "YouTube" to "youtube",
        "SoundCloud" to "soundcloud",
        "Dailymotion" to "dailymotion",
        "Bandcamp" to "bandcamp",
        "Internet Archive" to "archive",
        "PeerTube" to "peertube",
        "Wikimedia" to "wikimedia",
        "Podcasts" to "podcasts",
        "Audius" to "audius",
        "NASA" to "nasa",
        "Openverse" to "openverse",
        "Jamendo" to "jamendo"
    )

    val testable = listOf("Podcasts", "Audius", "NASA", "Openverse", "Jamendo")

    fun id(name: String): String = ids[name] ?: name.trim().lowercase(Locale.ROOT)

    fun off(id: String): Boolean = Status.info.disabledSources.contains(id)

    fun disabled(name: String): Boolean = off(id(name))

    fun active(): List<Pair<String, (String) -> List<Hit>>> = Finder.sources.filter { !disabled(it.first) }

    private val calls = HashMap<String, ArrayList<Long>>()

    private fun note(source: String) {
        val now = System.currentTimeMillis()
        synchronized(calls) {
            val list = calls.getOrPut(source) { ArrayList() }
            list.removeAll { now - it > 60000L }
            list.add(now)
        }
    }

    // Vrai si PDL a lui-même beaucoup sollicité la source pendant la dernière minute (iTunes : environ 20 appels/min).
    private fun busy(source: String): Boolean {
        if (source != "Podcasts") return false
        val now = System.currentTimeMillis()
        return synchronized(calls) { (calls[source]?.count { now - it <= 60000L } ?: 0) >= 15 }
    }

    // Un 403 n'est une limitation que si le service le dit (Retry-After, quota à 0, message) ou si PDL a beaucoup appelé la source.
    // Sinon c'est un refus d'accès.
    fun classify(source: String, code: Int, retryAfter: String?, remaining: String?, body: String): SourceException {
        val text = body.lowercase(Locale.ROOT)
        val words = listOf("rate limit", "rate-limit", "ratelimit", "too many", "quota", "throttl")
        val limited = code == 429 ||
            remaining?.trim() == "0" ||
            ((code == 403 || code == 503) && retryAfter != null) ||
            words.any { it in text } ||
            (code == 403 && busy(source))
        val kind = when {
            limited -> "quota"
            code == 401 || code == 403 -> "denied"
            code == 404 || code == 410 -> "missing"
            code >= 500 -> "server"
            else -> "other"
        }
        return SourceException(kind, code, "HTTP $code")
    }

    fun get(address: String, source: String, connect: Int = 8000, read: Int = 15000): String {
        note(source)
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = connect
        connection.readTimeout = read
        connection.setRequestProperty("User-Agent", "PDL/${BuildConfig.VERSION_NAME} (Padesco Digital Studio)")
        try {
            val code = connection.responseCode
            if (code != 200) {
                val body = try {
                    connection.errorStream?.bufferedReader()?.use { it.readText().take(400) } ?: ""
                } catch (e: Exception) {
                    ""
                }
                throw classify(source, code, connection.getHeaderField("Retry-After"), connection.getHeaderField("X-RateLimit-Remaining"), body)
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    // Vérifie qu'un média n'a pas disparu. Seuls 404 et 410 sont définitifs : tout le reste laisse le lecteur essayer.
    fun probe(address: String) {
        val connection = try {
            URL(address).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            return
        }
        try {
            connection.requestMethod = "HEAD"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.setRequestProperty("User-Agent", "PDL/${BuildConfig.VERSION_NAME} (Padesco Digital Studio)")
            val code = connection.responseCode
            if (code == 404 || code == 410) throw SourceException("missing", code, "HTTP $code")
        } catch (e: SourceException) {
            throw e
        } catch (e: Exception) {
        } finally {
            connection.disconnect()
        }
    }

    private fun network(error: Throwable) =
        error is UnknownHostException || error is SocketTimeoutException || error is ConnectException || error is SSLException

    // Raison courte, pour la liste « Indisponible : ... »
    fun reason(error: Throwable): String = when {
        error is SourceException -> when (error.kind) {
            "quota" -> "limite atteinte"
            "denied" -> "accès refusé"
            "missing" -> "introuvable"
            "server" -> "service en panne"
            "disabled" -> "désactivée"
            else -> "erreur"
        }
        network(error) -> "connexion"
        error is org.json.JSONException -> "réponse inattendue"
        else -> "erreur"
    }

    // Phrase complète. Chaîne vide si l'erreur n'est pas typée : l'appelant garde alors son message habituel.
    fun sentence(source: String, error: Throwable): String {
        if (error is SourceException) {
            return when (error.kind) {
                "quota" -> "$source a atteint sa limite de demandes. Réessaie dans quelques minutes."
                "denied" ->
                    if (source == "Jamendo") "Jamendo a refusé l'accès : vérifie ta clé client_id dans les réglages."
                    else "$source a refusé l'accès. Ce n'est pas forcément une limite : réessaie plus tard."
                "missing" -> "Ce média n'est plus disponible chez $source."
                "server" -> "$source est indisponible pour l'instant."
                "disabled" -> "$source est désactivé temporairement par PDL."
                else -> "$source ne répond pas correctement."
            }
        }
        if (network(error)) return "La connexion est trop faible ou coupée."
        return ""
    }

    fun summary(failed: Map<String, String>, off: List<String>): String {
        val parts = ArrayList<String>()
        if (failed.isNotEmpty()) parts.add("Indisponible pour l'instant : " + failed.entries.joinToString(", ") { "${it.key} (${it.value})" } + ".")
        if (off.isNotEmpty()) parts.add("Désactivé par PDL : " + off.joinToString(", ") + ".")
        return parts.joinToString(" ")
    }

    fun idle(name: String): String = when {
        disabled(name) -> "Désactivée à distance par PDL."
        name == "Jamendo" && Extra.jamendoId.isBlank() -> "Clé requise : ajoute ton client_id ci-dessous."
        else -> "Appuie pour tester."
    }

    // Test réel d'une source avec une requête minimale. À appeler hors du thread principal.
    fun test(name: String): String {
        if (disabled(name)) return "Désactivée à distance par PDL."
        if (name == "Jamendo" && Extra.jamendoId.isBlank()) return "Clé requise : un test réel nécessite un client_id Jamendo valide."
        val started = System.currentTimeMillis()
        return try {
            val hits = when (name) {
                "Podcasts" -> Extra.podcasts("histoire", 2, true)
                "Audius" -> Extra.audius("jazz")
                "NASA" -> Extra.nasa("moon", 2)
                "Openverse" -> Extra.openverse("jazz")
                "Jamendo" -> Extra.jamendo("jazz")
                else -> (Finder.sources.firstOrNull { it.first == name }?.second ?: return "Source inconnue.").invoke("test")
            }
            val seconds = (System.currentTimeMillis() - started) / 100 / 10.0
            if (hits.isEmpty()) {
                "Répond, mais sans résultat pour le test ($seconds s)."
            } else {
                try {
                    probe(hits.first().url)
                    "OK : ${hits.size} résultats en $seconds s."
                } catch (e: SourceException) {
                    "Répond (${hits.size} résultats), mais le média de test est introuvable."
                }
            }
        } catch (e: Exception) {
            sentence(name, e).ifEmpty { name + " : erreur (" + reason(e) + ")." }
        }
    }

    private val hints = HashMap<String, String>()

    // Mémorise le titre d'un média pour nommer le fichier téléchargé (épisodes de podcasts, etc.).
    fun hint(hit: Hit) {
        if (hit.source != "Podcasts" && hit.source != "Openverse" && hit.source != "NASA") return
        synchronized(hints) {
            if (hints.size > 20) hints.clear()
            hints[hit.url] = hit.title
        }
    }

    fun named(link: String, media: Media): Media {
        val title = synchronized(hints) { hints.remove(link) } ?: return media
        if (media.type != "file") return media
        val own = media.title.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val extension = if (own.isNotEmpty() && own.length <= 5 && own.all { it.isLetterOrDigit() }) own
        else MimeTypeMap.getSingleton().getExtensionFromMimeType(media.mime) ?: return media
        val stem = title.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim(' ', '.').take(120)
        if (stem.isEmpty()) return media
        return media.copy(title = "$stem.$extension")
    }
}
