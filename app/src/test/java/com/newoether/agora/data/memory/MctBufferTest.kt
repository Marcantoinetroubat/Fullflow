package com.newoether.agora.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MctBufferTest {
    private fun record(
        id: String,
        conversation: String = "c1",
        text: String,
        importance: Int = 10,
        createdAt: Long = 1L,
    ) = MemoryRecord(
        id = id,
        conversationId = conversation,
        role = "user",
        text = text,
        createdAt = createdAt,
        importance = importance,
    )

    @Test
    fun `budget keeps high importance entries and drops the least valuable`() {
        val buffer = MctBuffer(budgetProvider = { 20 })
        buffer.append(record("low", text = "x".repeat(60), importance = 0, createdAt = 1))
        buffer.append(record("high", text = "y".repeat(20), importance = 90, createdAt = 2))

        val snapshot = buffer.snapshot("c1")

        assertTrue(snapshot.any { it.id == "high" })
        assertTrue(snapshot.sumOf { MemoryText.estimateTokens(it.text) } <= 20)
    }

    @Test
    fun `conversation count is capped by least recently used`() {
        val buffer = MctBuffer(budgetProvider = { 1_000 }, maxConversations = 2)
        buffer.append(record("a", conversation = "c1", text = "one"))
        buffer.append(record("b", conversation = "c2", text = "two"))
        buffer.snapshot("c1")
        buffer.append(record("c", conversation = "c3", text = "three"))

        assertEquals(0, buffer.entryCount("c2"))
        assertEquals(1, buffer.entryCount("c1"))
        assertEquals(1, buffer.entryCount("c3"))
    }

    @Test
    fun `clear only removes the requested conversation`() {
        val buffer = MctBuffer(budgetProvider = { 1_000 })
        buffer.append(record("a", conversation = "c1", text = "one"))
        buffer.append(record("b", conversation = "c2", text = "two"))

        buffer.clear("c1")

        assertEquals(0, buffer.entryCount("c1"))
        assertEquals(1, buffer.entryCount("c2"))
    }
}