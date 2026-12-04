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
        "lien" to "Lien détecté.",
        "analyse" to "Analyse terminée. Choisis ton format.",
        "debut" to "Téléchargement lancé.",
        "fin" to "C'est prêt ! Ton fichier est dans Mes fichiers.",
        "echec" to "Le téléchargement a échoué. Tu peux réessayer."
    )

    fun link(context: Context, url: String) {
        val key = "lien_" + siteName(url).lowercase()
        say(context, if (phrases.containsKey(key)) key else "lien")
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
