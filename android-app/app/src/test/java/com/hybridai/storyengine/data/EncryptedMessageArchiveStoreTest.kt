package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedMessageArchiveStoreTest {
    private class MemoryStorage : MessageArchiveStorage {
        val values = linkedMapOf<String, Any>()
        var commitCount = 0
        var failOnCommitNumber: Int? = null
        var chunkReads = 0

        override fun getString(key: String): String? {
            if (key.startsWith("messages_chunk_")) chunkReads += 1
            return values[key] as? String
        }
        override fun getLong(key: String, defaultValue: Long): Long =
            values[key] as? Long ?: defaultValue
        override fun getInt(key: String, defaultValue: Int): Int =
            values[key] as? Int ?: defaultValue
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            values[key] as? Boolean ?: defaultValue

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
    fun replaceRemovesLegacyFullHistoryBlobAfterManifestPublication() {
        val storage = MemoryStorage()
        val archive = store(storage)
        storage.values["messages_story"] = "cipher:legacy-history"

        assertTrue(archive.replace("story", (1L..4L).map(::message)))

        assertNull(storage.getString("messages_story"))
        assertEquals((1L..4L).toList(), archive.readAll("story")!!.map { it.sequence })
    }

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
    fun encryptedChunksRoundTripPublicPrivateAndLegacyPrivacyScopes() {
        val archive = store(MemoryStorage())
        val messages = listOf(
            message(1L).copy(privateReaders = null),
            message(2L).copy(privateReaders = emptyList()),
            message(3L).copy(privateReaders = listOf("Azazel", "Alexander"))
        )

        assertTrue(archive.replace("privacy", messages))

        assertEquals(messages, archive.readAll("privacy"))
    }

    @Test
    fun matchesPrefixVerifiesTheCommittedArchiveChunkByChunk() {
        val archive = store(MemoryStorage())
        val initial = (1L..65L).map(::message)
        assertTrue(archive.replace("story", initial))

        assertTrue(archive.matchesPrefix("story", initial + message(66L)))
        assertFalse(archive.matchesPrefix("story", initial.dropLast(1) + message(66L)))
        assertFalse(archive.matchesPrefix("story", initial.take(20)))
        assertFalse(archive.matchesPrefix("missing", initial))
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
    fun readAfterSequenceReturnsOldestPendingMessagesInBoundedPages() {
        val archive = store(MemoryStorage())
        assertTrue(archive.replace("story", (1L..95L).map(::message)))

        val first = archive.readAfterSequence("story", afterSequence = 0L, limit = 12)!!
        val second = archive.readAfterSequence("story", afterSequence = 12L, limit = 12)!!
        val tail = archive.readAfterSequence("story", afterSequence = 90L, limit = 12)!!

        assertEquals((1L..12L).toList(), first.messages.map { it.sequence })
        assertTrue(first.hasMore)
        assertEquals((13L..24L).toList(), second.messages.map { it.sequence })
        assertTrue(second.hasMore)
        assertEquals((91L..95L).toList(), tail.messages.map { it.sequence })
        assertFalse(tail.hasMore)
    }

    @Test
    fun cursorNearArchiveTailDoesNotDecryptEarlierUnrelatedChunks() {
        val storage = MemoryStorage()
        val archive = store(storage)
        assertTrue(archive.replace("story", (1L..305L).map(::message)))
        storage.chunkReads = 0

        val tail = archive.readAfterSequence("story", afterSequence = 300L, limit = 12)!!

        assertEquals((301L..305L).toList(), tail.messages.map { it.sequence })
        assertFalse(tail.hasMore)
        // The boundary chunk is inspected once during reverse lookup and once
        // during forward collection, plus the final chunk. Earlier chunks stay cold.
        assertTrue("Expected at most three chunk reads, got ${storage.chunkReads}", storage.chunkReads <= 3)
    }

    @Test
    fun legacyManifestIsUpgradedWithVerifiedChunkSequenceRanges() {
        val storage = MemoryStorage()
        val archive = store(storage)
        assertTrue(archive.replace("story", (1L..35L).map(::message)))

        val manifestKey = "messages_manifest_story"
        val current = org.json.JSONObject(storage.getString(manifestKey)!!.removePrefix("cipher:"))
        current.put("schema", 1)
        current.remove("chunkFirstSequences")
        current.remove("chunkLastSequences")
        storage.values[manifestKey] = "cipher:$current"

        val page = archive.readAfterSequence("story", afterSequence = 32L, limit = 10)!!
        val upgraded = org.json.JSONObject(storage.getString(manifestKey)!!.removePrefix("cipher:"))

        assertEquals((33L..35L).toList(), page.messages.map { it.sequence })
        assertEquals(MessageArchiveManifest.CURRENT_SCHEMA, upgraded.getInt("schema"))
        assertEquals(2, upgraded.getJSONArray("chunkFirstSequences").length())
        assertEquals(2, upgraded.getJSONArray("chunkLastSequences").length())
        assertEquals(1L, upgraded.getJSONArray("chunkFirstSequences").getLong(0))
        assertEquals(31L, upgraded.getJSONArray("chunkFirstSequences").getLong(1))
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

        assertEquals(2L, storage.getLong("message_sequence_counter_typed"))
        assertEquals(1, storage.getInt("message_sequence_schema_typed"))
        assertTrue(storage.getBoolean("memory_update_pending_typed"))
        assertEquals(91L, storage.getLong("missing_counter", 91L))
        assertEquals(2, archive.manifest("typed")!!.messageCount)
    }

}
