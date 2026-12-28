package com.hybridai.storyengine.data

import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Read-only inventory of the historical file-backed chunk store.
 *
 * It intentionally does not instantiate FileMessageArchiveStorage: its normal
 * reads replay transaction.json, which would mutate storage. This inspector
 * uses only entry key/type metadata; it never decrypts or reports stored values.
 */
internal data class FileMessageArchiveDiagnosticSnapshot(
    val directoryPresent: Boolean,
    val storedStoryChunkCount: Int,
    val referencedChunkCount: Int,
    val missingReferencedChunkCount: Int,
    val invalidEntryCount: Int,
    val transactionJournalPresent: Boolean,
    val issue: String?
)

internal object FileMessageArchiveDiagnostic {
    fun inspect(
        directory: File,
        storyId: String,
        referencedChunkIds: List<String>
    ): FileMessageArchiveDiagnosticSnapshot {
        if (!directory.exists()) {
            return FileMessageArchiveDiagnosticSnapshot(
                directoryPresent = false,
                storedStoryChunkCount = 0,
                referencedChunkCount = 0,
                missingReferencedChunkCount = referencedChunkIds.distinct().size,
                invalidEntryCount = 0,
                transactionJournalPresent = false,
                issue = "DIRECTORY_MISSING"
            )
        }
        if (!directory.isDirectory || !directory.canRead()) {
            return FileMessageArchiveDiagnosticSnapshot(
                directoryPresent = true,
                storedStoryChunkCount = 0,
                referencedChunkCount = 0,
                missingReferencedChunkCount = referencedChunkIds.distinct().size,
                invalidEntryCount = 0,
                transactionJournalPresent = File(directory, "transaction.json").exists(),
                issue = "DIRECTORY_UNREADABLE"
            )
        }

        val journalPresent = File(directory, "transaction.json").isFile
        val entries = directory.listFiles()
            ?: return FileMessageArchiveDiagnosticSnapshot(
                directoryPresent = true,
                storedStoryChunkCount = 0,
                referencedChunkCount = 0,
                missingReferencedChunkCount = referencedChunkIds.distinct().size,
                invalidEntryCount = 0,
                transactionJournalPresent = journalPresent,
                issue = "DIRECTORY_UNREADABLE"
            )

        val logicalKeys = linkedSetOf<String>()
        var invalidEntries = 0
        entries.asSequence()
            .filter { it.isFile && it.name.endsWith(".entry") }
            .forEach { file ->
                try {
                    val record = JSONObject(file.readText(StandardCharsets.UTF_8))
                    val key = record.opt("key") as? String
                    val type = record.opt("type") as? String
                    if (key == null || key.isBlank() || type != "string" ||
                        !record.has("value") || file.name != entryFileName(key)
                    ) {
                        invalidEntries++
                    } else {
                        logicalKeys += key
                    }
                } catch (_: Exception) {
                    invalidEntries++
                }
            }

        val prefix = "messages_chunk_${storyId}_"
        val storyChunkCount = logicalKeys.count { it.startsWith(prefix) }
        val distinctReferences = referencedChunkIds.distinct()
        val referencedPresent = distinctReferences.count { id ->
            logicalKeys.contains(prefix + id)
        }
        val issue = when {
            journalPresent -> "PENDING_FILE_TRANSACTION"
            invalidEntries > 0 -> "INVALID_FILE_ENTRIES"
            else -> null
        }
        return FileMessageArchiveDiagnosticSnapshot(
            directoryPresent = true,
            storedStoryChunkCount = storyChunkCount,
            referencedChunkCount = referencedPresent,
            missingReferencedChunkCount = (distinctReferences.size - referencedPresent).coerceAtLeast(0),
            invalidEntryCount = invalidEntries,
            transactionJournalPresent = journalPresent,
            issue = issue
        )
    }

    private fun entryFileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$digest.entry"
    }
}
