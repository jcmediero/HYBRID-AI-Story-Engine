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
            migrationCommitOverride = { false }
        )

        assertThrows(IllegalStateException::class.java) {
            rejectingVault.readStories()
        }
        assertEquals(original, preferences.getString("stories", null))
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
