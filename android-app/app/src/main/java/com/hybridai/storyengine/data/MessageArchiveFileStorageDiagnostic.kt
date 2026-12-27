package com.hybridai.storyengine.data

import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** Read-only inspection of legacy file-backed archive chunks. */
internal data class MessageArchiveFileStorageDiagnostic(
    val directoryPresent: Boolean,
    val journalPresent: Boolean,
    val referencedChunkCount: Int,
    val existingReferencedChunkCount: Int?,
    val missingReferencedChunkCount: Int?,
    val unreadableReferencedChunkCount: Int,
    val issue: String?
) {
    fun appendTo(report: StringBuilder) {
        report.appendLine("Almacenamiento privado de bloques (filesDir/message_archive_chunks):")
        report.appendLine("Directorio presente: " + directoryPresent)
        report.appendLine("Transacción pendiente detectada: " + journalPresent)
        report.appendLine("Referencias inspeccionadas: " + referencedChunkCount)
        report.appendLine("Bloques referenciados presentes en archivos: " + (existingReferencedChunkCount?.toString() ?: "no evaluable"))
        report.appendLine("Bloques referenciados ausentes en archivos: " + (missingReferencedChunkCount?.toString() ?: "no evaluable"))
        report.appendLine("Entradas de bloque ilegibles: " + unreadableReferencedChunkCount)
        report.appendLine("Incidencia en archivos: " + (issue ?: "ninguna detectada"))
        report.appendLine("La inspección no reproduce transacciones ni modifica archivos.")
    }
}

internal object MessageArchiveFileStorageDiagnosticReader {
    fun inspect(directory: File, storyId: String, chunkIds: List<String>): MessageArchiveFileStorageDiagnostic {
        val uniqueChunkIds = chunkIds.distinct()
        if (!directory.exists() || !directory.isDirectory) {
            val issue = if (directory.exists()) "FILE_DIRECTORY_INVALID" else "FILE_DIRECTORY_MISSING"
            return MessageArchiveFileStorageDiagnostic(
                directoryPresent = false,
                journalPresent = false,
                referencedChunkCount = uniqueChunkIds.size,
                existingReferencedChunkCount = 0,
                missingReferencedChunkCount = uniqueChunkIds.size,
                unreadableReferencedChunkCount = 0,
                issue = issue
            )
        }

        if (File(directory, "transaction.json").exists()) {
            // The production file store replays this journal during reads. Never do
            // that in diagnostics: leave it untouched and report an inconclusive state.
            return MessageArchiveFileStorageDiagnostic(
                directoryPresent = true,
                journalPresent = true,
                referencedChunkCount = uniqueChunkIds.size,
                existingReferencedChunkCount = null,
                missingReferencedChunkCount = null,
                unreadableReferencedChunkCount = 0,
                issue = "PENDING_FILE_TRANSACTION"
            )
        }

        var existing = 0
        var missing = 0
        var unreadable = 0
        uniqueChunkIds.forEach { chunkId ->
            val key = "messages_chunk_" + storyId + "_" + chunkId
            val entry = File(directory, sha256(key) + ".entry")
            when {
                !entry.exists() -> missing++
                !entry.isFile -> unreadable++
                else -> {
                    val valid = runCatching {
                        val record = JSONObject(entry.readText(StandardCharsets.UTF_8))
                        record.optString("key") == key &&
                            record.optString("type") == "string" &&
                            record.opt("value") is String
                    }.getOrDefault(false)
                    if (valid) existing++ else unreadable++
                }
            }
        }

        val issue = when {
            unreadable > 0 -> "FILE_ENTRY_UNREADABLE"
            missing > 0 -> "FILE_REFERENCED_CHUNKS_MISSING"
            else -> null
        }
        return MessageArchiveFileStorageDiagnostic(
            directoryPresent = true,
            journalPresent = false,
            referencedChunkCount = uniqueChunkIds.size,
            existingReferencedChunkCount = existing,
            missingReferencedChunkCount = missing,
            unreadableReferencedChunkCount = unreadable,
            issue = issue
        )
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
