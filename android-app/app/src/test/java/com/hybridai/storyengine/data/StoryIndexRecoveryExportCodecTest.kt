package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class StoryIndexRecoveryExportCodecTest {
    private val timestamp = "2026-12-26T00:00:00Z"

    @Test
    fun emitsStableVersionedEnvelopeAndExplicitExclusions() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray().put(JSONObject().put("id", "one").put("title", "One"))
        )

        val root = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))

        assertEquals(StoryIndexRecoveryExportCodec.FORMAT, root.getString("format"))
        assertEquals(1, root.getInt("formatVersion"))
        assertEquals("recovery-inspection", root.getString("exportKind"))
        assertEquals(timestamp, root.getString("createdAt"))
        assertFalse(root.getJSONObject("source").getBoolean("wasModified"))
        assertFalse(root.getJSONObject("source").getBoolean("originalEncryptedValueIncluded"))
        val excluded = root.getJSONObject("source").getJSONArray("excludedData")
        assertTrue((0 until excluded.length()).map { excluded.getString(it) }.contains("chat-messages"))
        assertTrue((0 until excluded.length()).map { excluded.getString(it) }.contains("story-memory"))
    }

    @Test
    fun exportsAllClassificationsAndCombinedFindingsWithoutGeneratingIds() {
        val source = JSONArray()
            .put(JSONObject().put("id", "valid").put("title", "Valid"))
            .put(JSONObject().put("title", "Legacy"))
            .put(JSONObject().put("id", "bad").put("title", 42))
            .put(JSONObject().put("id", "duplicate").put("title", 42))
            .put(JSONObject().put("id", "duplicate").put("title", "Second"))
        val report = StoryIndexRecoveryScanner.scan(source)

        val root = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))
        val records = root.getJSONArray("records")
        val summary = root.getJSONObject("summary")

        assertEquals(5, records.length())
        assertEquals(5, summary.getInt("recordCount"))
        assertEquals(1, summary.getInt("validCount"))
        assertEquals(1, summary.getInt("needsIdMigrationCount"))
        assertEquals(1, summary.getInt("invalidCount"))
        assertEquals(2, summary.getInt("duplicateIdCount"))
        assertEquals(2, summary.getInt("schemaInvalidCount"))

        val legacy = records.getJSONObject(1)
        assertEquals("NEEDS_ID_MIGRATION", legacy.getString("status"))
        assertFalse(legacy.getJSONObject("record").has("id"))

        val duplicateMalformed = records.getJSONObject(3)
        assertEquals("DUPLICATE_ID", duplicateMalformed.getString("status"))
        val findings = duplicateMalformed.getJSONArray("findings")
        assertTrue((0 until findings.length()).map { findings.getString(it) }
            .contains(StoryIndexRecordFinding.DUPLICATE_ID.name))
        assertTrue((0 until findings.length()).map { findings.getString(it) }
            .contains(StoryIndexRecordFinding.INVALID_SCHEMA.name))
        assertTrue(duplicateMalformed.getJSONObject("record").get("title") == 42)
    }

    @Test
    fun preservesSourceIndicesAndInputOrderIncludingInvalidGaps() {
        val source = JSONArray()
            .put(JSONObject().put("id", "one").put("title", "One"))
            .put(JSONObject().put("id", "bad").put("title", false))
            .put(JSONObject().put("id", "three").put("title", "Three"))
        val report = StoryIndexRecoveryScanner.scan(source)

        val records = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))
            .getJSONArray("records")

        assertEquals(0, records.getJSONObject(0).getInt("sourceIndex"))
        assertEquals(1, records.getJSONObject(1).getInt("sourceIndex"))
        assertEquals(2, records.getJSONObject(2).getInt("sourceIndex"))
        assertEquals("VALID", records.getJSONObject(2).getString("status"))
    }

    @Test
    fun exportsUnknownFieldsAsStructuredJsonRatherThanStrings() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray().put(
                JSONObject()
                    .put("id", "known")
                    .put("title", "Known")
                    .put("futureField", JSONObject().put("nested", "keep"))
            )
        )

        val record = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))
            .getJSONArray("records")
            .getJSONObject(0)
            .get("record")

        assertTrue(record is JSONObject)
        assertEquals("keep", (record as JSONObject).getJSONObject("futureField").getString("nested"))
    }

    @Test
    fun retainsNonObjectInvalidValuesAsTheirJsonType() {
        val report = StoryIndexRecoveryScanner.scan(JSONArray().put("damaged-entry"))

        val value = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))
            .getJSONArray("records")
            .getJSONObject(0)
            .get("record")

        assertEquals("damaged-entry", value)
    }

    @Test
    fun emptyScannedIndexProducesValidEmptyExport() {
        val report = StoryIndexRecoveryScanner.scan(JSONArray())

        val root = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))

        assertEquals(0, root.getJSONArray("records").length())
        assertEquals(0, root.getJSONObject("summary").getInt("recordCount"))
    }


    @Test
    fun explicitlyMarksUnrepresentableRecordInsteadOfDroppingIt() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray()
                .put(JSONObject().put("id", "unrepresentable").put("title", "Cannot serialize"))
                .put(JSONObject().put("id", "valid").put("title", "Valid"))
        ) { value ->
            if ((value as? JSONObject)?.optString("id") == "unrepresentable") null
            else JSONArray().put(value).toString()?.let { it.substring(1, it.length - 1) }
        }

        val records = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))
            .getJSONArray("records")
        val unavailable = records.getJSONObject(0)

        assertEquals(JSONObject.NULL, unavailable.get("record"))
        assertTrue(unavailable.getBoolean("recordUnavailable"))
        val findings = unavailable.getJSONArray("findings")
        assertTrue((0 until findings.length()).map { findings.getString(it) }
            .contains(StoryIndexRecordFinding.UNREPRESENTABLE_VALUE.name))
        assertEquals("VALID", records.getJSONObject(1).getString("status"))
    }


    @Test
    fun exportsUnavailableDuplicateWithoutLosingDuplicateFinding() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray()
                .put(JSONObject().put("id", "same").put("title", "Cannot serialize"))
                .put(JSONObject().put("id", "same").put("title", "Second"))
        ) { value ->
            if ((value as? JSONObject)?.optString("title") == "Cannot serialize") null
            else JSONArray().put(value).toString()?.let { it.substring(1, it.length - 1) }
        }

        val first = JSONObject(StoryIndexRecoveryExportCodec.encode(report, timestamp))
            .getJSONArray("records")
            .getJSONObject(0)

        assertEquals("DUPLICATE_ID", first.getString("status"))
        assertTrue(first.getBoolean("recordUnavailable"))
        val findings = first.getJSONArray("findings")
        assertTrue((0 until findings.length()).map { findings.getString(it) }
            .contains(StoryIndexRecordFinding.DUPLICATE_ID.name))
        assertTrue((0 until findings.length()).map { findings.getString(it) }
            .contains(StoryIndexRecordFinding.UNREPRESENTABLE_VALUE.name))
    }

    @Test
    fun malformedInternalReportFailsClosedInsteadOfDroppingRecord() {
        val scanned = StoryIndexRecoveryScanner.scan(
            JSONArray().put(JSONObject().put("id", "one").put("title", "One"))
        )
        val malformed = scanned.copy(
            records = scanned.records.map { it.copy(parsedJson = null) }
        )

        try {
            StoryIndexRecoveryExportCodec.encode(malformed, timestamp)
            fail("Expected malformed report to be rejected.")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("sin contenido"))
        }
    }

    @Test
    fun invalidTimestampIsRejected() {
        val report = StoryIndexRecoveryScanner.scan(JSONArray())

        try {
            StoryIndexRecoveryExportCodec.encode(report, "not-a-timestamp")
            fail("Expected invalid timestamp to be rejected.")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("fecha"))
        }
    }

    @Test
    fun exportDoesNotMutateReportOrParsedRecord() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray().put(JSONObject().put("id", "one").put("title", "One"))
        )
        val before = report.records.single().parsedJson

        StoryIndexRecoveryExportCodec.encode(report, timestamp)

        assertEquals(before, report.records.single().parsedJson)
        assertEquals("one", JSONObject(before!!).getString("id"))
    }
}
