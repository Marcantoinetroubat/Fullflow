package com.newoether.agora.data.memory

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Deterministic text helpers shared by the three memory tiers (no Android dependency). */
internal object MemoryText {
    private val STOPWORDS = setOf(
        "avec", "dans", "pour", "pour", "sans", "sont", "cette", "comme", "plus", "mais",
        "vous", "nous", "elle", "ils", "elles", "leur", "leurs", "être", "avoir", "fait",
        "faire", "tout", "tous", "toute", "toutes", "peut", "donc", "alors", "aussi",
        "that", "this", "with", "from", "have", "will", "your", "you", "they", "them",
        "their", "there", "what", "when", "which", "were", "been", "would", "could",
        "should", "about", "into", "than", "then", "also", "just", "very", "some",
    )

    /** Cheap token estimate used for the MCT budget. */
    fun estimateTokens(text: String): Int = ((text.length + 3) / 4).coerceAtLeast(1)

    fun normalizedTokens(text: String): Set<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .asSequence()
            .filter { it.length >= 4 && it !in STOPWORDS }
            .toSet()

    fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.count { it in b }
        val union = a.size + b.size - intersection
        return if (union == 0) 0.0 else intersection.toDouble() / union
    }

    private val DURABILITY_MARKERS = listOf(
        "remember", "always", "never", "prefer", "favourite", "favorite", "my name",
        "i am", "i'm", "default", "important", "note that", "from now on", "keep in mind",
        "souviens", "rappelle", "toujours", "jamais", "préfère", "prefere", "je m'appelle",
        "mon nom", "à retenir", "a retenir", "retiens", "désormais", "desormais",
        "important", "par défaut", "par defaut",
    )

    /** Heuristic durability 0..100: explicit intent markers, digits and substance. */
    fun durabilityScore(text: String, role: String = "user"): Int {
        val lower = text.lowercase(Locale.ROOT)
        var score = 15
        var markers = 0
        DURABILITY_MARKERS.forEach { marker ->
            if (lower.contains(marker) && markers < 3) {
                markers += 1
                score += 20
            }
        }
        if (lower.any(Char::isDigit)) score += 5
        if (text.length >= 140) score += 10
        if (text.length < 24) score -= 15
        if (role == "system") score -= 10
        if (role == "model") score -= 5
        return score.coerceIn(0, 100)
    }

    /** Stable content fingerprint used to avoid promoting the same note twice. */
    fun promotionHash(text: String): String {
        val normalized = text.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun utcFormatter(pattern: String): SimpleDateFormat =
        SimpleDateFormat(pattern, Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    fun dayKey(epochMillis: Long): String =
        utcFormatter("yyyy-MM-dd").format(Date(epochMillis))

    fun timeLabel(epochMillis: Long): String =
        utcFormatter("MM-dd HH:mm").format(Date(epochMillis))
}