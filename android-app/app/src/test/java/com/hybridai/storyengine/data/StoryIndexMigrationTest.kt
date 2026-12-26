package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryIndexMigrationTest {
    @Test
    fun migrationPreservesUnknownTopLevelAndNestedFields() {
        val source = JSONArray()
            .put(
                JSONObject()
                    .put("title", "Legacy")
                    .put("id", " ")
                    .put("futureMetadata", JSONObject()
                        .put("schemaVersion", 9)
                        .put("flags", JSONArray().put("alpha").put("beta")))
            )
            .put(
                JSONObject()
                    .put("title", "Modern")
                    .put("id", "story-modern")
                    .put("futureScalar", 42)
            )
        val stories = listOf(
            Story(title = "Legacy", premise = "", id = "generated-id"),
            Story(title = "Modern", premise = "", id = "story-modern")
        )

        val migrated = JSONArray(
            StoryIndexMigration.encodePreservingUnknownFields(
                source = source,
                migratedStories = stories,
                deletedStoryIds = emptySet()
            )
        )

        assertEquals(2, migrated.length())
        val first = migrated.getJSONObject(0)
        assertEquals("generated-id", first.getString("id"))
        assertEquals(9, first.getJSONObject("futureMetadata").getInt("schemaVersion"))
        assertEquals(
            listOf("alpha", "beta"),
            (0 until first.getJSONObject("futureMetadata").getJSONArray("flags").length())
                .map { first.getJSONObject("futureMetadata").getJSONArray("flags").getString(it) }
        )
        assertEquals(42, migrated.getJSONObject(1).getInt("futureScalar"))
        assertEquals(" ", source.getJSONObject(0).getString("id"))
    }

    @Test
    fun migrationAppliesTombstonesWithoutDroppingOtherRecordsOrChangingSource() {
        val source = JSONArray()
            .put(JSONObject().put("id", "keep-a").put("title", "A").put("future", "preserve"))
            .put(JSONObject().put("id", "deleted").put("title", "B").put("future", "also parsed"))
            .put(JSONObject().put("id", "keep-c").put("title", "C"))
        val stories = listOf(
            Story(title = "A", premise = "", id = "keep-a"),
            Story(title = "B", premise = "", id = "deleted"),
            Story(title = "C", premise = "", id = "keep-c")
        )
        val original = source.toString()

        val migrated = JSONArray(
            StoryIndexMigration.encodePreservingUnknownFields(
                source = source,
                migratedStories = stories,
                deletedStoryIds = setOf("deleted")
            )
        )

        assertEquals(2, migrated.length())
        assertEquals("keep-a", migrated.getJSONObject(0).getString("id"))
        assertEquals("preserve", migrated.getJSONObject(0).getString("future"))
        assertEquals("keep-c", migrated.getJSONObject(1).getString("id"))
        assertFalse((0 until migrated.length()).any {
            migrated.getJSONObject(it).getString("id") == "deleted"
        })
        assertEquals(original, source.toString())
    }

    @Test
    fun rejectsMismatchedSourceAndDecodedStoryCounts() {
        val source = JSONArray().put(JSONObject().put("id", "one").put("title", "One"))

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            StoryIndexMigration.encodePreservingUnknownFields(
                source = source,
                migratedStories = emptyList(),
                deletedStoryIds = emptySet()
            )
        }
    }

    @Test
    fun rejectsBlankMigratedIds() {
        val source = JSONArray().put(JSONObject().put("title", "Legacy"))

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            StoryIndexMigration.encodePreservingUnknownFields(
                source = source,
                migratedStories = listOf(Story(title = "Legacy", premise = "", id = " ")),
                deletedStoryIds = emptySet()
            )
        }
    }
}
