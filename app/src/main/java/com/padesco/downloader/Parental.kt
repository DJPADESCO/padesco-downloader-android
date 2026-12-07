package com.padesco.downloader

import android.content.Context
import android.net.Uri
import java.security.MessageDigest
import java.security.SecureRandom

object Parental {
    private val hosts = listOf("porn", "xxx", "xvideos", "xnxx", "xhamster", "redtube", "youporn", "hentai", "onlyfans", "brazzers", "rule34", "erome")

    // Mots reconnus en début de mot : "nude" est bloqué, "denude" ne l'est pas.
    private val words = Regex("\\b(porn|xxx|hentai|onlyfans|nude|nudes|sexe|nsfw|erotic)", RegexOption.IGNORE_CASE)

    private const val MAX_TRIES = 5

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun sha(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    // Ancien format (avant 0.17.0) : un seul tour, sans sel propre à l'appareil.
    private fun legacy(pin: String): String = sha("pdl:" + pin)

    // Nouveau format : sel aléatoire propre à l'appareil et 20 000 tours.
    private fun slow(salt: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var bytes = (salt + ":" + pin).toByteArray()
        repeat(20000) { bytes = digest.digest(bytes) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun matches(stored: String, pin: String): Boolean {
        if (stored.startsWith("v2:")) {
            val parts = stored.split(":")
            return parts.size == 3 && slow(parts[1], pin) == parts[2]
        }
        return legacy(pin) == stored
    }

    fun on(context: Context): Boolean = !prefs(context).getString("pin", "").isNullOrEmpty()

    fun set(context: Context, pin: String) {
        val random = ByteArray(8)
        SecureRandom().nextBytes(random)
        val salt = random.joinToString("") { "%02x".format(it) }
        prefs(context).edit()
            .putString("pin", "v2:" + salt + ":" + slow(salt, pin))
            .putInt("pinfails", 0)
            .putLong("pinlock", 0L)
            .apply()
    }

    // Secondes restantes avant de pouvoir réessayer (0 si le code n'est pas verrouillé).
    fun lockedSeconds(context: Context): Long {
        val left = prefs(context).getLong("pinlock", 0L) - System.currentTimeMillis()
        return if (left > 0L) (left + 999L) / 1000L else 0L
    }

    fun check(context: Context, pin: String): Boolean {
        if (lockedSeconds(context) > 0L) return false
        val saved = prefs(context)
        val stored = saved.getString("pin", "") ?: ""
        if (stored.isEmpty()) return false
        if (matches(stored, pin)) {
            if (stored.startsWith("v2:")) {
                saved.edit().putInt("pinfails", 0).putLong("pinlock", 0L).apply()
            } else {
                set(context, pin)
            }
            return true
        }
        val fails = saved.getInt("pinfails", 0) + 1
        if (fails >= MAX_TRIES) {
            val wait = 30000L * (1L shl minOf(fails - MAX_TRIES, 6))
            saved.edit().putInt("pinfails", fails).putLong("pinlock", System.currentTimeMillis() + wait).apply()
        } else {
            saved.edit().putInt("pinfails", fails).apply()
        }
        return false
    }

    fun clear(context: Context) {
        prefs(context).edit().remove("pin").remove("pinfails").remove("pinlock").apply()
    }

    // MAJ 3 : le filtre adulte est actif par défaut. Il ne s'arrête que si les contenus adultes ont été
    // activés dans les réglages (code parental + déclaration de majorité), et jamais en mode Kids.
    fun blockedAddress(context: Context, address: String): Boolean {
        val host = Uri.parse(address).host?.lowercase() ?: return false
        return (!Adult.allowed(context) && hosts.any { host.contains(it) }) || Kids.blockedHost(context, host)
    }

    fun blockedText(context: Context, text: String): Boolean =
        (!Adult.allowed(context) && words.containsMatchIn(text)) || Kids.blockedWords(context, text)

    // Résultat de recherche : adresse ou titre bloqué (utilisé pour filtrer les listes).
    fun blockedHit(context: Context, address: String, title: String): Boolean =
        blockedAddress(context, address) || blockedText(context, title)
}
