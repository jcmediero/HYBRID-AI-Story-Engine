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

class FileMessageArchiveDiagnosticTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun locatesReferencedChunksInHistoricalPrivateFileStoreWithoutReadingValues() {
        val directory = temporaryFolder.newFolder("message_archive_chunks")
        writeEntry(directory, "messages_chunk_story_a", "ciphertext-a")
        writeEntry(directory, "messages_chunk_story_b", "ciphertext-b")
        writeEntry(directory, "messages_chunk_other_c", "ciphertext-c")

        val result = FileMessageArchiveDiagnostic.inspect(
            directory = directory,
            storyId = "story",
            referencedChunkIds = listOf("a", "b", "missing")
        )

        assertTrue(result.directoryPresent)
        assertEquals(2, result.storedStoryChunkCount)
        assertEquals(2, result.referencedChunkCount)
        assertEquals(1, result.missingReferencedChunkCount)
        assertEquals(0, result.invalidEntryCount)
        assertFalse(result.transactionJournalPresent)
        assertEquals(null, result.issue)
    }

    @Test
    fun reportsPendingJournalWithoutReplayingOrDeletingIt() {
        val directory = temporaryFolder.newFolder("message_archive_chunks")
        writeEntry(directory, "messages_chunk_story_a", "ciphertext-a")
        val journal = directory.resolve("transaction.json")
        journal.writeText(
            """{"schema":1,"updates":[],"removals":[]}""",
            StandardCharsets.UTF_8
        )

        val result = FileMessageArchiveDiagnostic.inspect(
            directory = directory,
            storyId = "story",
            referencedChunkIds = listOf("a", "b")
        )

        assertTrue(result.transactionJournalPresent)
        assertEquals("PENDING_FILE_TRANSACTION", result.issue)
        assertTrue(journal.isFile)
        assertTrue(directory.listFiles().orEmpty().any { it.name.endsWith(".entry") })
    }

    @Test
    fun countsMalformedEntryRecordsWithoutExposingTheirContents() {
        val directory = temporaryFolder.newFolder("message_archive_chunks")
        directory.resolve("malformed.entry").writeText("not-json", StandardCharsets.UTF_8)
        writeEntry(directory, "messages_chunk_story_a", "private-ciphertext")

        val result = FileMessageArchiveDiagnostic.inspect(
            directory = directory,
            storyId = "story",
            referencedChunkIds = listOf("a")
        )

        assertEquals(1, result.storedStoryChunkCount)
        assertEquals(1, result.referencedChunkCount)
        assertEquals(1, result.invalidEntryCount)
        assertEquals("INVALID_FILE_ENTRIES", result.issue)
    }

    @Test
    fun missingDirectoryDoesNotAttemptToCreateIt() {
        val directory = temporaryFolder.root.resolve("not-created")

        val result = FileMessageArchiveDiagnostic.inspect(
            directory = directory,
            storyId = "story",
            referencedChunkIds = listOf("a", "b")
        )

        assertFalse(result.directoryPresent)
        assertEquals(0, result.storedStoryChunkCount)
        assertEquals(0, result.referencedChunkCount)
        assertEquals(2, result.missingReferencedChunkCount)
        assertFalse(directory.exists())
    }

    private fun writeEntry(directory: java.io.File, key: String, encryptedValue: String) {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        directory.resolve("$digest.entry").writeText(
            JSONObject()
                .put("key", key)
                .put("type", "string")
                .put("value", encryptedValue)
                .toString(),
            StandardCharsets.UTF_8
        )
    }
}
