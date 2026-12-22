package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridMessageArchiveStorageTest {
    private class MemoryStorage : MessageArchiveStorage {
        val values = linkedMapOf<String, Any>()
        var failNextCommit = false

        override fun getString(key: String): String? = values[key] as? String
        override fun getLong(key: String, defaultValue: Long): Long =
            values[key] as? Long ?: defaultValue
        override fun getInt(key: String, defaultValue: Int): Int =
            values[key] as? Int ?: defaultValue
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            values[key] as? Boolean ?: defaultValue

        override fun commit(updates: Map<String, Any>, removals: Set<String>): Boolean {
            if (failNextCommit) {
                failNextCommit = false
                return false
            }
            values.putAll(updates)
            removals.forEach(values::remove)
            return true
        }

        override fun keysWithPrefix(prefix: String): Set<String> =
            values.keys.filterTo(linkedSetOf()) { it.startsWith(prefix) }
    }

    @Test
    fun chunkWritesGoToFilesAndManifestMetadataStayInPreferences() {
        val preferences = MemoryStorage()
        val files = MemoryStorage()
        val storage = HybridMessageArchiveStorage(preferences, files)

        assertTrue(storage.commit(mapOf(
            "messages_chunk_story_1" to "ciphertext",
            "messages_manifest_story" to "manifest",
            "message_sequence_counter_story" to 12L
        )))

        assertEquals("ciphertext", files.getString("messages_chunk_story_1"))
        assertNull(preferences.getString("messages_chunk_story_1"))
        assertEquals("manifest", preferences.getString("messages_manifest_story"))
        assertEquals(12L, preferences.getLong("message_sequence_counter_story"))
    }

    @Test
    fun failedManifestPublicationLeavesOnlyAnUnreferencedFileChunk() {
        val preferences = MemoryStorage()
        val files = MemoryStorage()
        val storage = HybridMessageArchiveStorage(preferences, files)
        preferences.failNextCommit = true

        assertFalse(storage.commit(mapOf(
            "messages_chunk_story_1" to "ciphertext",
            "messages_manifest_story" to "manifest"
        )))

        assertEquals("ciphertext", files.getString("messages_chunk_story_1"))
        assertNull(preferences.getString("messages_manifest_story"))
    }

    @Test
    fun legacyChunksAreVerifiedBeforeTheirPreferenceCopiesAreRemoved() {
        val preferences = MemoryStorage()
        val files = MemoryStorage()
        preferences.values["messages_chunk_story_a"] = "encrypted-a"
        preferences.values["messages_chunk_story_b"] = "encrypted-b"
        preferences.values["message_sequence_counter_story"] = 2L
        val storage = HybridMessageArchiveStorage(preferences, files)

        assertTrue(storage.migrateChunks("messages_chunk_story_"))

        assertEquals("encrypted-a", files.getString("messages_chunk_story_a"))
        assertEquals("encrypted-b", files.getString("messages_chunk_story_b"))
        assertNull(preferences.getString("messages_chunk_story_a"))
        assertNull(preferences.getString("messages_chunk_story_b"))
        assertEquals(2L, preferences.getLong("message_sequence_counter_story"))
    }

    @Test
    fun failedChunkMigrationKeepsAllLegacyCopiesReadable() {
        val preferences = MemoryStorage()
        val files = MemoryStorage()
        preferences.values["messages_chunk_story_a"] = "encrypted-a"
        files.failNextCommit = true
        val storage = HybridMessageArchiveStorage(preferences, files)

        assertFalse(storage.migrateChunks("messages_chunk_story_"))
        assertEquals("encrypted-a", storage.getString("messages_chunk_story_a"))
        assertEquals("encrypted-a", preferences.getString("messages_chunk_story_a"))
    }

    @Test
    fun deleteRemovesManifestBeforeCleaningFileChunks() {
        val preferences = MemoryStorage()
        val files = MemoryStorage()
        preferences.values["messages_manifest_story"] = "manifest"
        files.values["messages_chunk_story_a"] = "encrypted-a"
        val storage = HybridMessageArchiveStorage(preferences, files)

        assertTrue(storage.commit(
            updates = emptyMap(),
            removals = setOf("messages_manifest_story", "messages_chunk_story_a")
        ))

        assertNull(preferences.getString("messages_manifest_story"))
        assertNull(files.getString("messages_chunk_story_a"))
    }
}
