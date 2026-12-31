package com.hybridai.storyengine.data

import org.json.JSONArray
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
    fun decodesHistoricalSchemaOneWithEmptyRangeArrays() {
        // The historical encoder emitted both arrays even for schema 1.
        val result = ReadOnlyMessageArchiveManifest.decode(
            """{"schema":1,"archiveId":"a1","chunks":["c1"],"messageCount":3,"nextSequence":3,"chunkFirstSequences":[],"chunkLastSequences":[]}"""
        )

        assertEquals(1, result.schemaVersion)
        assertEquals(null, result.chunkFirstSequences)
        assertEquals(null, result.chunkLastSequences)
    }

    @Test
    fun rejectsNonEmptySchemaOneRangeArrays() {
        assertInvalid(
            """{"schema":1,"archiveId":"a1","chunks":["c1"],"messageCount":3,"nextSequence":3,"chunkFirstSequences":[1],"chunkLastSequences":[3]}"""
        )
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

    @Test
    fun decodesHistoricalPrivateReadersAndPreservesNullVersusEmptyScope() {
        val chunk = """[
            {"id":"m1","role":"assistant","text":"private","timestamp":10,"sequence":1,"privateReaders":["Liana","Azazel"]},
            {"id":"m2","role":"user","text":"public","timestamp":11,"sequence":2,"privateReaders":[]},
            {"id":"m3","role":"assistant","text":"legacy","timestamp":12,"sequence":3}
        ]"""

        val messages = ReadOnlyMessageArchivePayload.decodeChunk(chunk)

        assertEquals(listOf("Liana", "Azazel"), messages[0].privateReaders)
        assertEquals(emptyList<String>(), messages[1].privateReaders)
        assertEquals(null, messages[2].privateReaders)
        assertEquals(ChatSegmentKind.PLAYER.key, messages[1].segmentKind)
    }

    @Test
    fun chunkDecoderRejectsBlankOnlyPrivateScopeAndKeepsMixedScopePrivate() {
        val mixed = ReadOnlyMessageArchivePayload.decodeChunk(
            """[{"id":"m1","role":"assistant","text":"x","sequence":1,"privateReaders":["Azazel"," "]}]"""
        )
        assertEquals(listOf("Azazel"), mixed.single().privateReaders)

        assertTrue(runCatching {
            ReadOnlyMessageArchivePayload.decodeChunk(
                """[{"id":"m2","role":"assistant","text":"x","sequence":2,"privateReaders":[" "]}]"""
            )
        }.isFailure)
    }

    @Test
    fun privateReaderNormalizationRejectsOnlyBlankNonEmptyScopes() {
        assertEquals(emptyList<String>(), decodePrivateReaders(JSONArray()))
        assertEquals(
            listOf("Azazel"),
            decodePrivateReaders(JSONArray().put("Azazel").put(" "))
        )
        assertTrue(runCatching {
            decodePrivateReaders(JSONArray().put(" "))
        }.isFailure)
        assertTrue(runCatching {
            decodePrivateReaders(JSONArray().put(123))
        }.isFailure)
    }

    @Test
    fun validatesWholeArchiveCountOrderAndSequenceRanges() {
        val manifest = ReadOnlyMessageArchiveManifest.decode(
            """{"schema":2,"archiveId":"a","chunks":["c1","c2"],"messageCount":3,"nextSequence":3,"chunkFirstSequences":[1,3],"chunkLastSequences":[2,3]}"""
        )
        val chunks = listOf(
            listOf(
                ChatMessage(id = "m1", role = "user", text = "one", sequence = 1),
                ChatMessage(id = "m2", role = "assistant", text = "two", sequence = 2)
            ),
            listOf(ChatMessage(id = "m3", role = "assistant", text = "three", sequence = 3))
        )

        val error = runCatching {
            ReadOnlyMessageArchivePayload.validateArchive(manifest, chunks, chunkSize = 2)
        }.exceptionOrNull()
        // The archive layout requires every non-final chunk to be full.
        assertTrue(error == null)
        assertEquals(3, ReadOnlyMessageArchivePayload.validateArchive(manifest, chunks, 2).size)
    }

    @Test
    fun rejectsPayloadWithDuplicateSequenceOrMismatchedRangeIndex() {
        val manifest = ReadOnlyMessageArchiveManifest.decode(
            """{"schema":2,"archiveId":"a","chunks":["c1"],"messageCount":2,"nextSequence":2,"chunkFirstSequences":[1],"chunkLastSequences":[2]}"""
        )
        val duplicate = listOf(
            listOf(
                ChatMessage(id = "m1", role = "user", text = "one", sequence = 1),
                ChatMessage(id = "m2", role = "assistant", text = "two", sequence = 1)
            )
        )
        val mismatched = listOf(
            listOf(
                ChatMessage(id = "m1", role = "user", text = "one", sequence = 1),
                ChatMessage(id = "m2", role = "assistant", text = "two", sequence = 2)
            )
        )

        assertTrue(runCatching {
            ReadOnlyMessageArchivePayload.validateArchive(manifest, duplicate, 30)
        }.isFailure)
        val wrongIndex = ReadOnlyMessageArchiveManifest.decode(
            """{"schema":2,"archiveId":"a","chunks":["c1"],"messageCount":2,"nextSequence":2,"chunkFirstSequences":[2],"chunkLastSequences":[2]}"""
        )
        assertTrue(runCatching {
            ReadOnlyMessageArchivePayload.validateArchive(wrongIndex, mismatched, 30)
        }.isFailure)
    }

    @Test
    fun rejectsMalformedPrivacyScopeAndTrailingPayloadContent() {
        assertTrue(runCatching {
            ReadOnlyMessageArchivePayload.decodeChunk(
                """[{"id":"m1","role":"assistant","text":"x","sequence":1,"privateReaders":"Liana"}]"""
            )
        }.isFailure)
        assertTrue(runCatching {
            ReadOnlyMessageArchivePayload.decodeChunk(
                """[{"id":"m1","role":"assistant","text":"x","sequence":1}] trailing"""
            )
        }.isFailure)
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
