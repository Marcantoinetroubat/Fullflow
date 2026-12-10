package com.newoether.agora.data.memory

import android.content.Context
import com.newoether.agora.data.MemoryManager
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MemoryOrchestratorTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private var now = 1_700_000_000_000L
    private val durableText =
        "Always remember: my name is Marc and I prefer French by default for every reply in this project."

    private fun newOrchestrator(
        settings: MemoryTierSettings = MemoryTierSettings(),
        filesDir: File,
    ): MemoryOrchestrator {
        val context = mockk<Context>()
        every { context.filesDir } returns filesDir
        return MemoryOrchestrator(
            memoryManager = MemoryManager(context),
            filesDir = filesDir,
            settingsProvider = { settings },
            clock = { now },
        )
    }

    @Test
    fun `turns feed the prompt block and a finished run promotes into MLT`() {
        val filesDir = temporaryFolder.newFolder("files")
        val orchestrator = newOrchestrator(filesDir = filesDir)

        orchestrator.recordUserTurn("c1", "m1", "Hello there, how are you?")
        orchestrator.recordModelTurn("c1", "m2", durableText)

        val liveBlock = orchestrator.promptBlock("c1")
        assertTrue(liveBlock.contains("<working_memory tier=\"MCT\">"))

        val promoted = orchestrator.onRunFinished("c1")

        assertEquals(1, promoted)
        assertTrue(File(filesDir, "memory_db/long_term_memory.md").exists())
        val afterRun = orchestrator.promptBlock("c1")
        assertFalse(afterRun.contains("<working_memory tier=\"MCT\">"))
        assertTrue(afterRun.contains("<session_journal tier=\"MMT\">"))
        assertEquals(1, orchestrator.stats("c1").mltEntries)
    }

    @Test
    fun `promotion is idempotent across runs`() {
        val filesDir = temporaryFolder.newFolder("files")
        val orchestrator = newOrchestrator(filesDir = filesDir)

        orchestrator.recordModelTurn("c1", "m1", durableText)
        assertEquals(1, orchestrator.onRunFinished("c1"))
        val mltFile = File(filesDir, "memory_db/long_term_memory.md")
        val firstContent = mltFile.readText()

        orchestrator.recordModelTurn("c1", "m2", durableText)
        assertEquals(0, orchestrator.onRunFinished("c1"))

        assertEquals(firstContent, mltFile.readText())
    }

    @Test
    fun `clearing the session keeps durable MLT notes`() {
        val filesDir = temporaryFolder.newFolder("files")
        val orchestrator = newOrchestrator(filesDir = filesDir)
        orchestrator.recordModelTurn("c1", "m1", durableText)
        orchestrator.onRunFinished("c1")
        orchestrator.recordUserTurn("c1", "m2", "A fresh session turn")

        orchestrator.clearSessionMemory()

        val stats = orchestrator.stats("c1")
        assertEquals(0, stats.mctEntries)
        assertEquals(0, stats.mmtEntries)
        assertEquals(1, stats.mltEntries)
        assertTrue(File(filesDir, "memory_db/long_term_memory.md").exists())
    }

    @Test
    fun `disabled tiers never journal or inject`() {
        val filesDir = temporaryFolder.newFolder("files")
        val orchestrator = newOrchestrator(
            settings = MemoryTierSettings(enabled = false),
            filesDir = filesDir,
        )

        orchestrator.recordUserTurn("c1", "m1", durableText)

        assertEquals("", orchestrator.promptBlock("c1"))
        assertEquals(0, orchestrator.stats("c1").mmtEntries)
        assertEquals(0, orchestrator.onRunFinished("c1"))
    }
}