package com.newoether.agora.data.memory

import kotlinx.serialization.Serializable

/**
 * The three memory tiers of Fullflow.
 *
 * - [MCT] working memory: RAM only, bounded by a token budget, scoped to one Run.
 * - [MMT] mid-term memory: one append-only JSONL journal per UTC day on disk.
 * - [MLT] long-term memory: durable Markdown notes inside the memory database.
 */
enum class MemoryTier {
    MCT,
    MMT,
    MLT,
}

/** Runtime configuration read from the settings repository on every use. */
data class MemoryTierSettings(
    val enabled: Boolean = true,
    val mctTokenBudget: Int = DEFAULT_MCT_TOKEN_BUDGET,
    val mmtRetentionDays: Int = DEFAULT_MMT_RETENTION_DAYS,
    val mltPromotionMinScorePercent: Int = DEFAULT_MLT_MIN_SCORE_PERCENT,
    val mltPromotionRepeats: Int = DEFAULT_MLT_PROMOTION_REPEATS,
) {
    fun normalized(): MemoryTierSettings = copy(
        mctTokenBudget = mctTokenBudget.coerceIn(MIN_MCT_TOKEN_BUDGET, MAX_MCT_TOKEN_BUDGET),
        mmtRetentionDays = mmtRetentionDays.coerceIn(MIN_MMT_RETENTION_DAYS, MAX_MMT_RETENTION_DAYS),
        mltPromotionMinScorePercent = mltPromotionMinScorePercent.coerceIn(0, 100),
        mltPromotionRepeats = mltPromotionRepeats.coerceIn(MIN_PROMOTION_REPEATS, MAX_PROMOTION_REPEATS),
    )

    companion object {
        const val DEFAULT_MCT_TOKEN_BUDGET = 600
        const val DEFAULT_MMT_RETENTION_DAYS = 30
        const val DEFAULT_MLT_MIN_SCORE_PERCENT = 60
        const val DEFAULT_MLT_PROMOTION_REPEATS = 2

        const val MIN_MCT_TOKEN_BUDGET = 100
        const val MAX_MCT_TOKEN_BUDGET = 4_000
        const val MIN_MMT_RETENTION_DAYS = 1
        const val MAX_MMT_RETENTION_DAYS = 365
        const val MIN_PROMOTION_REPEATS = 1
        const val MAX_PROMOTION_REPEATS = 10
    }
}

/** One journaled conversational turn, shared by all three tiers. */
@Serializable
data class MemoryRecord(
    val id: String,
    val conversationId: String,
    /** `user`, `model` or `system`. */
    val role: String,
    val text: String,
    val createdAt: Long,
    val sourceMessageId: String? = null,
    /** Heuristic 0..100 durability score; drives MCT eviction and MLT promotion. */
    val importance: Int = 0,
)

data class MemoryTierStats(
    val mctEntries: Int = 0,
    val mmtEntries: Int = 0,
    val mltEntries: Int = 0,
)