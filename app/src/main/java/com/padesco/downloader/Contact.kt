package com.padesco.downloader

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

object Contact {
    const val EMAIL = "djpadesco1@gmail.com"
    const val PHONE = "22897668021"
    const val PHONE_SHOWN = "+228 97 66 80 21"

    private fun details(): String =
        "PDL ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}"

    fun email(context: Context) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, "Retour PDL ${BuildConfig.VERSION_NAME}")
            putExtra(Intent.EXTRA_TEXT, "Écris ton message ici.\n\n" + details())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            val manager = context.getSystemService(ClipboardManager::class.java)
            manager.setPrimaryClip(ClipData.newPlainText("e-mail", EMAIL))
            Toast.makeText(context, "Aucune application e-mail. Adresse copiée.", Toast.LENGTH_LONG).show()
        }
    }

    fun whatsapp(context: Context) {
        val text = Uri.encode("Bonjour, j'utilise " + details() + ".\n")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$PHONE?text=$text")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "Impossible d'ouvrir WhatsApp.", Toast.LENGTH_LONG).show()
        }
    }
}
