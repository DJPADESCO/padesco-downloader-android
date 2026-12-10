package com.padesco.downloader

import android.content.Context
import android.net.Uri
import android.os.SystemClock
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
            .putLong("pinlock", 0L).putLong("pinreal", 0L)
            .apply()
    }

    // Secondes restantes avant de pouvoir réessayer (0 si le code n'est pas verrouillé).
    fun lockedSeconds(context: Context): Long {
        val saved = prefs(context)
        val real = saved.getLong("pinreal", 0L)
        val at = saved.getLong("pinat", 0L)
        val left = if (real > 0L && SystemClock.elapsedRealtime() >= at) real - SystemClock.elapsedRealtime() else saved.getLong("pinlock", 0L) - System.currentTimeMillis()
        return if (left > 0L) (left + 999L) / 1000L else 0L
    }

    fun check(context: Context, pin: String): Boolean {
        if (lockedSeconds(context) > 0L) return false
        val saved = prefs(context)
        val stored = saved.getString("pin", "") ?: ""
        if (stored.isEmpty()) return false
        if (matches(stored, pin)) {
            if (stored.startsWith("v2:")) {
                saved.edit().putInt("pinfails", 0).putLong("pinlock", 0L).putLong("pinreal", 0L).apply()
            } else {
                set(context, pin)
            }
            return true
        }
        val fails = saved.getInt("pinfails", 0) + 1
        if (fails >= MAX_TRIES) {
            val wait = 30000L * (1L shl minOf(fails - MAX_TRIES, 6))
            saved.edit().putInt("pinfails", fails).putLong("pinlock", System.currentTimeMillis() + wait).putLong("pinreal", SystemClock.elapsedRealtime() + wait).putLong("pinat", SystemClock.elapsedRealtime()).apply()
        } else {
            saved.edit().putInt("pinfails", fails).apply()
        }
        return false
    }

    fun clear(context: Context) {
        prefs(context).edit().remove("pin").remove("pinfails").remove("pinlock").remove("pinreal").remove("pinat").remove("rect1").remove("rect2").remove("reca1").remove("reca2").remove("wipeat").remove("wipereal").apply()
    }

    val questions = listOf(
        "Comment s'appelait ton premier animal ?",
        "Quel était ton surnom d'enfance ?",
        "Comment s'appelait ton école primaire ?",
        "Quel est le prénom de ton meilleur ami d'enfance ?",
        "Dans quelle rue habitais-tu quand tu étais enfant ?",
        "Quel était ton plat préféré quand tu étais petit(e) ?",
        "Quel est le prénom de ton premier professeur ?",
        "Quel métier rêvais-tu de faire quand tu étais enfant ?"
    )

    private const val WIPE_WAIT = 86400000L

    private fun clean(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

    private fun newSalt(): String {
        val random = ByteArray(8)
        SecureRandom().nextBytes(random)
        return random.joinToString("") { "%02x".format(it) }
    }

    fun hasRecovery(context: Context): Boolean {
        val saved = prefs(context)
        return !saved.getString("reca1", "").isNullOrEmpty() && !saved.getString("reca2", "").isNullOrEmpty()
    }

    fun recoveryQuestions(context: Context): Pair<String, String> {
        val saved = prefs(context)
        return Pair(saved.getString("rect1", "") ?: "", saved.getString("rect2", "") ?: "")
    }

    fun setRecovery(context: Context, question1: String, answer1: String, question2: String, answer2: String): Boolean {
        val q1 = question1.trim()
        val q2 = question2.trim()
        val a1 = clean(answer1)
        val a2 = clean(answer2)
        if (q1.length < 5 || q2.length < 5 || q1.equals(q2, ignoreCase = true)) return false
        if (a1.length < 2 || a2.length < 2) return false
        val s1 = newSalt()
        val s2 = newSalt()
        prefs(context).edit()
            .putString("rect1", q1)
            .putString("rect2", q2)
            .putString("reca1", s1 + ":" + slow(s1, a1))
            .putString("reca2", s2 + ":" + slow(s2, a2))
            .apply()
        return true
    }

    private fun failed(saved: android.content.SharedPreferences) {
        val fails = saved.getInt("pinfails", 0) + 1
        if (fails >= MAX_TRIES) {
            val wait = 30000L * (1L shl minOf(fails - MAX_TRIES, 6))
            saved.edit()
                .putInt("pinfails", fails)
                .putLong("pinlock", System.currentTimeMillis() + wait)
                .putLong("pinreal", SystemClock.elapsedRealtime() + wait)
                .putLong("pinat", SystemClock.elapsedRealtime())
                .apply()
        } else {
            saved.edit().putInt("pinfails", fails).apply()
        }
    }

    fun checkRecovery(context: Context, answer1: String, answer2: String): Boolean {
        if (lockedSeconds(context) > 0L) return false
        val saved = prefs(context)
        val first = (saved.getString("reca1", "") ?: "").split(":")
        val second = (saved.getString("reca2", "") ?: "").split(":")
        val good = first.size == 2 && second.size == 2 &&
            slow(first[0], clean(answer1)) == first[1] &&
            slow(second[0], clean(answer2)) == second[1]
        if (good) {
            saved.edit().putInt("pinfails", 0).putLong("pinlock", 0L).putLong("pinreal", 0L).apply()
            return true
        }
        failed(saved)
        return false
    }

    fun requestWipe(context: Context) {
        val saved = prefs(context)
        if (saved.getLong("wipeat", 0L) > 0L) return
        saved.edit().putLong("wipeat", System.currentTimeMillis()).putLong("wipereal", SystemClock.elapsedRealtime()).apply()
    }

    fun cancelWipe(context: Context) {
        prefs(context).edit().remove("wipeat").remove("wipereal").apply()
    }

    fun wipeSeconds(context: Context): Long {
        val saved = prefs(context)
        val at = saved.getLong("wipeat", 0L)
        if (at <= 0L) return -1L
        val real = saved.getLong("wipereal", 0L)
        val now = SystemClock.elapsedRealtime()
        val passed = if (now >= real) now - real else System.currentTimeMillis() - at
        val left = WIPE_WAIT - passed
        return if (left > 0L) (left + 999L) / 1000L else 0L
    }

    fun wipeKids(context: Context) {
        val edit = prefs(context).edit()
        listOf(
            "kids", "kidsage", "kidshidden", "kidsstrict", "kidssources", "kidswords", "kidsitems", "kidsplays", "kidsgamesoff", "kidslimit", "kidsused", "kidsday", "kidsextra", "kidsmelodies",
            "pin", "pinfails", "pinlock", "pinreal", "pinat", "rect1", "rect2", "reca1", "reca2", "wipeat", "wipereal"
        ).forEach { edit.remove(it) }
        edit.apply()
        Kids.load(context)
        KidsTime.load(context)
        KidsSound.load(context)
    }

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
