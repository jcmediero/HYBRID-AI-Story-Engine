package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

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
        assertEquals(42L, reopened.getLong("message_sequence_counter_story"))
        assertEquals(1, reopened.getInt("message_sequence_schema_story"))
        assertTrue(reopened.getBoolean("memory_update_pending_story"))
        assertEquals(99L, reopened.getLong("missing_long", 99L))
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
        val storage = FileMessageArchiveStorage(directory)
        assertTrue(storage.commit(mapOf(
            "messages_story" to "cipher:old",
            "obsolete_key" to "remove-me"
        )))

        // Simulate a process death after the journal became durable and after
        // one of the intended writes had already reached its final file.
        val journal = JSONObject()
            .put("schema", 1)
            .put("updates", JSONArray()
                .put(JSONObject()
                    .put("key", "messages_story")
                    .put("type", "string")
                    .put("value", "cipher:recovered"))
                .put(JSONObject()
                    .put("key", "message_sequence_counter_story")
                    .put("type", "long")
                    .put("value", 42L)))
            .put("removals", JSONArray().put("obsolete_key"))
        directory.resolve("transaction.json").writeText(journal.toString())

        val reopened = FileMessageArchiveStorage(directory)
        assertEquals("cipher:recovered", reopened.getString("messages_story"))
        assertEquals(42L, reopened.getLong("message_sequence_counter_story"))
        assertEquals(setOf("messages_story"), reopened.keysWithPrefix("messages_"))
        assertFalse(directory.resolve("transaction.json").exists())
        assertFalse(reopened.keysWithPrefix("obsolete_key").isNotEmpty())
    }


    @Test
    fun failedJournalApplicationKeepsJournalForNextReadRecovery() {
        val directory = temporaryFolder.newFolder("archive")
        val key = "messages_chunk_story_blocked"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val blockedTarget = directory.resolve("$digest.entry")
        assertTrue(blockedTarget.mkdir())
        assertTrue(blockedTarget.resolve("blocker").writeText("prevent replacement").let { true })

        val storage = FileMessageArchiveStorage(directory)
        // The journal is durable, but applying its entry fails because the target
        // is a non-empty directory. The transaction must remain recoverable.
        assertTrue(storage.commit(mapOf(key to "cipher:recovered")))
        assertTrue(directory.resolve("transaction.json").isFile)

        blockedTarget.deleteRecursively()
        val reopened = FileMessageArchiveStorage(directory)
        assertEquals("cipher:recovered", reopened.getString(key))
        assertFalse(directory.resolve("transaction.json").exists())
    }

    @Test
    fun typedMetadataReadRejectsUnexpectedStoredType() {
        val directory = temporaryFolder.newFolder("archive")
        val storage = FileMessageArchiveStorage(directory)
        assertTrue(storage.commit(mapOf("message_sequence_counter_story" to "42")))

        try {
            storage.getLong("message_sequence_counter_story")
            fail("A string must not be silently accepted as a numeric sequence counter.")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("type mismatch"))
        }
    }


    @Test
    fun separateInstancesSerializeConcurrentTransactionsInTheSameDirectory() {
        val directory = temporaryFolder.newFolder("shared-archive")
        val first = FileMessageArchiveStorage(directory)
        val second = FileMessageArchiveStorage(directory)
        val start = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)
        val writers = listOf(first, second).mapIndexed { writerIndex, storage ->
            Thread {
                try {
                    start.await()
                    repeat(40) { index ->
                        val key = "writer_${writerIndex}_$index"
                        check(storage.commit(mapOf(key to "value-$writerIndex-$index")))
                    }
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                }
            }
        }

        writers.forEach(Thread::start)
        start.countDown()
        writers.forEach(Thread::join)
        failure.get()?.let { throw AssertionError("Concurrent archive write failed.", it) }

        val reopened = FileMessageArchiveStorage(directory)
        repeat(2) { writerIndex ->
            repeat(40) { index ->
                assertEquals(
                    "value-$writerIndex-$index",
                    reopened.getString("writer_${writerIndex}_$index")
                )
            }
        }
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
