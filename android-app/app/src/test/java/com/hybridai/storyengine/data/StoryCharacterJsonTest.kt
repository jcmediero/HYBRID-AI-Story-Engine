package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StoryCharacterJsonTest {
    @Test
    fun strictDecoderAcceptsValidRecordsAndLegacyMissingAliases() {
        val array = JSONArray().put(
            JSONObject().put("id", "murray").put("name", "Murray")
                .put("description", "General")
        )

        val decoded = StoryCharacterJson.decodeStrict(array)

        assertEquals(1, decoded.size)
        assertEquals("Murray", decoded.single().name)
        assertEquals(emptyList<String>(), decoded.single().aliases)
    }

    @Test
    fun strictDecoderRejectsNonObjectEntriesInsteadOfDroppingThem() {
        val array = JSONArray()
            .put(JSONObject().put("id", "murray").put("name", "Murray"))
            .put("corrupt-entry")

        assertThrows(Exception::class.java) {
            StoryCharacterJson.decodeStrict(array)
        }
    }

    @Test
    fun strictDecoderRejectsDuplicateIds() {
        val array = JSONArray()
            .put(JSONObject().put("id", "same").put("name", "Murray"))
            .put(JSONObject().put("id", "same").put("name", "Liana"))

        assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(array)
        }
    }

    @Test
    fun strictDecoderRejectsMalformedAliasContainer() {
        val array = JSONArray().put(
            JSONObject().put("id", "murray").put("name", "Murray").put("aliases", "not-an-array")
        )

        assertThrows(Exception::class.java) {
            StoryCharacterJson.decodeStrict(array)
        }
    }

    @Test
    fun strictDecoderRejectsCrossCharacterNameAndAliasCollisions() {
        val array = JSONArray()
            .put(JSONObject().put("id", "murray").put("name", "Murray")
                .put("aliases", JSONArray().put("The General")))
            .put(JSONObject().put("id", "other").put("name", "The General"))

        assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(array)
        }
    }

    @Test
    fun strictDecoderRejectsNonStringOptionalFields() {
        val array = JSONArray().put(
            JSONObject().put("id", "murray").put("name", "Murray")
                .put("description", JSONObject().put("unexpected", true))
        )

        assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(array)
        }
    }

    @Test
    fun strictDecoderRejectsDuplicateAliasesAfterNormalization() {
        val array = JSONArray().put(
            JSONObject().put("id", "murray").put("name", "Murray")
                .put("aliases", JSONArray().put("The General").put(" the   general "))
        )

        assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(array)
        }
    }

    @Test
    fun tolerantDecoderRemainsAvailableForNonPersistenceCallers() {
        val array = JSONArray().put("legacy-noise")
        assertEquals(emptyList<StoryCharacter>(), StoryCharacterJson.decode(array))
    }
}
