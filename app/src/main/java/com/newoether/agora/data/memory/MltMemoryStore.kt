package com.newoether.agora.data.memory

import com.newoether.agora.data.MemoryManager
import java.io.File

/**
 * MLT — durable long-term notes.
 *
 * Promoted journal entries are appended to a single Markdown file inside the existing
 * memory database, so they are immediately readable by the memory tools and visible in
 * Settings → Memory. A side ledger prevents promoting the same content twice.
 */
class MltMemoryStore(
    private val memoryManager: MemoryManager,
    ledgerFile: File,
) {
    private val ledger = PromotionLedger(ledgerFile)

    @Synchronized
    fun promotedHashes(): Set<String> = ledger.read()

    @Synchronized
    fun promote(candidates: List<MltPromotionPolicy.Candidate>): Int {
        if (candidates.isEmpty()) return 0
        val already = ledger.read()
        val accepted = candidates.filter { MemoryText.promotionHash(it.record.text) !in already }
        if (accepted.isEmpty()) return 0

        val existing = readMltFile()
        val addition = buildString {
            accepted.forEach { candidate ->
                val record = candidate.record
                val text = record.text.replace(Regex("\\s+"), " ").trim()
                append("- ")
                append(MemoryText.dayKey(record.createdAt))
                append(" [")
                append(record.role)
                append("] ")
                append(text)
                append('\n')
            }
        }
        val updated = if (existing.isBlank()) {
            "$MLT_HEADER\n$addition"
        } else {
            existing.trimEnd() + "\n" + addition
        }
        writeMltFile(updated)
        ledger.append(accepted.map { MemoryText.promotionHash(it.record.text) })
        return accepted.size
    }

    @Synchronized
    fun count(): Int =
        readMltFile().lineSequence().count { it.startsWith("- ") }

    private fun readMltFile(): String = runCatching {
        if (memoryManager.listFiles().any { it.name == MLT_FILE_NAME }) {
            memoryManager.readFile(MLT_FILE_NAME)
        } else {
            ""
        }
    }.getOrElse { "" }

    private fun writeMltFile(content: String) {
        val exists = runCatching { memoryManager.listFiles().any { it.name == MLT_FILE_NAME } }
            .getOrElse { false }
        if (exists) {
            memoryManager.editFile(name = MLT_FILE_NAME, content = content)
        } else {
            memoryManager.createFile(
                name = MLT_FILE_NAME,
                content = content,
                description = "Long-term memories promoted from the session journal (MLT).",
            )
        }
    }

    companion object {
        const val MLT_FILE_NAME = "long_term_memory.md"
        private const val MLT_HEADER =
            "# Long-term memory\n\nPromoted by Fullflow from the MMT session journal. " +
                "Edit or delete entries freely."
    }
}

/** Newline-delimited set of promoted content hashes. */
private class PromotionLedger(private val file: File) {
    @Synchronized
    fun read(): Set<String> = runCatching {
        if (!file.exists()) emptySet()
        else file.readLines().filter { it.isNotBlank() }.toSet()
    }.getOrElse { emptySet() }

    @Synchronized
    fun append(hashes: List<String>) {
        if (hashes.isEmpty()) return
        runCatching {
            file.parentFile?.mkdirs()
            file.appendText(hashes.joinToString("\n") + "\n")
        }
    }
}