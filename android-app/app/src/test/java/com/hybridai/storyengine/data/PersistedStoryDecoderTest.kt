package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistedStoryDecoderTest {
    @Test
    fun acceptsLegacyRecordAndAppliesOptionalDefaults() {
        val result = PersistedStoryDecoder.decode(
            JSONArray().put(JSONObject().put("title", "Legacy story"))
        )

        assertEquals(1, result.stories.size)
        assertEquals("Legacy story", result.stories.single().title)
        assertEquals("", result.stories.single().premise)
        assertEquals("balanced", result.stories.single().narratorStyleProfile)
        assertEquals("neutral", result.stories.single().narratorTone)
        assertEquals("invisible", result.stories.single().narratorPresenceMode)
        assertTrue(result.stories.single().id.isNotBlank())
        assertTrue(result.requiresIdMigration)
    }

    @Test
    fun acceptsExplicitNullOptionalFieldsAsLegacyDefaults() {
        val result = PersistedStoryDecoder.decode(
            JSONArray().put(
                JSONObject()
                    .put("title", "Nullable legacy")
                    .put("id", "story-1")
                    .put("premise", JSONObject.NULL)
                    .put("narratorTone", JSONObject.NULL)
            )
        )

        assertEquals("", result.stories.single().premise)
        assertEquals("neutral", result.stories.single().narratorTone)
        assertFalse(result.requiresIdMigration)
    }

    @Test
    fun preservesValidScalarFieldsAndExistingId() {
        val result = PersistedStoryDecoder.decode(
            JSONArray().put(
                JSONObject()
                    .put("title", "King")
                    .put("id", "story-king")
                    .put("premise", "A demon kingdom")
                    .put("characterName", "Alexander")
                    .put("narratorTone", "rough")
            )
        )

        val story = result.stories.single()
        assertEquals("story-king", story.id)
        assertEquals("A demon kingdom", story.premise)
        assertEquals("Alexander", story.characterName)
        assertEquals("rough", story.narratorTone)
        assertFalse(result.requiresIdMigration)
    }

    @Test
    fun migratesBlankLegacyIdButDoesNotReplaceValidId() {
        val result = PersistedStoryDecoder.decode(
            JSONArray()
                .put(JSONObject().put("title", "Old").put("id", " "))
                .put(JSONObject().put("title", "New").put("id", "kept"))
        )

        assertTrue(result.requiresIdMigration)
        assertNotEquals(" ", result.stories[0].id)
        assertEquals("kept", result.stories[1].id)
    }

    @Test
    fun multipleMissingIdsRemainMigrationPlaceholdersWhenGenerationIsDisabled() {
        val result = PersistedStoryDecoder.decode(
            JSONArray()
                .put(JSONObject().put("title", "Legacy A"))
                .put(JSONObject().put("title", "Legacy B").put("id", " "))
                .put(JSONObject().put("title", "Stable").put("id", "stable-id")),
            generateMissingIds = false
        )

        assertTrue(result.requiresIdMigration)
        assertEquals(listOf("", "", "stable-id"), result.stories.map { it.id })
    }

    @Test
    fun rejectsNonStringRequiredTitle() {
        val array = JSONArray().put(JSONObject().put("title", 42))
        assertThrows(IllegalArgumentException::class.java) {
            PersistedStoryDecoder.decode(array)
        }
    }

    @Test
    fun rejectsNonStringOptionalScalarInsteadOfCoercingIt() {
        val array = JSONArray().put(
            JSONObject().put("title", "Damaged").put("premise", JSONObject().put("unexpected", true))
        )
        assertThrows(IllegalArgumentException::class.java) {
            PersistedStoryDecoder.decode(array)
        }
    }

    @Test
    fun rejectsNonStringNarratorFields() {
        val array = JSONArray().put(
            JSONObject().put("title", "Damaged").put("narratorTone", 7)
        )
        assertThrows(IllegalArgumentException::class.java) {
            PersistedStoryDecoder.decode(array)
        }
    }

    @Test
    fun rejectsNonStringStoryId() {
        val array = JSONArray().put(JSONObject().put("title", "Damaged").put("id", true))
        assertThrows(IllegalArgumentException::class.java) {
            PersistedStoryDecoder.decode(array)
        }
    }

    @Test
    fun rejectsWrongCharactersContainerType() {
        val array = JSONArray().put(
            JSONObject().put("title", "Damaged").put("characters", "not-an-array")
        )
        assertThrows(Exception::class.java) {
            PersistedStoryDecoder.decode(array)
        }
    }

    @Test
    fun rejectsNonObjectStoryEntries() {
        val array = JSONArray().put(JSONObject().put("title", "Valid")).put("corrupt")
        assertThrows(Exception::class.java) {
            PersistedStoryDecoder.decode(array)
        }
    }
    @Test
    fun rejectsDuplicatePersistedStoryIds() {
        val array = JSONArray()
            .put(JSONObject().put("title", "First").put("id", "shared-id"))
            .put(JSONObject().put("title", "Second").put("id", "shared-id"))

        assertThrows(IllegalArgumentException::class.java) {
            PersistedStoryDecoder.decode(array)
        }
    }

}
