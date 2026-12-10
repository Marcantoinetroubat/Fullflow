package com.newoether.agora.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MltPromotionPolicyTest {
    private fun record(id: String, text: String, role: String = "user") = MemoryRecord(
        id = id,
        conversationId = "c1",
        role = role,
        text = text,
        createdAt = 1L,
        importance = 0,
    )

    @Test
    fun `explicit durable instruction is promoted by score`() {
        val policy = MltPromotionPolicy({ 60 }, { 5 })
        val candidates = policy.evaluate(
            listOf(
                record(
                    "1",
                    "Always remember: my name is Marc and I prefer French by default for every reply in this project.",
                ),
            ),
        )

        assertEquals(1, candidates.size)
        assertTrue(candidates.first().score >= 60)
    }

    @Test
    fun `repeated content is promoted even without markers`() {
        val policy = MltPromotionPolicy({ 100 }, { 2 })
        val text = "The production deployment runs PostgreSQL 16 on the eu-west cluster."
        val candidates = policy.evaluate(
            listOf(record("1", text), record("2", "$text Confirmed.")),
        )

        assertEquals(1, candidates.size)
        assertEquals(1, candidates.first().repeats)
    }

    @Test
    fun `trivial chatter and already promoted content are skipped`() {
        val policy = MltPromotionPolicy({ 40 }, { 2 })
        val trivial = record("1", "ok thanks")
        val durable = record("2", "Remember the invoice portal uses Single Sign-On with SAML.")
        val hash = MemoryText.promotionHash(durable.text)

        val candidates = policy.evaluate(listOf(trivial, durable), setOf(hash))

        assertTrue(candidates.isEmpty())
    }

    @Test
    fun `duplicate durable notes yield one candidate`() {
        val policy = MltPromotionPolicy({ 30 }, { 2 })
        val text = "Remember this account is billed annually every March."

        val candidates = policy.evaluate(listOf(record("1", text), record("2", text)))

        assertEquals(1, candidates.size)
    }
}