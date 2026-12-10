package com.newoether.agora.data.memory

/**
 * MCT — working memory kept in RAM only.
 *
 * One bounded buffer per conversation, evicted least-important-oldest first, with a small
 * LRU cap over conversations so concurrent foreground/automation runs cannot grow the heap
 * without bound. The buffer is cleared when a Run finishes; the durable counterpart is the
 * [MmtJournal].
 */
class MctBuffer(
    private val budgetProvider: () -> Int,
    private val maxConversations: Int = 4,
) {
    private val conversations = LinkedHashMap<String, MutableList<MemoryRecord>>()

    @Synchronized
    fun append(record: MemoryRecord) {
        val entries = conversations.remove(record.conversationId)?.also { conversations[record.conversationId] = it }
            ?: mutableListOf<MemoryRecord>().also { conversations[record.conversationId] = it }
        entries += record
        trimToBudget(entries)
        while (conversations.size > maxConversations) {
            val eldest = conversations.keys.first()
            conversations.remove(eldest)
        }
    }

    @Synchronized
    fun snapshot(conversationId: String): List<MemoryRecord> {
        val entries = conversations.remove(conversationId) ?: return emptyList()
        conversations[conversationId] = entries
        return entries.toList()
    }

    @Synchronized
    fun entryCount(conversationId: String? = null): Int =
        if (conversationId == null) conversations.values.sumOf { it.size }
        else conversations[conversationId]?.size ?: 0

    @Synchronized
    fun clear(conversationId: String) {
        conversations.remove(conversationId)
    }

    @Synchronized
    fun clearAll() {
        conversations.clear()
    }

    private fun trimToBudget(entries: MutableList<MemoryRecord>) {
        val budget = budgetProvider().coerceAtLeast(1)
        var tokens = entries.sumOf { MemoryText.estimateTokens(it.text) }
        while (tokens > budget && entries.size > 1) {
            val victim = entries.withIndex().minWithOrNull(
                compareBy<IndexedValue<MemoryRecord>> { it.value.importance }
                    .thenBy { it.value.createdAt },
            ) ?: break
            tokens -= MemoryText.estimateTokens(victim.value.text)
            entries.removeAt(victim.index)
        }
        if (entries.size == 1 && MemoryText.estimateTokens(entries.first().text) > budget) {
            val only = entries.first()
            val trimmed = only.text.take((budget * 4).coerceAtLeast(32))
            entries[0] = only.copy(text = trimmed)
        }
    }
}