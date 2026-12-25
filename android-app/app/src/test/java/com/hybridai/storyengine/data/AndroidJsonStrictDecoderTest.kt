package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Runs against Android's libcore JSON implementation rather than the host org.json artifact.
 *
 * Android JSONObject.getString() coerces numeric values to strings. Persisted decoders must
 * therefore use get() plus an explicit String type check when validating stored schema.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidJsonStrictDecoderTest {
    @Test
    fun androidGetStringCoercesNumericValues() {
        val json = JSONObject().put("value", 17)

        assertEquals("17", json.getString("value"))
    }

    @Test
    fun strictCharacterDecoderRejectsNumericIdentityOnAndroid() {
        val characters = JSONArray().put(
            JSONObject()
                .put("id", 17)
                .put("name", "Mira")
        )

        assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(characters)
        }
    }

    @Test
    fun strictCharacterDecoderRejectsNumericAliasesOnAndroid() {
        val characters = JSONArray().put(
            JSONObject()
                .put("id", "mira")
                .put("name", "Mira")
                .put("aliases", JSONArray().put(17))
        )

        assertThrows(IllegalArgumentException::class.java) {
            StoryCharacterJson.decodeStrict(characters)
        }
    }
    @Test
    fun strictStoryDecoderRejectsNumericOptionalScalarOnAndroid() {
        val stories = JSONArray().put(
            JSONObject()
                .put("id", "story-1")
                .put("title", "La historia")
                .put("premise", 17)
        )

        assertThrows(IllegalArgumentException::class.java) {
            PersistedStoryDecoder.decode(stories)
        }
    }

    @Test
    fun strictStoryDecoderRejectsNumericRequiredTitleOnAndroid() {
        val stories = JSONArray().put(
            JSONObject()
                .put("id", "story-1")
                .put("title", 17)
        )

        assertThrows(IllegalArgumentException::class.java) {
            PersistedStoryDecoder.decode(stories)
        }
    }

}
