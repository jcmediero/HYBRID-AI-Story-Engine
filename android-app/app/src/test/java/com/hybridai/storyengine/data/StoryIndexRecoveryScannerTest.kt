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
        assertEquals(0, report.invalidCount)
        assertEquals(2, report.duplicateIdCount)
        assertEquals(StoryIndexRecordStatus.DUPLICATE_ID, report.records[0].status)
        assertEquals(StoryIndexRecordStatus.DUPLICATE_ID, report.records[1].status)
        assertEquals(listOf("other"), report.validStories.map { it.id })
    }

    @Test
    fun duplicateIdentityDoesNotHideMalformedSchema() {
        val source = JSONArray()
            .put(JSONObject().put("id", "same").put("title", 42))
            .put(JSONObject().put("id", "same").put("title", "Second"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(2, report.duplicateIdCount)
        assertEquals(0, report.invalidCount)
        assertEquals(1, report.schemaInvalidCount)
        assertTrue(report.records[0].findings.contains(StoryIndexRecordFinding.DUPLICATE_ID))
        assertTrue(report.records[0].findings.contains(StoryIndexRecordFinding.INVALID_SCHEMA))
        assertNull(report.records[0].story)
    }

    @Test
    fun missingIdDoesNotHideMalformedSchema() {
        val source = JSONArray().put(JSONObject().put("title", 42))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(1, report.invalidCount)
        assertEquals(1, report.schemaInvalidCount)
        assertTrue(report.records.single().findings.contains(StoryIndexRecordFinding.MISSING_OR_BLANK_ID))
        assertTrue(report.records.single().findings.contains(StoryIndexRecordFinding.INVALID_SCHEMA))
        assertEquals(StoryIndexRecordStatus.INVALID, report.records.single().status)
        assertNull(report.records.single().story)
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
        assertFalse(report.records[1].findings.contains(StoryIndexRecordFinding.MISSING_OR_BLANK_ID))
        assertTrue(report.records[1].findings.contains(StoryIndexRecordFinding.INVALID_SCHEMA))
        assertNull(report.records[0].story)
        assertNull(report.records[1].story)
    }

    @Test
    fun preservesUnknownFieldsInParsedJsonForValidRecords() {
        val source = JSONArray().put(
            JSONObject()
                .put("id", "known")
                .put("title", "Known")
                .put("futureField", JSONObject().put("nested", "preserve-me"))
        )

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(StoryIndexRecordStatus.VALID, report.records.single().status)
        val exportedRecord = JSONObject(report.records.single().parsedJson!!)
        assertEquals("preserve-me", exportedRecord.getJSONObject("futureField").getString("nested"))
        assertNull(report.records.single().serializedJson)
    }

    @Test
    fun idComparisonIsExactAndDoesNotTrimWhitespace() {
        val source = JSONArray()
            .put(JSONObject().put("id", "same").put("title", "First"))
            .put(JSONObject().put("id", " same ").put("title", "Second"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(2, report.validCount)
        assertEquals(0, report.duplicateIdCount)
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
        assertTrue(report.records[1].findings.contains(StoryIndexRecordFinding.NON_OBJECT_VALUE))
    }


    @Test
    fun unrepresentableValueIsQuarantinedWithoutAbortingNeighbouringRecords() {
        val source = JSONArray()
            .put(JSONObject().put("id", "unrepresentable").put("title", "Cannot serialize"))
            .put(JSONObject().put("id", "valid").put("title", "Valid"))

        val report = StoryIndexRecoveryScanner.scan(source) { value ->
            if ((value as? JSONObject)?.optString("id") == "unrepresentable") null
            else JSONArray().put(value).toString()?.let { it.substring(1, it.length - 1) }
        }

        assertEquals(1, report.invalidCount)
        assertEquals(1, report.schemaInvalidCount)
        assertEquals(1, report.validCount)
        assertNull(report.records[0].parsedJson)
        assertTrue(report.records[0].findings.contains(StoryIndexRecordFinding.UNREPRESENTABLE_VALUE))
        assertFalse(report.records[0].findings.contains(StoryIndexRecordFinding.NON_OBJECT_VALUE))
        assertEquals("valid", report.validStories.single().id)
    }


    @Test
    fun unrepresentableDuplicateRetainsIdentityAndContentFindings() {
        val source = JSONArray()
            .put(JSONObject().put("id", "same").put("title", "Cannot serialize"))
            .put(JSONObject().put("id", "same").put("title", "Second"))

        val report = StoryIndexRecoveryScanner.scan(source) { value ->
            if ((value as? JSONObject)?.optString("title") == "Cannot serialize") null
            else JSONArray().put(value).toString()?.let { it.substring(1, it.length - 1) }
        }

        assertEquals(2, report.duplicateIdCount)
        assertTrue(report.records[0].findings.contains(StoryIndexRecordFinding.DUPLICATE_ID))
        assertTrue(report.records[0].findings.contains(StoryIndexRecordFinding.UNREPRESENTABLE_VALUE))
        assertNull(report.records[0].story)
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
        assertEquals(1, report.schemaInvalidCount)
        assertEquals(StoryIndexRecordStatus.INVALID, report.records.single().status)
        assertTrue(report.records.single().serializedJson.orEmpty().contains("\"characters\""))
        assertTrue(report.validStories.isEmpty())
    }
}
