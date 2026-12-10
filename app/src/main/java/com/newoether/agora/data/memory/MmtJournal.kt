package com.newoether.agora.data.memory

import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * MMT — durable mid-term journal.
 *
 * One append-only JSONL file per UTC day under `filesDir/memory_journal`.
 * Records survive process death and are pruned after the configured retention window.
 */
class MmtJournal(
    private val journalDir: File,
    private val retentionDaysProvider: () -> Int,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun append(record: MemoryRecord): Boolean {
        if (record.text.isBlank()) return false
        return runCatching {
            journalDir.mkdirs()
            val file = File(journalDir, "${MemoryText.dayKey(record.createdAt)}.jsonl")
            file.appendText(json.encodeToString(MemoryRecord.serializer(), record) + "\n")
            true
        }.getOrElse { false }
    }

    @Synchronized
    fun purgeExpired() {
        val retention = retentionDaysProvider().coerceAtLeast(1)
        val cutoff = MemoryText.dayKey(clock() - retention.toLong() * MILLIS_PER_DAY)
        journalDir.listFiles { file -> file.extension == "jsonl" }.orEmpty().forEach { file ->
            val day = file.nameWithoutExtension
            if (day < cutoff && !file.delete()) {
                throw IOException("Unable to delete expired journal ${file.name}")
            }
        }
    }

    /** Newest records first, optionally restricted to one conversation. */
    @Synchronized
    fun recent(
        conversationId: String? = null,
        limit: Int = DEFAULT_QUERY_LIMIT,
        sinceMillis: Long? = null,
    ): List<MemoryRecord> {
        if (limit <= 0 || !journalDir.exists()) return emptyList()
        val bounded = limit.coerceAtMost(MAX_QUERY_LIMIT)
        val records = mutableListOf<MemoryRecord>()
        val files = journalDir.listFiles { file -> file.extension == "jsonl" }
            .orEmpty()
            .sortedByDescending { it.nameWithoutExtension }
        for (file in files) {
            tailLines(file, MAX_TAIL_BYTES).forEach { line ->
                val record = runCatching {
                    json.decodeFromString(MemoryRecord.serializer(), line)
                }.getOrNull() ?: return@forEach
                if (conversationId != null && record.conversationId != conversationId) return@forEach
                if (sinceMillis != null && record.createdAt < sinceMillis) return@forEach
                records += record
            }
            if (records.size >= bounded * 2) break
        }
        return records.asSequence()
            .sortedByDescending { it.createdAt }
            .take(bounded)
            .toList()
    }

    /** Reads only the tail of a day file; journals grow append-only and prompts never need history. */
    private fun tailLines(file: File, maxBytes: Int): List<String> {
        val length = file.length()
        if (length == 0L) return emptyList()
        val start = (length - maxBytes).coerceAtLeast(0L)
        return RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val bytes = ByteArray((length - start).toInt())
            raf.readFully(bytes)
            var text = String(bytes, Charsets.UTF_8)
            if (start > 0L) text = text.substringAfter('\n', "")
            text.split('\n').filter { it.isNotBlank() }
        }
    }

    @Synchronized
    fun count(): Int {
        if (!journalDir.exists()) return 0
        return journalDir.listFiles { file -> file.extension == "jsonl" }.orEmpty().sumOf { file ->
            file.useLines { lines -> lines.count { it.isNotBlank() } }
        }
    }

    @Synchronized
    fun clearAll(): Int {
        val deleted = journalDir.listFiles { file -> file.extension == "jsonl" }.orEmpty().count { it.delete() }
        return deleted
    }

    companion object {
        const val DEFAULT_QUERY_LIMIT = 40
        const val MAX_QUERY_LIMIT = 500
        private const val MAX_TAIL_BYTES = 512 * 1024
        private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
    }
}