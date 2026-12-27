package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest

class MessageArchiveFileStorageDiagnosticTest {
    private val directory = Files.createTempDirectory("message-archive-diagnostic").toFile()

    @After
    fun cleanUp() {
        directory.deleteRecursively()
    }

    @Test
    fun findsReferencedEntriesWithoutChangingFiles() {
        val storyId = "story-a"
        val firstKey = "messages_chunk_" + storyId + "_chunk-1"
        val secondKey = "messages_chunk_" + storyId + "_chunk-2"
        writeEntry(firstKey, "encrypted-one")
        writeEntry(secondKey, "encrypted-two")
        writeEntry("messages_chunk_other-story_chunk-3", "other-story")
        val before = directory.listFiles()!!.associate { it.name to it.readBytes().toList() }

        val result = MessageArchiveFileStorageDiagnosticReader.inspect(
            directory,
            storyId,
            listOf("chunk-1", "chunk-2")
        )

        assertTrue(result.directoryPresent)
        assertFalse(result.journalPresent)
        assertEquals(2, result.referencedChunkCount)
        assertEquals(2, result.existingReferencedChunkCount)
        assertEquals(0, result.missingReferencedChunkCount)
        assertEquals(0, result.unreadableReferencedChunkCount)
        assertNull(result.issue)
        val after = directory.listFiles()!!.associate { it.name to it.readBytes().toList() }
        assertEquals(before, after)
    }

    @Test
    fun reportsMissingAndUnreadableEntriesSeparately() {
        val storyId = "story-b"
        writeEntry("messages_chunk_" + storyId + "_present", "ciphertext")
        File(directory, entryName("messages_chunk_" + storyId + "_broken"))
            .writeText("{not-json", StandardCharsets.UTF_8)

        val result = MessageArchiveFileStorageDiagnosticReader.inspect(
            directory,
            storyId,
            listOf("present", "missing", "broken")
        )

        assertEquals(3, result.referencedChunkCount)
        assertEquals(1, result.existingReferencedChunkCount)
        assertEquals(1, result.missingReferencedChunkCount)
        assertEquals(1, result.unreadableReferencedChunkCount)
        assertEquals("FILE_ENTRY_UNREADABLE", result.issue)
    }

    @Test
    fun doesNotReplayOrModifyPendingTransactionJournal() {
        val key = "messages_chunk_story-c_chunk-1"
        val journal = File(directory, "transaction.json")
        journal.writeText(
            JSONObject()
                .put("schema", 1)
                .put("updates", JSONArray().put(
                    JSONObject().put("key", key).put("type", "string").put("value", "ciphertext")
                ))
                .put("removals", JSONArray())
                .toString(),
            StandardCharsets.UTF_8
        )
        val before = journal.readBytes().toList()

        val result = MessageArchiveFileStorageDiagnosticReader.inspect(
            directory,
            "story-c",
            listOf("chunk-1")
        )

        assertTrue(result.journalPresent)
        assertEquals("PENDING_FILE_TRANSACTION", result.issue)
        assertNull(result.existingReferencedChunkCount)
        assertNull(result.missingReferencedChunkCount)
        assertEquals(before, journal.readBytes().toList())
        assertFalse(File(directory, entryName(key)).exists())
    }

    @Test
    fun reportsMissingDirectoryWithoutCreatingIt() {
        val missing = File(directory, "does-not-exist")
        val result = MessageArchiveFileStorageDiagnosticReader.inspect(
            missing,
            "story-d",
            listOf("chunk-1", "chunk-2")
        )
        assertFalse(result.directoryPresent)
        assertEquals(0, result.existingReferencedChunkCount)
        assertEquals(2, result.missingReferencedChunkCount)
        assertFalse(missing.exists())
    }

    private fun writeEntry(key: String, value: String) {
        File(directory, entryName(key)).writeText(
            JSONObject().put("key", key).put("type", "string").put("value", value).toString(),
            StandardCharsets.UTF_8
        )
    }

    private fun entryName(key: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) } + ".entry"
}
