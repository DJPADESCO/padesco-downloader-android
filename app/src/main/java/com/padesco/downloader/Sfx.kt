package com.padesco.downloader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool

object Sfx {
    @Volatile
    var enabled = true

    private var pool: SoundPool? = null
    private var manager: AudioManager? = null
    private val ids = HashMap<String, Int>()

    fun init(context: Context) {
        enabled = context.getSharedPreferences("padesco", Context.MODE_PRIVATE).getBoolean("fx", true)
        if (pool != null) return
        val app = context.applicationContext
        manager = app.getSystemService(AudioManager::class.java)
        val built = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        listOf("intro", "fly", "scan", "found", "formats", "dive", "done").forEach { name ->
            try {
                app.assets.openFd("fx/$name.wav").use { ids[name] = built.load(it, 1) }
            } catch (e: Exception) {
                ids.remove(name)
            }
        }
        pool = built
    }

    fun play(name: String) {
        if (!enabled || !Voice.visible) return
        if (manager?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        ids[name]?.let { pool?.play(it, 0.6f, 0.6f, 1, 0, 1f) }
    }

    fun pause() {
        pool?.autoPause()
    }
}
