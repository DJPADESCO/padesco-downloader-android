package com.padesco.downloader

object Meter {
    @Volatile
    var received = 0L

    @Volatile
    var total = 0L

    @Volatile
    var percent = 0f

    @Volatile
    var parts: List<Float> = emptyList()

    private val reading = Regex("([0-9.]+)([KMG]?i?B)/([0-9.]+)([KMG]?i?B)\\((\\d+)%\\)")
    private val plain = Regex("\\[download\\]\\s+([0-9.]+)%")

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
        val match = reading.find(line)
        if (match != null) {
            val (a, au, b, bu, p) = match.destructured
            received = bytes(a, au)
            total = bytes(b, bu)
            percent = p.toFloat()
            return
        }
        val value = plain.find(line)?.groupValues?.get(1)?.toFloatOrNull()
        if (value != null) percent = value else if (fallback > 0f) percent = fallback
    }

    fun set(done: Long, size: Long, split: List<Float>) {
        received = done
        total = size
        percent = if (size > 0) done * 100f / size else 0f
        parts = split
    }
}
