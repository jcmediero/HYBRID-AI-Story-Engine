package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class ReadOnlySchema2MessageArchiveReaderTest {
    private fun tempDirectory(): File = Files.createTempDirectory("schema2-archive-test").toFile()

    private fun key(storyId: String, chunkId: String) =
        "messages_chunk_${storyId}_${chunkId}"

    private fun entryFileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$digest.entry"
    }

    private fun writeFileEntry(directory: File, key: String, value: String) {
        directory.mkdirs()
        File(directory, entryFileName(key)).writeText(
            JSONObject().put("key", key).put("type", "string").put("value", value).toString()
        )
    }

    private fun message(
        id: String,
        sequence: Long,
        readers: List<String>? = null
    ) = JSONObject()
        .put("id", id)
        .put("role", if (sequence % 2L == 1L) "user" else "assistant")
        .put("text", "message-$sequence")
        .put("timestamp", sequence * 100L)
        .put("isIncomplete", false)
        .put("segmentKind", if (sequence % 2L == 1L) "player" else "narration")
        .put("speakerName", "")
        .put("speakerId", "")
        .put("sequence", sequence)
        .put("privateReaders", readers?.let { JSONArray(it) } ?: JSONObject.NULL)

    private fun chunk(vararg messages: JSONObject): String =
        JSONArray().also { array -> messages.forEach(array::put) }.toString()

    private fun manifest(
        schema: Int = 2,
        ids: List<String> = listOf("c1"),
        count: Int = 2,
        first: List<Long> = listOf(1L),
        last: List<Long> = listOf(2L)
    ): String = JSONObject()
        .put("schema", schema)
        .put("archiveId", "archive-1")
        .put("chunks", JSONArray(ids))
        .put("messageCount", count)
        .put("nextSequence", last.lastOrNull() ?: 0L)
        .put("chunkFirstSequences", JSONArray(first))
        .put("chunkLastSequences", JSONArray(last))
        .toString()

    private fun reader(
        directory: File,
        preferences: Map<String, String>,
        pageSize: Int = 2
    ) = ReadOnlySchema2MessageArchiveReader(
        directory = directory,
        readPreferenceValue = { preferences[it] },
        decrypt = { encoded ->
            require(encoded.startsWith("enc:"))
            encoded.removePrefix("enc:")
        },
        pageSize = pageSize
    )

    @Test
    fun readsSchema2ChunksFromPrivateFilesAndPreservesPrivacyScope() {
        val directory = tempDirectory()
        val storyId = "story-a"
        val firstChunk = chunk(
            message("m1", 1L, listOf("Alexander", "Azazel")),
            message("m2", 2L, listOf("Alexander", "Azazel"))
        )
        writeFileEntry(directory, key(storyId, "c1"), "enc:$firstChunk")

        val result = reader(directory, emptyMap()).read(storyId, "enc:${manifest()}")
        assertTrue(result is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
        result as ReadOnlySchema2MessageArchiveReader.ReadResult.Available
        assertEquals(listOf(1L, 2L), result.messages.map { it.sequence })
        assertEquals(listOf("Alexander", "Azazel"), result.messages.first().privateReaders)
        assertEquals(ReadOnlySchema2MessageArchiveReader.ChunkSource.PRIVATE_FILE, result.chunkSources.single())
    }

    @Test
    fun fallsBackToSharedPreferencesWhenPrivateFileEntryIsAbsent() {
        val directory = tempDirectory()
        val storyId = "story-b"
        val encoded = "enc:" + chunk(message("m1", 1L), message("m2", 2L))
        val result = reader(directory, mapOf(key(storyId, "c1") to encoded))
            .read(storyId, "enc:${manifest()}")
        assertTrue(result is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
        result as ReadOnlySchema2MessageArchiveReader.ReadResult.Available
        assertEquals(ReadOnlySchema2MessageArchiveReader.ChunkSource.SHARED_PREFERENCES, result.chunkSources.single())
    }

    @Test
    fun acceptsIdenticalCopiesInBothStoresButRejectsConflictingCopies() {
        val directory = tempDirectory()
        val storyId = "story-c"
        val logicalKey = key(storyId, "c1")
        val encoded = "enc:" + chunk(message("m1", 1L), message("m2", 2L))
        writeFileEntry(directory, logicalKey, encoded)

        val identical = reader(directory, mapOf(logicalKey to encoded)).read(storyId, "enc:${manifest()}")
        assertTrue(identical is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
        identical as ReadOnlySchema2MessageArchiveReader.ReadResult.Available
        assertEquals(ReadOnlySchema2MessageArchiveReader.ChunkSource.BOTH_IDENTICAL, identical.chunkSources.single())

        val conflicting = reader(directory, mapOf(logicalKey to "enc:other"))
            .read(storyId, "enc:${manifest()}")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.CONFLICTING_DUPLICATE_CHUNK,
            (conflicting as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
    }

    @Test
    fun pendingJournalBlocksReadsWithoutReplayingOrChangingIt() {
        val directory = tempDirectory()
        val journal = File(directory, "transaction.json")
        directory.mkdirs()
        journal.writeText("{\"schema\":1,\"updates\":[],\"removals\":[]}")
        val logicalKey = key("story-d", "c1")
        val result = reader(directory, mapOf(logicalKey to "enc:" + chunk(message("m1", 1L), message("m2", 2L))))
            .read("story-d", "enc:${manifest()}")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.PENDING_FILE_TRANSACTION,
            (result as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
        assertTrue(journal.isFile)
        assertEquals("{\"schema\":1,\"updates\":[],\"removals\":[]}", journal.readText())
    }

    @Test
    fun rejectsCorruptFileEntryInsteadOfSilentlyFallingBackToPreferences() {
        val directory = tempDirectory()
        val logicalKey = key("story-e", "c1")
        directory.mkdirs()
        File(directory, entryFileName(logicalKey)).writeText(
            JSONObject().put("key", "different-key").put("type", "string").put("value", "enc:ignored").toString()
        )
        val result = reader(directory, mapOf(logicalKey to "enc:" + chunk(message("m1", 1L), message("m2", 2L))))
            .read("story-e", "enc:${manifest()}")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.INVALID_FILE_ENTRY,
            (result as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
    }

    @Test
    fun rejectsMissingChunksAndUnsupportedSchema() {
        val missing = reader(tempDirectory(), emptyMap()).read("story-f", "enc:${manifest()}")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.MISSING_CHUNK,
            (missing as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )

        val schema1 = reader(tempDirectory(), emptyMap()).read(
            "story-f",
            "enc:${manifest(schema = 1)}"
        )
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.UNSUPPORTED_SCHEMA,
            (schema1 as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
    }

    @Test
    fun rejectsMalformedPrivacyScopeInsteadOfConvertingItToPublic() {
        val directory = tempDirectory()
        val storyId = "story-g"
        val malformedMessage = message("m1", 1L).put("privateReaders", "Azazel")
        val encoded = "enc:" + chunk(
            malformedMessage,
            message("m2", 2L)
        )
        val result = reader(directory, mapOf(key(storyId, "c1") to encoded))
            .read(storyId, "enc:${manifest()}")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.INVALID_MESSAGE,
            (result as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
    }

    @Test
    fun rejectsMismatchedSequenceRangesAndChunkBoundaries() {
        val directory = tempDirectory()
        val storyId = "story-h"
        val encoded = "enc:" + chunk(message("m1", 1L), message("m2", 2L))
        val badRange = manifest(first = listOf(9L), last = listOf(10L))
        val result = reader(directory, mapOf(key(storyId, "c1") to encoded))
            .read(storyId, "enc:$badRange")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.ARCHIVE_INTEGRITY_FAILURE,
            (result as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )

        val multiManifest = manifest(
            ids = listOf("c1", "c2"),
            count = 3,
            first = listOf(1L, 3L),
            last = listOf(2L, 3L)
        )
        val twoMessagesInFirstChunk = "enc:" + chunk(message("m1", 1L), message("m2", 2L))
        val oneMessageInSecondChunk = "enc:" + chunk(message("m3", 3L))
        val multiPrefs = mapOf(
            key(storyId, "c1") to twoMessagesInFirstChunk,
            key(storyId, "c2") to oneMessageInSecondChunk
        )
        val valid = reader(directory, multiPrefs).read(storyId, "enc:$multiManifest")
        assertTrue(valid is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
    }

    @Test
    fun acceptsSchema2ManifestWithoutSequenceIndexAsReadOnlyReconstruction() {
        val directory = tempDirectory()
        val storyId = "story-i"
        val encoded = "enc:" + chunk(message("m1", 1L), message("m2", 2L))
        val manifestWithoutRanges = JSONObject(manifest())
            .put("chunkFirstSequences", JSONArray())
            .put("chunkLastSequences", JSONArray())
            .toString()
        val result = reader(directory, mapOf(key(storyId, "c1") to encoded))
            .read(storyId, "enc:$manifestWithoutRanges")
        assertTrue(result is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
    }

    @Test
    fun preservesLegacyUnclassifiedAndExplicitPublicPrivacyScopes() {
        val directory = tempDirectory()
        val storyId = "story-privacy"
        val payload = "enc:" + chunk(
            message("m1", 1L, null),
            message("m2", 2L, emptyList())
        )
        val result = reader(directory, mapOf(key(storyId, "c1") to payload))
            .read(storyId, "enc:${manifest()}")
        assertTrue(result is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
        result as ReadOnlySchema2MessageArchiveReader.ReadResult.Available
        assertEquals(null, result.messages[0].privateReaders)
        assertEquals(emptyList<String>(), result.messages[1].privateReaders)
    }

    @Test
    fun rejectsFractionalSequencesAndTrailingJsonPayload() {
        val directory = tempDirectory()
        val storyId = "story-strict"
        val fractional = message("m1", 1L).put("sequence", 1.5)
        val fractionalPayload = "enc:" + chunk(fractional, message("m2", 2L))
        val fractionalResult = reader(
            directory,
            mapOf(key(storyId, "c1") to fractionalPayload)
        ).read(storyId, "enc:${manifest()}")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.INVALID_MESSAGE,
            (fractionalResult as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )

        val trailingPayload = "enc:" + chunk(message("m1", 1L), message("m2", 2L)) + " []"
        val trailingResult = reader(
            directory,
            mapOf(key(storyId, "c1") to trailingPayload)
        ).read(storyId, "enc:${manifest()}")
        assertEquals(
            ReadOnlySchema2MessageArchiveReader.Reason.INVALID_CHUNK_JSON,
            (trailingResult as ReadOnlySchema2MessageArchiveReader.ReadResult.Unavailable).reason
        )
    }

    @Test
    fun emptySchema2ArchiveIsValidWithoutChunks() {
        val result = reader(tempDirectory(), emptyMap()).read(
            "story-empty",
            "enc:${manifest(ids = emptyList(), count = 0, first = emptyList(), last = emptyList())}"
        )
        assertTrue(result is ReadOnlySchema2MessageArchiveReader.ReadResult.Available)
        result as ReadOnlySchema2MessageArchiveReader.ReadResult.Available
        assertTrue(result.messages.isEmpty())
    }
}
