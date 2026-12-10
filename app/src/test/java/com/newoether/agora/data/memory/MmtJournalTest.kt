package com.newoether.agora.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MmtJournalTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private var now = 1_700_000_000_000L

    private fun record(id: String, conversation: String = "c1", createdAt: Long = now) =
        MemoryRecord(
            id = id,
            conversationId = conversation,
            role = "user",
            text = "content $id",
            createdAt = createdAt,
        )

    private fun journal(retentionDays: Int = 30) = MmtJournal(
        journalDir = File(temporaryFolder.root, "memory_journal"),
        retentionDaysProvider = { retentionDays },
        clock = { now },
    )

    @Test
    fun `appends are durable and readable newest first`() {
        val journal = journal()
        journal.append(record("first", createdAt = now - 1_000))
        journal.append(record("second", createdAt = now))

        val recent = journal.recent(limit = 10)

        assertEquals(listOf("second", "first"), recent.map { it.id })
        assertEquals(2, journal.count())
    }

    @Test
    fun `recent filters by conversation and time window`() {
        val journal = journal()
        journal.append(record("mine", conversation = "c1", createdAt = now))
        journal.append(record("other", conversation = "c2", createdAt = now))
        journal.append(record("old", conversation = "c1", createdAt = now - 40L * 24 * 60 * 60 * 1000))

        val recent = journal.recent(conversationId = "c1", limit = 10, sinceMillis = now - 1_000)

        assertEquals(listOf("mine"), recent.map { it.id })
    }

    @Test
    fun `purge removes days older than retention but keeps today`() {
        val journal = journal(retentionDays = 3)
        journal.append(record("today", createdAt = now))
        val old = now - 10L * 24 * 60 * 60 * 1000
        journal.append(record("old", createdAt = old))

        journal.purgeExpired()

        assertEquals(1, journal.count())
        assertTrue(File(temporaryFolder.root, "memory_journal").listFiles().orEmpty().none { it.name == "${MemoryText.dayKey(old)}.jsonl" })
    }

    @Test
    fun `blank text is ignored`() {
        val journal = journal()
        assertFalse(journal.append(record("blank").copy(text = "   ")))
        assertEquals(0, journal.count())
    }

    @Test
    fun `clear removes every journal day`() {
        val journal = journal()
        journal.append(record("a", createdAt = now))
        journal.append(record("b", createdAt = now - 24L * 60 * 60 * 1000))

        journal.clearAll()

        assertEquals(0, journal.count())
    }
}