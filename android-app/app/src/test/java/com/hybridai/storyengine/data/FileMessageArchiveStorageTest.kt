package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileMessageArchiveStorageTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun commitsTypedValuesAndReadsThemAfterReopen() {
        val directory = temporaryFolder.newFolder("archive")
        val first = FileMessageArchiveStorage(directory)

        assertTrue(first.commit(
            updates = mapOf(
                "messages_story_a" to "ciphertext",
                "message_sequence_counter_story" to 42L,
                "message_sequence_schema_story" to 1,
                "memory_update_pending_story" to true
            )
        ))

        val reopened = FileMessageArchiveStorage(directory)
        assertEquals("ciphertext", reopened.getString("messages_story_a"))
        assertEquals(
            setOf("messages_story_a"),
            reopened.keysWithPrefix("messages_story_")
        )
    }

    @Test
    fun removalAndReplacementAreAppliedTogether() {
        val directory = temporaryFolder.newFolder("archive")
        val storage = FileMessageArchiveStorage(directory)
        assertTrue(storage.commit(mapOf("old_key" to "old", "keep_key" to "keep")))

        assertTrue(storage.commit(
            updates = mapOf("new_key" to "new"),
            removals = setOf("old_key")
        ))

        assertNull(storage.getString("old_key"))
        assertEquals("new", storage.getString("new_key"))
        assertEquals("keep", storage.getString("keep_key"))
    }

    @Test
    fun replaysAnInterruptedTransactionBeforeExposingValues() {
        val directory = temporaryFolder.newFolder("archive")
        val journal = JSONObject()
            .put("schema", 1)
            .put("updates", JSONArray().put(
                JSONObject()
                    .put("key", "messages_story")
                    .put("type", "string")
                    .put("value", "cipher:recovered")
            ))
            .put("removals", JSONArray().put("obsolete_key"))
        directory.resolve("transaction.json").writeText(journal.toString())

        val storage = FileMessageArchiveStorage(directory)
        assertEquals("cipher:recovered", storage.getString("messages_story"))
        assertFalse(directory.resolve("transaction.json").exists())
    }

    @Test
    fun keysWithPrefixReturnsOnlyMatchingLogicalKeys() {
        val directory = temporaryFolder.newFolder("archive")
        val storage = FileMessageArchiveStorage(directory)
        assertTrue(storage.commit(mapOf(
            "messages_chunk_story_a" to "one",
            "messages_chunk_story_b" to "two",
            "messages_chunk_other_a" to "three"
        )))

        assertEquals(
            setOf("messages_chunk_story_a", "messages_chunk_story_b"),
            storage.keysWithPrefix("messages_chunk_story_")
        )
    }
}
