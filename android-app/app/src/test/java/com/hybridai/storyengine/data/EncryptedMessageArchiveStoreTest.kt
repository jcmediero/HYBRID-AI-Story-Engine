package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest

class EncryptedMessageArchiveStoreTest {
    private class MemoryStorage : MessageArchiveStorage {
        val values = linkedMapOf<String, Any>()
        var commitCount = 0
        var failOnCommitNumber: Int? = null

        override fun getString(key: String): String? = values[key] as? String

        override fun commit(updates: Map<String, Any>, removals: Set<String>): Boolean {
            commitCount += 1
            if (failOnCommitNumber == commitCount) return false
            removals.forEach(values::remove)
            values.putAll(updates)
            return true
        }

        override fun keysWithPrefix(prefix: String): Set<String> =
            values.keys.filterTo(linkedSetOf()) { it.startsWith(prefix) }
    }

    private fun message(sequence: Long) = ChatMessage(
        id = "id-$sequence",
        role = if (sequence % 2L == 0L) "assistant" else "user",
        text = "message-$sequence",
        timestamp = sequence,
        sequence = sequence
    )

    private fun store(storage: MemoryStorage) = EncryptedMessageArchiveStore(
        storage = storage,
        encrypt = { "cipher:$it" },
        decrypt = { encoded ->
            require(encoded.startsWith("cipher:")) { "Invalid test ciphertext." }
            encoded.removePrefix("cipher:")
        }
    )

    @Test
    fun replaceAndReadAllPreservesEveryMessage() {
        val storage = MemoryStorage()
        val archive = store(storage)
        val messages = (1L..65L).map(::message)

        assertTrue(archive.replace("story", messages))
        assertEquals(messages, archive.readAll("story"))
        assertEquals(listOf(30, 30, 5), archive.manifest("story")!!.chunkIds.map { id ->
            val key = "messages_chunk_story_$id"
            val encoded = storage.getString(key)!!
            val json = org.json.JSONArray(encoded.removePrefix("cipher:"))
            json.length()
        })
    }

    @Test
    fun latestAndOlderPagesReadOnlyTheRequestedTailInOrder() {
        val archive = store(MemoryStorage())
        val messages = (1L..65L).map(::message)
        archive.replace("story", messages)

        val latest = archive.readLatestPage("story")!!
        val older = archive.readPageBefore("story", latest.oldestSequence!!)!!

        assertEquals((36L..65L).toList(), latest.messages.map { it.sequence })
        assertTrue(latest.hasOlder)
        assertEquals((6L..35L).toList(), older.messages.map { it.sequence })
        assertTrue(older.hasOlder)
    }

    @Test
    fun appendReplacesOnlyPartialTailChunkAndPreservesPreviousPages() {
        val storage = MemoryStorage()
        val archive = store(storage)
        val initial = (1L..35L).map(::message)
        assertTrue(archive.replace("story", initial))
        val before = archive.manifest("story")!!
        val oldFirstChunkId = before.chunkIds.first()

        assertTrue(archive.append("story", (36L..40L).map(::message)))
        val after = archive.manifest("story")!!

        assertEquals(oldFirstChunkId, after.chunkIds.first())
        assertEquals(40, after.messageCount)
        assertEquals((1L..40L).toList(), archive.readAll("story")!!.map { it.sequence })
        assertFalse(storage.keysWithPrefix("messages_chunk_story_").any { it.endsWith(before.chunkIds.last()) })
    }

    @Test
    fun appendAcrossFullChunkBoundaryCreatesOnlyRequiredNewChunks() {
        val archive = store(MemoryStorage())
        assertTrue(archive.replace("story", (1L..30L).map(::message)))

        assertTrue(archive.append("story", (31L..66L).map(::message)))

        val manifest = archive.manifest("story")!!
        assertEquals(66, manifest.messageCount)
        assertEquals(3, manifest.chunkIds.size)
        assertEquals(listOf(30, 30, 6), archive.readAll("story")!!.chunked(30).map { it.size })
    }

    @Test
    fun failedManifestCommitLeavesPreviouslyCommittedArchiveReadable() {
        val storage = MemoryStorage()
        val archive = store(storage)
        val original = (1L..30L).map(::message)
        assertTrue(archive.replace("story", original))
        val oldManifest = archive.manifest("story")
        // Append performs one chunk-staging commit followed by the manifest commit.
        storage.failOnCommitNumber = storage.commitCount + 2

        assertFalse(archive.append("story", listOf(message(31L))))

        assertEquals(oldManifest, archive.manifest("story"))
        assertEquals(original, archive.readAll("story"))
    }

    @Test
    fun corruptedOrMissingChunkFailsClosedInsteadOfReturningAnEmptyHistory() {
        val storage = MemoryStorage()
        val archive = store(storage)
        assertTrue(archive.replace("story", (1L..3L).map(::message)))
        storage.values.remove("messages_chunk_story_${archive.manifest("story")!!.chunkIds.single()}")

        assertThrows(IllegalStateException::class.java) {
            archive.readAll("story")
        }
    }

    @Test
    fun deleteRemovesManifestAndAllChunkKeys() {
        val storage = MemoryStorage()
        val archive = store(storage)
        assertTrue(archive.replace("story", (1L..35L).map(::message)))

        assertTrue(archive.delete("story"))
        assertNull(archive.manifest("story"))
        assertTrue(storage.keysWithPrefix("messages_chunk_story_").isEmpty())
    }

    @Test
    fun appendCommitsCompatibilityMetadataWithTheNewManifest() {
        val storage = MemoryStorage()
        val archive = store(storage)
        assertTrue(archive.replace("story", (1L..3L).map(::message)))
        val compatibilityBlob = "cipher:legacy-history"

        assertTrue(archive.append(
            storyId = "story",
            appended = listOf(message(4L)),
            extraValues = mapOf("messages_story" to compatibilityBlob)
        ))

        assertEquals(compatibilityBlob, storage.getString("messages_story"))
        assertEquals(4, archive.manifest("story")!!.messageCount)
    }

    @Test
    fun appendRejectsNonMonotonicSequenceValues() {
        val archive = store(MemoryStorage())
        assertTrue(archive.replace("story", (1L..5L).map(::message)))

        assertThrows(IllegalArgumentException::class.java) {
            archive.append("story", listOf(message(5L)))
        }
    }

    @Test
    fun replacePublishesTypedMetadataAtomicallyWithManifest() {
        val storage = MemoryStorage()
        val archive = store(storage)

        assertTrue(archive.replace(
            storyId = "typed",
            messages = (1L..2L).map(::message),
            extraValues = mapOf(
                "message_sequence_counter_typed" to 2L,
                "message_sequence_schema_typed" to 1,
                "memory_update_pending_typed" to true
            )
        ))

        assertEquals(2L, storage.values["message_sequence_counter_typed"])
        assertEquals(1, storage.values["message_sequence_schema_typed"])
        assertEquals(true, storage.values["memory_update_pending_typed"])
        assertEquals(2, archive.manifest("typed")!!.messageCount)
    }

    @Test
    fun diagnosticsExposeUnsupportedSchemaAndMissingChunksWithoutMutation() {
        val storage = MemoryStorage()
        storage.values["messages_manifest_story"] =
            """cipher:{"schema":2,"archiveId":"archive-1","chunks":["present","missing"],"messageCount":7,"nextSequence":7}"""
        storage.values["messages_chunk_story_present"] = "cipher:[]"
        storage.values["messages_story"] = "cipher:legacy"
        val before = storage.values.toMap()

        val result = store(storage).inspectForDiagnostics("story")

        assertTrue(result.manifestPresent)
        assertTrue(result.manifestDecrypted)
        assertEquals("2", result.schemaValue)
        assertTrue(result.archiveIdPresent)
        assertEquals(7, result.declaredMessageCount)
        assertEquals(2, result.declaredChunkCount)
        assertEquals(2, result.validChunkReferenceCount)
        assertEquals(1, result.existingReferencedChunkCount)
        assertEquals(1, result.missingReferencedChunkCount)
        assertEquals(1, result.storedChunkCount)
        assertTrue(result.legacyBlobPresent)
        assertEquals("UNSUPPORTED_SCHEMA", result.issue)
        assertEquals(before, storage.values)
    }

    @Test
    fun diagnosticsFindFileBackedChunksForUnsupportedSchemaWithoutMutation() {
        val storage = MemoryStorage()
        storage.values["messages_manifest_story"] =
            """cipher:{"schema":2,"archiveId":"archive-2","chunks":["chunk-a","chunk-b"],"messageCount":2,"nextSequence":2}"""
        val beforePreferences = storage.values.toMap()
        val directory = Files.createTempDirectory("archive-file-diagnostic-integration").toFile()
        try {
            val key = "messages_chunk_story_chunk-a"
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(key.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val entry = File(directory, digest + ".entry")
            entry.writeText(
                JSONObject().put("key", key).put("type", "string").put("value", "encrypted-chunk").toString(),
                StandardCharsets.UTF_8
            )
            val beforeFiles = directory.listFiles()!!.associate { it.name to it.readBytes().toList() }

            val result = store(storage).inspectForDiagnostics(
                storyId = "story",
                fileChunkDirectory = directory
            )

            assertEquals("UNSUPPORTED_SCHEMA", result.issue)
            assertEquals(0, result.existingReferencedChunkCount)
            assertEquals(2, result.missingReferencedChunkCount)
            assertEquals(2, result.fileStorageDiagnostic?.referencedChunkCount)
            assertEquals(1, result.fileStorageDiagnostic?.existingReferencedChunkCount)
            assertEquals(1, result.fileStorageDiagnostic?.missingReferencedChunkCount)
            assertNull(result.fileStorageDiagnostic?.issue)
            assertEquals(beforePreferences, storage.values)
            val afterFiles = directory.listFiles()!!.associate { it.name to it.readBytes().toList() }
            assertEquals(beforeFiles, afterFiles)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun diagnosticsReportUndecryptableManifestWithoutTouchingStoredValues() {
        val storage = MemoryStorage()
        storage.values["messages_manifest_story"] = "not-ciphertext"
        storage.values["messages_chunk_story_orphan"] = "cipher:[]"
        val before = storage.values.toMap()

        val result = store(storage).inspectForDiagnostics("story")

        assertTrue(result.manifestPresent)
        assertFalse(result.manifestDecrypted)
        assertEquals(1, result.storedChunkCount)
        assertEquals("MANIFEST_DECRYPTION_FAILED", result.issue)
        assertEquals(before, storage.values)
    }

    @Test
    fun diagnosticsReportUnavailableKeystoreKeyWithoutTouchingStoredValues() {
        val storage = MemoryStorage()
        storage.values["messages_manifest_story"] = "cipher:manifest"
        storage.values["messages_chunk_story_existing"] = "cipher:[]"
        val before = storage.values.toMap()

        val result = store(storage).inspectForDiagnostics(
            storyId = "story",
            decryptManifest = {
                throw MessageArchiveDiagnosticKeyUnavailableException()
            }
        )

        assertTrue(result.manifestPresent)
        assertFalse(result.manifestDecrypted)
        assertEquals("KEY_UNAVAILABLE", result.issue)
        assertEquals(before, storage.values)
    }

    @Test
    fun diagnosticsDistinguishLegacyOnlyArchiveFromMissingArchive() {
        val storage = MemoryStorage()
        storage.values["messages_story"] = "cipher:legacy"

        val result = store(storage).inspectForDiagnostics("story")

        assertFalse(result.manifestPresent)
        assertTrue(result.legacyBlobPresent)
        assertEquals("LEGACY_ONLY", result.issue)
        assertEquals("NO_ARCHIVE_DATA", store(MemoryStorage()).inspectForDiagnostics("story").issue)
    }

}
