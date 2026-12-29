package com.hybridai.storyengine.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class MessageArchiveReadOnlyCompatibilityTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun decodesSchemaOneWithoutRangeIndex() {
        val result = ReadOnlyMessageArchiveManifest.decode(
            """{"schema":1,"archiveId":"a1","chunks":["c1"],"messageCount":3,"nextSequence":3}"""
        )

        assertEquals(1, result.schemaVersion)
        assertEquals(listOf("c1"), result.chunkIds)
        assertEquals(3, result.messageCount)
        assertEquals(null, result.chunkFirstSequences)
        assertEquals(null, result.chunkLastSequences)
    }

    @Test
    fun decodesSchemaTwoWithValidatedRangeIndex() {
        val result = ReadOnlyMessageArchiveManifest.decode(
            """{"schema":2,"archiveId":"a2","chunks":["c1","c2"],"messageCount":4,"nextSequence":8,"chunkFirstSequences":[1,5],"chunkLastSequences":[4,8]}"""
        )

        assertEquals(2, result.schemaVersion)
        assertEquals(listOf(1L, 5L), result.chunkFirstSequences)
        assertEquals(listOf(4L, 8L), result.chunkLastSequences)
    }

    @Test
    fun acceptsHistoricalSchemaTwoWithoutRangeIndexWithoutInventingOne() {
        val result = ReadOnlyMessageArchiveManifest.decode(
            """{"schema":2,"archiveId":"a2","chunks":["c1"],"messageCount":2,"nextSequence":2}"""
        )

        assertEquals(null, result.chunkFirstSequences)
        assertEquals(null, result.chunkLastSequences)
    }

    @Test
    fun rejectsOneSidedOrMismatchedRangeIndex() {
        val oneSided = """{"schema":2,"archiveId":"a","chunks":["c"],"messageCount":1,"nextSequence":1,"chunkFirstSequences":[1]}"""
        val wrongSize = """{"schema":2,"archiveId":"a","chunks":["c"],"messageCount":1,"nextSequence":1,"chunkFirstSequences":[1,2],"chunkLastSequences":[1,2]}"""

        assertInvalid(oneSided)
        assertInvalid(wrongSize)
    }

    @Test
    fun rejectsDuplicateReferencesAndOverlappingRanges() {
        val duplicates = """{"schema":2,"archiveId":"a","chunks":["c","c"],"messageCount":2,"nextSequence":2}"""
        val overlap = """{"schema":2,"archiveId":"a","chunks":["c1","c2"],"messageCount":4,"nextSequence":8,"chunkFirstSequences":[1,4],"chunkLastSequences":[5,8]}"""

        assertInvalid(duplicates)
        assertInvalid(overlap)
    }

    @Test
    fun rejectsUnsupportedSchemaAndTrailingContent() {
        assertInvalid("""{"schema":3,"archiveId":"a","chunks":[],"messageCount":0,"nextSequence":0}""")
        assertInvalid("""{"schema":2,"archiveId":"a","chunks":[],"messageCount":0,"nextSequence":0} trailing""")
    }

    @Test
    fun readsExactPrivateFileEntryWithoutReplayingJournal() {
        val directory = temporaryFolder.newFolder("archive")
        writeEntry(directory, "messages_chunk_story_chunk-a", "encrypted-a")
        val reader = ReadOnlyFileMessageArchiveReader(directory)

        val result = reader.readString("messages_chunk_story_chunk-a")

        assertEquals(ReadOnlyFileChunkResult.Found("encrypted-a"), result)
        assertTrue(directory.listFiles().orEmpty().any { it.name.endsWith(".entry") })
    }

    @Test
    fun pendingJournalBlocksFileReadAndRemainsUntouched() {
        val directory = temporaryFolder.newFolder("archive-journal")
        writeEntry(directory, "messages_chunk_story_chunk-a", "encrypted-a")
        val journal = directory.resolve("transaction.json")
        journal.writeText("""{"schema":1,"updates":[],"removals":[]}""", StandardCharsets.UTF_8)

        val result = ReadOnlyFileMessageArchiveReader(directory)
            .readString("messages_chunk_story_chunk-a")

        assertEquals(ReadOnlyFileChunkResult.JournalPending, result)
        assertTrue(journal.isFile)
        assertTrue(directory.listFiles().orEmpty().any { it.name.endsWith(".entry") })
    }

    @Test
    fun malformedEntryFailsClosed() {
        val directory = temporaryFolder.newFolder("archive-invalid")
        val key = "messages_chunk_story_chunk-a"
        val file = directory.resolve(entryFileName(key))
        file.writeText("""{"key":"wrong-key","type":"string","value":"cipher"}""", StandardCharsets.UTF_8)

        assertEquals(
            ReadOnlyFileChunkResult.InvalidEntry,
            ReadOnlyFileMessageArchiveReader(directory).readString(key)
        )
    }

    @Test
    fun resolverUsesSingleExistingCopyAndAcceptsIdenticalCopies() {
        assertEquals(
            ReadOnlyChunkResolution.Found("pref", ReadOnlyChunkResolution.Source.SHARED_PREFERENCES),
            ReadOnlyMessageArchiveChunkResolver.resolve("pref", ReadOnlyFileChunkResult.Missing)
        )
        assertEquals(
            ReadOnlyChunkResolution.Found("file", ReadOnlyChunkResolution.Source.PRIVATE_FILE),
            ReadOnlyMessageArchiveChunkResolver.resolve(null, ReadOnlyFileChunkResult.Found("file"))
        )
        assertEquals(
            ReadOnlyChunkResolution.Found("same", ReadOnlyChunkResolution.Source.BOTH_IDENTICAL),
            ReadOnlyMessageArchiveChunkResolver.resolve("same", ReadOnlyFileChunkResult.Found("same"))
        )
    }

    @Test
    fun resolverRejectsDivergentCopiesAndPendingJournal() {
        assertEquals(
            ReadOnlyChunkResolution.Conflict,
            ReadOnlyMessageArchiveChunkResolver.resolve("preference-copy", ReadOnlyFileChunkResult.Found("file-copy"))
        )
        assertEquals(
            ReadOnlyChunkResolution.JournalPending,
            ReadOnlyMessageArchiveChunkResolver.resolve("preference-copy", ReadOnlyFileChunkResult.JournalPending)
        )
    }

    private fun assertInvalid(encoded: String) {
        try {
            ReadOnlyMessageArchiveManifest.decode(encoded)
            throw AssertionError("Expected malformed manifest to be rejected.")
        } catch (_: IllegalArgumentException) {
            // Expected: malformed or unsupported data must never be accepted.
        }
    }

    private fun writeEntry(directory: java.io.File, key: String, ciphertext: String) {
        directory.resolve(entryFileName(key)).writeText(
            JSONObject().put("key", key).put("type", "string").put("value", ciphertext).toString(),
            StandardCharsets.UTF_8
        )
    }

    private fun entryFileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$digest.entry"
    }
}
