package com.hybridai.storyengine.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultStoreStoryIndexMigrationTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private val preferencesName = "vault_story_index_migration_test"
    private val preferences
        get() = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    private lateinit var vault: VaultStore

    @Before
    fun setUp() {
        preferences.edit().clear().commit()
        vault = VaultStore(
            context = context,
            preferencesName = preferencesName,
            alias = "unused-test-alias",
            encryptOverride = { it },
            decryptOverride = { it }
        )
    }

    @After
    fun tearDown() {
        preferences.edit().clear().commit()
    }

    @Test
    fun readMigrationPreservesUnknownFieldsAndAppliesDeletionTombstones() {
        val source = JSONArray()
            .put(
                JSONObject()
                    .put("id", " ")
                    .put("title", "Legacy")
                    .put("futureMetadata", JSONObject()
                        .put("revision", 12)
                        .put("labels", JSONArray().put("one").put("two")))
                    .put("characters", JSONArray().put(
                        JSONObject()
                            .put("id", "npc-1")
                            .put("name", "Liana")
                            .put("futureCharacterField", JSONObject().put("enabled", true))
                    ))
            )
            .put(
                JSONObject()
                    .put("id", "keep-2")
                    .put("title", "Modern")
                    .put("futureScalar", 73)
            )
            .put(
                JSONObject()
                    .put("id", "deleted-3")
                    .put("title", "Deleted")
                    .put("futureDeletedField", "must not return")
            )
        preferences.edit()
            .putString("stories", source.toString())
            .putStringSet("deleted_story_ids", setOf("deleted-3"))
            .commit()

        val stories = vault.readStories()

        assertEquals(listOf("Legacy", "Modern"), stories.map { it.title })
        assertTrue(stories.first().id.isNotBlank())
        assertEquals("keep-2", stories.last().id)

        val persisted = JSONArray(preferences.getString("stories", null))
        assertEquals(2, persisted.length())
        val migratedLegacy = persisted.getJSONObject(0)
        assertEquals(stories.first().id, migratedLegacy.getString("id"))
        assertEquals(12, migratedLegacy.getJSONObject("futureMetadata").getInt("revision"))
        assertEquals(
            listOf("one", "two"),
            (0 until migratedLegacy.getJSONObject("futureMetadata").getJSONArray("labels").length())
                .map { migratedLegacy.getJSONObject("futureMetadata").getJSONArray("labels").getString(it) }
        )
        val character = migratedLegacy.getJSONArray("characters").getJSONObject(0)
        assertTrue(character.getJSONObject("futureCharacterField").getBoolean("enabled"))
        assertEquals(73, persisted.getJSONObject(1).getInt("futureScalar"))
        assertFalse((0 until persisted.length()).any {
            persisted.getJSONObject(it).getString("id") == "deleted-3"
        })
        assertEquals(setOf("deleted-3"), preferences.getStringSet("deleted_story_ids", emptySet()))
    }

    @Test
    fun rejectedMigrationCommitPropagatesAndPreservesOriginalIndex() {
        val original = """[{"id":" ","title":"Legacy","future":{"keep":true}}]"""
        preferences.edit().putString("stories", original).commit()
        val rejectingVault = VaultStore(
            context = context,
            preferencesName = preferencesName,
            alias = "unused-test-alias",
            encryptOverride = { it },
            decryptOverride = { it },
            migrationCommitOverride = { attemptedValue ->
                // Model SharedPreferences' in-memory update before a failed disk commit.
                preferences.edit().putString("stories", attemptedValue).apply()
                false
            }
        )

        assertThrows(IllegalStateException::class.java) {
            rejectingVault.readStories()
        }
        assertEquals(original, preferences.getString("stories", null))
    }

    @Test
    fun ordinaryStoryUpdatePreservesUnknownStoryAndCharacterFields() {
        val original = JSONArray().put(
            JSONObject()
                .put("id", "story-1")
                .put("title", "Before")
                .put("premise", "Premise")
                .put("futureMetadata", JSONObject().put("revision", 19))
                .put("characters", JSONArray().put(
                    JSONObject()
                        .put("id", "npc-1")
                        .put("name", "Liana")
                        .put("aliases", JSONArray())
                        .put("futureCharacterField", JSONObject().put("enabled", true))
                ))
        ).toString()
        preferences.edit().putString("stories", original).commit()

        val existing = vault.readStories().single()
        vault.writeStories(listOf(existing.copy(title = "After")))

        val persisted = JSONArray(preferences.getString("stories", null)).getJSONObject(0)
        assertEquals("After", persisted.getString("title"))
        assertEquals(19, persisted.getJSONObject("futureMetadata").getInt("revision"))
        assertTrue(
            persisted.getJSONArray("characters").getJSONObject(0)
                .getJSONObject("futureCharacterField").getBoolean("enabled")
        )
    }

    @Test
    fun deletingOneStoryPreservesUnknownFieldsOnRemainingStories() {
        val original = JSONArray()
            .put(JSONObject().put("id", "delete-me").put("title", "Delete").put("premise", "P"))
            .put(
                JSONObject()
                    .put("id", "keep-me")
                    .put("title", "Keep")
                    .put("premise", "P")
                    .put("futureMetadata", JSONArray().put("retain"))
                    .put("characters", JSONArray().put(
                        JSONObject()
                            .put("id", "npc-2")
                            .put("name", "Az")
                            .put("aliases", JSONArray())
                            .put("futureCharacterField", "retain")
                    ))
            )
            .toString()
        preferences.edit().putString("stories", original).commit()

        vault.deleteStory("delete-me")

        val persisted = JSONArray(preferences.getString("stories", null))
        assertEquals(1, persisted.length())
        val remaining = persisted.getJSONObject(0)
        assertEquals("keep-me", remaining.getString("id"))
        assertEquals("retain", remaining.getJSONArray("futureMetadata").getString(0))
        assertEquals(
            "retain",
            remaining.getJSONArray("characters").getJSONObject(0).getString("futureCharacterField")
        )
    }

    @Test
    fun archiveRewriteRetainsPublishedLegacyCompatibilityBlob() {
        val messages = listOf(
            ChatMessage(
                id = "message-1",
                role = "user",
                text = "Hola",
                timestamp = 1L,
                sequence = 1L
            )
        )

        vault.writeArchivedMessages("story-compat", messages)
        val rewritten = messages.map { it.copy(text = "Hola corregido") }

        val written = vault.writeArchivedMessages("story-compat", rewritten)

        assertEquals(rewritten, written)
        val legacy = preferences.getString("messages_story-compat", null)
        assertTrue("Compatibility blob should remain after archive rewrite.", !legacy.isNullOrBlank())
        assertTrue(legacy!!.contains("Hola corregido"))
        assertEquals(rewritten, vault.readAllArchivedMessages("story-compat"))
    }

    @Test
    fun deletingStoryWithUnreferencedPreferenceChunksFailsWithoutMutation() {
        val stories = JSONArray().put(
            JSONObject().put("id", "story-protected").put("title", "Protected").put("premise", "P")
        ).toString()
        val orphanChunk = "ciphertext-that-must-survive"
        preferences.edit()
            .putString("stories", stories)
            .putString("messages_chunk_story-protected_orphan", orphanChunk)
            .commit()

        assertThrows(IllegalStateException::class.java) {
            vault.deleteStory("story-protected")
        }

        assertEquals(stories, preferences.getString("stories", null))
        assertEquals(
            orphanChunk,
            preferences.getString("messages_chunk_story-protected_orphan", null)
        )
        assertFalse(
            preferences.getStringSet("deleted_story_ids", emptySet())
                .orEmpty().contains("story-protected")
        )
    }

    @Test
    fun missingManifestWithHistoricalPreferenceChunksDoesNotInitializeEmptyArchive() {
        val orphanChunk = "ciphertext-that-must-survive"
        preferences.edit()
            .putString("messages_chunk_story-orphan_chunk-1", orphanChunk)
            .commit()

        assertThrows(IllegalStateException::class.java) {
            vault.readAllArchivedMessages("story-orphan")
        }

        assertFalse(preferences.contains("messages_manifest_story-orphan"))
        assertEquals(
            orphanChunk,
            preferences.getString("messages_chunk_story-orphan_chunk-1", null)
        )
    }

    @Test
    fun archiveRewritePreservesPrivateReadersInArchiveAndLegacyCompatibilityBlob() {
        val storyId = "privacy-round-trip"
        val messages = listOf(
            ChatMessage(
                role = "user",
                text = "Azazel, esto queda entre nosotros.",
                sequence = 1L,
                privateReaders = listOf("Azazel")
            ),
            ChatMessage(
                role = "assistant",
                text = "El pacto seguirá oculto.",
                sequence = 2L,
                privateReaders = listOf("Azazel")
            ),
            ChatMessage(
                role = "user",
                text = "La muralla está reforzada.",
                sequence = 3L,
                privateReaders = emptyList()
            )
        )

        val written = vault.writeArchivedMessages(storyId, messages)
        val restored = vault.readAllArchivedMessages(storyId)!!
        val legacy = JSONArray(preferences.getString("messages_$storyId", null))

        assertEquals(messages, written)
        assertEquals(messages, restored)
        assertEquals(
            listOf("Azazel"),
            (0 until 2).map { index ->
                val readers = legacy.getJSONObject(index).getJSONArray("privateReaders")
                (0 until readers.length()).map(readers::getString)
            }.first()
        )
        assertEquals(
            listOf("Azazel"),
            (0 until legacy.getJSONObject(1).getJSONArray("privateReaders").length())
                .map(legacy.getJSONObject(1).getJSONArray("privateReaders")::getString)
        )
        assertEquals(0, legacy.getJSONObject(2).getJSONArray("privateReaders").length())
    }

    @Test
    fun readingIndexWithoutMigrationDoesNotRewriteOriginalJson() {
        val original = """[{"id":"stable","title":"Stable","future":{"keep":true}}]"""
        preferences.edit().putString("stories", original).commit()

        val stories = vault.readStories()

        assertEquals(listOf("stable"), stories.map { it.id })
        assertEquals(original, preferences.getString("stories", null))
    }
}
