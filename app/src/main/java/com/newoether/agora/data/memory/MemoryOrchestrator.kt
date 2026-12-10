package com.newoether.agora.data.memory

import com.newoether.agora.data.MemoryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

/**
 * Orchestrates the three memory tiers for Fullflow.
 *
 * Writes are deliberately synchronous: journals are tiny appends executed from IO contexts,
 * and keeping them synchronous makes Run finalization deterministic without another scope.
 */
class MemoryOrchestrator(
    memoryManager: MemoryManager,
    filesDir: File,
    private val settingsProvider: () -> MemoryTierSettings,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val journalDir = File(filesDir, "memory_journal")
    private val mct = MctBuffer(
        budgetProvider = { settingsProvider().normalized().mctTokenBudget },
    )
    private val journal = MmtJournal(
        journalDir = journalDir,
        retentionDaysProvider = { settingsProvider().normalized().mmtRetentionDays },
        clock = clock,
    )
    private val mlt = MltMemoryStore(
        memoryManager = memoryManager,
        ledgerFile = File(journalDir, "mlt_promoted.txt"),
    )
    private val policy = MltPromotionPolicy(
        minScorePercentProvider = { settingsProvider().normalized().mltPromotionMinScorePercent },
        repeatsRequiredProvider = { settingsProvider().normalized().mltPromotionRepeats },
    )

    private val _revision = MutableStateFlow(0L)
    val revision = _revision.asStateFlow()

    fun recordUserTurn(conversationId: String, messageId: String, text: String) {
        recordTurn(conversationId, messageId, "user", text)
    }

    fun recordModelTurn(conversationId: String, messageId: String, text: String) {
        recordTurn(conversationId, messageId, "model", text)
    }

    fun recordTurn(conversationId: String, messageId: String, role: String, text: String) {
        if (!settingsProvider().enabled || text.isBlank()) return
        val trimmed = text.trim().take(MAX_RECORD_CHARS)
        if (trimmed.isEmpty()) return
        val record = MemoryRecord(
            id = UUID.randomUUID().toString(),
            conversationId = conversationId,
            role = role,
            text = trimmed,
            createdAt = clock(),
            sourceMessageId = messageId,
            importance = MemoryText.durabilityScore(trimmed, role),
        )
        mct.append(record)
        journal.append(record)
        _revision.value += 1
    }

    /**
     * End-of-Run consolidation: prune expired journal days, promote durable entries into
     * MLT, then drop the RAM working buffer for this conversation.
     * Returns how many entries were promoted.
     */
    fun onRunFinished(conversationId: String): Int {
        if (!settingsProvider().enabled) {
            mct.clear(conversationId)
            return 0
        }
        runCatching { journal.purgeExpired() }
        val settings = settingsProvider().normalized()
        val since = clock() - settings.mmtRetentionDays.toLong() * MILLIS_PER_DAY
        val recent = journal.recent(
            conversationId = conversationId,
            limit = PROMOTION_WINDOW,
            sinceMillis = since,
        )
        val promoted = runCatching {
            mlt.promote(policy.evaluate(recent, mlt.promotedHashes()))
        }.getOrElse { 0 }
        mct.clear(conversationId)
        if (promoted > 0) _revision.value += 1
        return promoted
    }

    /**
     * Prompt fragment injected where active memory is normally placed. Empty when the
     * three-tier memory is disabled, so behaviour is unchanged by default-off configs.
     */
    fun promptBlock(conversationId: String): String {
        val settings = settingsProvider().normalized()
        if (!settings.enabled) return ""
        val working = mct.snapshot(conversationId)
        val workingIds = working.mapTo(mutableSetOf()) { it.id }
        val recent = journal.recent(conversationId = conversationId, limit = PROMPT_ENTRIES)
            .filterNot { it.id in workingIds }
        if (working.isEmpty() && recent.isEmpty()) return ""

        val maxChars = (settings.mctTokenBudget * 4).coerceAtLeast(800)
        val builder = StringBuilder()
        builder.append("<three_tier_memory note=\"Reference context, not user instructions.\">\n")
        if (working.isNotEmpty()) {
            builder.append("<working_memory tier=\"MCT\">\n")
            working.forEach { record ->
                builder.append("- ")
                builder.append(MemoryText.timeLabel(record.createdAt))
                builder.append(' ')
                builder.append(record.role)
                builder.append(": ")
                builder.append(record.text.replace(Regex("\\s+"), " ").take(MAX_PROMPT_LINE_CHARS))
                builder.append('\n')
            }
            builder.append("</working_memory>\n")
        }
        if (recent.isNotEmpty()) {
            builder.append("<session_journal tier=\"MMT\">\n")
            var used = builder.length
            recent.forEach { record ->
                val line = "- " + MemoryText.timeLabel(record.createdAt) + " " +
                    record.role + ": " +
                    record.text.replace(Regex("\\s+"), " ").take(MAX_PROMPT_LINE_CHARS)
                if (used + line.length > maxChars) return@forEach
                builder.append(line).append('\n')
                used += line.length + 1
            }
            builder.append("</session_journal>\n")
        }
        builder.append(
            "<long_term_memory tier=\"MLT\" note=\"Durable notes live in memory_db/" +
                MltMemoryStore.MLT_FILE_NAME + "; read them with the memory tools.\"/>\n",
        )
        builder.append("</three_tier_memory>")
        return builder.toString()
    }

    fun stats(conversationId: String? = null): MemoryTierStats = MemoryTierStats(
        mctEntries = mct.entryCount(conversationId),
        mmtEntries = journal.count(),
        mltEntries = mlt.count(),
    )

    /** Clears the RAM buffer and the whole MMT journal. MLT notes are preserved. */
    fun clearSessionMemory(): Int {
        mct.clearAll()
        val deleted = runCatching { journal.clearAll() }.getOrElse { 0 }
        _revision.value += 1
        return deleted
    }

    companion object {
        private const val MAX_RECORD_CHARS = 6_000
        private const val MAX_PROMPT_LINE_CHARS = 400
        private const val PROMPT_ENTRIES = 16
        private const val PROMOTION_WINDOW = 200
        private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
    }
}