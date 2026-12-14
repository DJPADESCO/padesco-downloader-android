package com.padesco.downloader

import com.yausername.youtubedl_android.YoutubeDL
import java.util.concurrent.ConcurrentHashMap

private val readingPattern = Regex("([0-9.]+)([KMG]?i?B)/([0-9.]+)([KMG]?i?B)\\((\\d+)%\\)")
private val plainPattern = Regex("\\[download\\]\\s+([0-9.]+)%")

class JobMeter {
    @Volatile
    var received = 0L

    @Volatile
    var total = 0L

    @Volatile
    var percent = 0f

    @Volatile
    var parts: List<Float> = emptyList()

    @Volatile
    var processId: String? = null

    fun reset() {
        received = 0L
        total = 0L
        percent = 0f
        parts = emptyList()
    }

    private fun bytes(value: String, unit: String): Long {
        val factor = when (unit.first()) {
            'K' -> 1024.0
            'M' -> 1048576.0
            'G' -> 1073741824.0
            else -> 1.0
        }
        return ((value.toDoubleOrNull() ?: 0.0) * factor).toLong()
    }

    fun read(line: String, fallback: Float) {
        val match = readingPattern.find(line)
        if (match != null) {
            val (a, au, b, bu, p) = match.destructured
            received = bytes(a, au)
            total = bytes(b, bu)
            percent = p.toFloat()
            return
        }
        val value = plainPattern.find(line)?.groupValues?.get(1)?.toFloatOrNull()
        if (value != null) percent = value else if (fallback > 0f) percent = fallback
    }

    fun set(done: Long, size: Long, split: List<Float>) {
        received = done
        total = size
        percent = if (size > 0) done * 100f / size else 0f
        parts = split
    }

    fun cancelProcess() {
        val id = processId ?: return
        try {
            YoutubeDL.getInstance().destroyProcessById(id)
        } catch (e: Exception) {
        }
    }
}

object Meter {
    private val local = ThreadLocal<JobMeter>()
    private val fallback = JobMeter()
    private val active = ConcurrentHashMap.newKeySet<JobMeter>()

    val current: JobMeter
        get() = local.get() ?: fallback

    fun bind(meter: JobMeter) {
        local.set(meter)
        active.add(meter)
    }

    fun unbind() {
        local.get()?.let { active.remove(it) }
        local.remove()
    }

    fun cancelAll() {
        active.forEach { it.cancelProcess() }
    }

    val received: Long
        get() = current.received

    val total: Long
        get() = current.total

    var percent: Float
        get() = current.percent
        set(value) {
            current.percent = value
        }

    val parts: List<Float>
        get() = current.parts

    fun reset() = current.reset()

    fun read(line: String, fallbackPercent: Float) = current.read(line, fallbackPercent)

    fun set(done: Long, size: Long, split: List<Float>) = current.set(done, size, split)
}
