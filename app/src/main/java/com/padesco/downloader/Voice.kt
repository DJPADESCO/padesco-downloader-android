package com.padesco.downloader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import java.util.Locale

object Voice {
    @Volatile
    var enabled = true

    private var player: MediaPlayer? = null
    private var speech: TextToSpeech? = null

    private val phrases = mapOf(
        "lien_youtube" to "Lien YouTube détecté.",
        "lien_tiktok" to "Lien TikTok détecté.",
        "lien_facebook" to "Lien Facebook détecté.",
        "lien_instagram" to "Lien Instagram détecté.",
        "lien_x" to "Lien X détecté.",
        "lien_dailymotion" to "Lien Dailymotion détecté.",
        "lien_vimeo" to "Lien Vimeo détecté.",
        "lien_soundcloud" to "Lien SoundCloud détecté.",
        "inconnu" to "Nouveau site détecté. Je vérifie si je peux le télécharger.",
        "analyse" to "Analyse terminée. Choisis ton format.",
        "reco" to "Analyse terminée. Je te recommande le format affiché en premier.",
        "tel_480" to "Ton téléphone est d'entrée de gamme. Je te recommande la vidéo en 480 p.",
        "tel_720" to "Ton téléphone est de milieu de gamme. Je te recommande la vidéo en 720 p.",
        "tel_1080" to "Ton téléphone est de haut de gamme. Je te recommande la vidéo en 1080 p.",
        "choix_360" to "Tu as choisi la vidéo en 360 p.",
        "choix_480" to "Tu as choisi la vidéo en 480 p.",
        "choix_720" to "Tu as choisi la vidéo en 720 p.",
        "choix_1080" to "Tu as choisi la vidéo en 1080 p.",
        "choix_mp3" to "Tu as choisi l'audio M P 3.",
        "choix_m4a" to "Tu as choisi l'audio M 4 A.",
        "choix" to "Format sélectionné.",
        "playlist" to "Playlist détectée. Choisis les éléments.",
        "fichier" to "Fichier détecté. Tu peux le télécharger.",
        "bienvenue" to "Bienvenue dans P D L. Colle un lien, je m'occupe du reste.",
        "debut" to "Téléchargement lancé.",
        "fin" to "C'est prêt ! Ton fichier est dans Mes fichiers.",
        "echec" to "Le téléchargement a échoué. Tu peux réessayer."
    )

    fun link(context: Context, url: String) {
        val key = "lien_" + siteName(url).lowercase()
        say(context, if (phrases.containsKey(key)) key else "inconnu")
    }

    @Synchronized
    fun say(context: Context, key: String) {
        if (!enabled) return
        val app = context.applicationContext
        if (app.getSystemService(AudioManager::class.java)?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        stop()
        try {
            app.assets.openFd("voix/$key.mp3").use { file ->
                player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setDataSource(file.fileDescriptor, file.startOffset, file.length)
                    setOnCompletionListener {
                        it.release()
                        if (player === it) player = null
                    }
                    prepare()
                    start()
                }
            }
        } catch (e: Exception) {
            fallback(app, phrases[key] ?: return)
        }
    }

    private fun fallback(context: Context, text: String) {
        val ready = speech
        if (ready != null) {
            ready.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pdl")
            return
        }
        speech = TextToSpeech(context) { status ->
            val engine = speech
            if (status == TextToSpeech.SUCCESS && engine != null) {
                engine.language = Locale.FRANCE
                try {
                    engine.voices
                        ?.filter { it.locale.language == "fr" && !it.isNetworkConnectionRequired }
                        ?.maxByOrNull { it.quality }
                        ?.let { engine.voice = it }
                } catch (e: Exception) {
                    engine.language = Locale.FRANCE
                }
                engine.setPitch(1.05f)
                engine.setSpeechRate(1.0f)
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pdl")
            } else {
                speech = null
            }
        }
    }

    private fun stop() {
        try {
            player?.release()
        } catch (e: Exception) {
            player = null
        }
        player = null
        speech?.stop()
    }
}
