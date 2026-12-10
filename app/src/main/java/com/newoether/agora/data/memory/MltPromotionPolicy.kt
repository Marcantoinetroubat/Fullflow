package com.newoether.agora.data.memory

/**
 * Decides which MMT journal entries deserve to become durable MLT notes.
 *
 * An entry is promoted when either:
 * - its heuristic durability score reaches the configured threshold, or
 * - its normalized content repeats in at least the configured number of other entries.
 *
 * Promoted entries are deduplicated by normalized text; the caller owns the promoted ledger.
 */
class MltPromotionPolicy(
    private val minScorePercentProvider: () -> Int,
    private val repeatsRequiredProvider: () -> Int,
) {
    data class Candidate(
        val record: MemoryRecord,
        val score: Int,
        val repeats: Int,
    )

    fun evaluate(
        records: List<MemoryRecord>,
        alreadyPromoted: Set<String> = emptySet(),
    ): List<Candidate> {
        if (records.isEmpty()) return emptyList()
        val minScore = minScorePercentProvider().coerceIn(0, 100)
        val repeatsRequired = repeatsRequiredProvider().coerceAtLeast(1)
        val tokensById = records.associate { it.id to MemoryText.normalizedTokens(it.text) }
        val seenTexts = mutableSetOf<String>()
        val selectedTokens = mutableListOf<Set<String>>()
        return records
            .asSequence()
            .filter { it.role != "system" && it.text.length >= MIN_CANDIDATE_LENGTH }
            .mapNotNull { record ->
                val normalized = MemoryText.normalizedTokens(record.text)
                if (normalized.isEmpty()) return@mapNotNull null
                val repeats = records.count { other ->
                    other.id != record.id &&
                        matches(normalized, tokensById[other.id].orEmpty())
                }
                val score = MemoryText.durabilityScore(record.text, record.role)
                val durable = score >= minScore || repeats + 1 >= repeatsRequired
                if (!durable) return@mapNotNull null
                if (!seenTexts.add(MemoryText.promotionHash(record.text))) return@mapNotNull null
                if (MemoryText.promotionHash(record.text) in alreadyPromoted) return@mapNotNull null
                if (selectedTokens.any { matches(it, normalized) }) return@mapNotNull null
                selectedTokens += normalized
                Candidate(record = record, score = score, repeats = repeats)
            }
            .sortedByDescending { it.score }
            .toList()
    }

    private fun matches(a: Set<String>, b: Set<String>): Boolean =
        MemoryText.jaccard(a, b) >= SIMILARITY_THRESHOLD

    companion object {
        const val MIN_CANDIDATE_LENGTH = 24
        const val SIMILARITY_THRESHOLD = 0.6
    }
}