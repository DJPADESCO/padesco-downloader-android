package com.padesco.downloader

import android.content.Context
import android.net.Uri
import java.security.MessageDigest

object Parental {
    private val hosts = listOf("porn", "xxx", "xvideos", "xnxx", "xhamster", "redtube", "youporn", "hentai", "onlyfans", "brazzers", "rule34", "erome")
    private val words = listOf("porn", "xxx", "hentai", "onlyfans", "nude", "sexe")

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(("pdl:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }

    fun on(context: Context): Boolean = !prefs(context).getString("pin", "").isNullOrEmpty()

    fun set(context: Context, pin: String) {
        prefs(context).edit().putString("pin", hash(pin)).apply()
    }

    fun check(context: Context, pin: String): Boolean = hash(pin) == prefs(context).getString("pin", "")

    fun clear(context: Context) {
        prefs(context).edit().remove("pin").apply()
    }

    fun blockedAddress(context: Context, address: String): Boolean {
        if (!on(context)) return false
        val host = Uri.parse(address).host?.lowercase() ?: return false
        return hosts.any { host.contains(it) }
    }

    fun blockedText(context: Context, text: String): Boolean =
        on(context) && words.any { text.lowercase().contains(it) }
}
