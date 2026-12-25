package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryIndexRecoveryScannerTest {
    @Test
    fun isolatesInvalidRecordWithoutDiscardingValidNeighbours() {
        val source = JSONArray()
            .put(JSONObject().put("id", "one").put("title", "First"))
            .put(JSONObject().put("id", "broken").put("title", 42))
            .put(JSONObject().put("id", "three").put("title", "Third"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(3, report.records.size)
        assertEquals(2, report.validCount)
        assertEquals(1, report.invalidCount)
        assertEquals(listOf("one", "three"), report.validStories.map { it.id })
        assertNull(report.records[0].serializedJson)
        assertEquals(StoryIndexRecordStatus.INVALID, report.records[1].status)
        assertTrue(report.records[1].serializedJson.orEmpty().contains("\"title\":42"))
    }

    @Test
    fun marksEveryRecordWithDuplicateIdAsAmbiguous() {
        val source = JSONArray()
            .put(JSONObject().put("id", "same").put("title", "First"))
            .put(JSONObject().put("id", "same").put("title", "Second"))
            .put(JSONObject().put("id", "other").put("title", "Third"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(1, report.validCount)
        assertEquals(2, report.invalidCount)
        assertEquals(StoryIndexRecordStatus.DUPLICATE_ID, report.records[0].status)
        assertEquals(StoryIndexRecordStatus.DUPLICATE_ID, report.records[1].status)
        assertEquals(listOf("other"), report.validStories.map { it.id })
    }

    @Test
    fun reportsLegacyRecordWithoutStableIdInsteadOfInventingOne() {
        val source = JSONArray().put(JSONObject().put("title", "Legacy"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(1, report.needsIdMigrationCount)
        assertEquals(StoryIndexRecordStatus.NEEDS_ID_MIGRATION, report.records.single().status)
        assertTrue(report.validStories.isEmpty())
        assertNull(report.records.single().story)
    }

    @Test
    fun flagsEveryLegacyRecordWithoutIdIndependently() {
        val source = JSONArray()
            .put(JSONObject().put("title", "Legacy one"))
            .put(JSONObject().put("id", " ").put("title", "Legacy two"))
            .put(JSONObject().put("id", JSONObject.NULL).put("title", "Legacy three"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(3, report.needsIdMigrationCount)
        assertEquals(0, report.validCount)
        assertEquals(0, report.invalidCount)
        assertTrue(report.validStories.isEmpty())
        assertTrue(report.records.all { it.status == StoryIndexRecordStatus.NEEDS_ID_MIGRATION })
        assertTrue(report.records.all { it.story == null })
    }

    @Test
    fun marksBlankIdsForMigrationButRejectsWronglyTypedIds() {
        val source = JSONArray()
            .put(JSONObject().put("id", "   ").put("title", "Legacy"))
            .put(JSONObject().put("id", 42).put("title", "Malformed"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(1, report.needsIdMigrationCount)
        assertEquals(StoryIndexRecordStatus.NEEDS_ID_MIGRATION, report.records[0].status)
        assertEquals(StoryIndexRecordStatus.INVALID, report.records[1].status)
        assertNull(report.records[0].story)
        assertNull(report.records[1].story)
    }

    @Test
    fun rejectsNonObjectEntriesIndividually() {
        val source = JSONArray()
            .put(JSONObject().put("id", "valid").put("title", "Valid"))
            .put("not-an-object")

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(1, report.validCount)
        assertEquals(1, report.invalidCount)
        assertEquals(StoryIndexRecordStatus.INVALID, report.records[1].status)
        assertEquals("\"not-an-object\"", report.records[1].serializedJson)
    }

    @Test
    fun scanningDoesNotMutateSourceArrayOrRewriteRecords() {
        val source = JSONArray()
            .put(JSONObject().put("id", "keep").put("title", "Keep"))
            .put(JSONObject().put("id", "bad").put("title", false))
        val before = source.toString()

        StoryIndexRecoveryScanner.scan(source)

        assertEquals(before, source.toString())
        assertFalse(source.getJSONObject(0).has("recovered"))
    }

    @Test
    fun rejectsMalformedCharacterCatalogWithoutLosingRawRecord() {
        val damaged = JSONObject()
            .put("id", "characters-broken")
            .put("title", "Story")
            .put("characters", JSONArray().put(JSONObject().put("id", 7).put("name", "Mira")))
        val source = JSONArray().put(damaged)

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(1, report.invalidCount)
        assertEquals(StoryIndexRecordStatus.INVALID, report.records.single().status)
        assertTrue(report.records.single().serializedJson.orEmpty().contains("\"characters\""))
        assertTrue(report.validStories.isEmpty())
    }
}
