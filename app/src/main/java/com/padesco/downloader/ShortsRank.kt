package com.padesco.downloader

object ShortsRank {
    private val stop = setOf(
        "avec", "dans", "pour", "plus", "tout", "tous", "cette", "comme", "mais", "sans", "very", "with", "from", "that",
        "this", "have", "what", "your", "short", "shorts", "video", "vidéo", "videos", "vidéos", "officiel", "official",
        "part", "live", "full", "best", "les", "des", "une", "est", "pas", "sur", "que", "qui"
    )

    fun words(title: String): List<String> =
        title.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 4 && it !in stop && !it.all { c -> c.isDigit() } }
            .distinct()
            .take(8)

    fun creator(note: String): String? =
        note.split(" · ").drop(2).joinToString(" · ").trim().lowercase().takeIf { it.length >= 2 }

    fun affinity(weights: Map<String, Double>, words: List<String>, creator: String?): Double {
        var sum = 0.0
        words.forEach { sum += weights["w:$it"] ?: 0.0 }
        if (creator != null) sum += weights["c:$creator"] ?: 0.0
        return 0.5 + 0.5 * Math.tanh(sum / 8.0)
    }

    fun popularity(views: Long, top: Long): Double =
        if (views < 0L || top <= 0L) 0.3 else (Math.log10(views + 1.0) / Math.log10(top + 1.0)).coerceIn(0.0, 1.0)

    fun ageDays(date: String): Double? {
        val text = date.lowercase()
        if (text.contains("aujourd")) return 0.5
        val found = Regex("il y a (\\d+)\\s*(min|jours?|semaines?|mois|ans?|h|s)\\b").find(text) ?: return null
        val count = found.groupValues[1].toDoubleOrNull() ?: return null
        val unit = found.groupValues[2]
        return when {
            unit == "s" -> count / 86400.0
            unit == "min" -> count / 1440.0
            unit == "h" -> count / 24.0
            unit.startsWith("jour") -> count
            unit.startsWith("semaine") -> count * 7.0
            unit == "mois" -> count * 30.0
            else -> count * 365.0
        }
    }

    fun freshness(days: Double?): Double = if (days == null) 0.5 else 1.0 / (1.0 + days / 30.0)

    fun score(affinity: Double, popularity: Double, freshness: Double, luck: Double): Double =
        0.5 * affinity + 0.25 * popularity + 0.15 * freshness + 0.10 * luck

    fun spread(creators: List<String?>): List<Int> {
        val remaining = creators.indices.toMutableList()
        val placed = ArrayList<Int>()
        while (remaining.isNotEmpty()) {
            val pick = remaining.firstOrNull { index ->
                val name = creators[index]
                name == null || placed.takeLast(9).count { creators[it] == name } < 2
            } ?: remaining.first()
            remaining.remove(pick)
            placed.add(pick)
        }
        return placed
    }

    fun points(fraction: Float, completed: Boolean, seconds: Double): Double = when {
        completed || fraction >= 0.9f -> 1.5
        fraction >= 0.5f -> 0.5
        seconds < 2.0 -> -1.0
        else -> 0.0
    }

    fun decay(weights: Map<String, Double>, factor: Double): Map<String, Double> =
        weights.mapValues { it.value * factor }.filter { Math.abs(it.value) >= 0.05 }

    fun profileIndex(k: Int): Boolean = k % 10 < 7

    fun profileSlot(k: Int): Int = (k / 10) * 7 + (k % 10)

    fun discoverySlot(k: Int): Int = (k / 10) * 3 + (k % 10 - 7)
}
