package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidStoryIndexRecoveryScannerTest {
    @Test
    fun isolatesMalformedAndroidJsonRecordAndRetainsValidNeighbour() {
        val source = JSONArray()
            .put(JSONObject().put("id", "valid").put("title", "Valid"))
            .put(JSONObject().put("id", "damaged").put("title", 17))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(1, report.validCount)
        assertEquals(1, report.invalidCount)
        assertEquals("valid", report.validStories.single().id)
        assertEquals(StoryIndexRecordStatus.INVALID, report.records[1].status)
        assertTrue(report.records[1].serializedJson.orEmpty().contains("\"title\":17"))
    }

    @Test
    fun quarantinesAllAndroidRecordsWithDuplicateIds() {
        val source = JSONArray()
            .put(JSONObject().put("id", "same").put("title", "First"))
            .put(JSONObject().put("id", "same").put("title", "Second"))

        val report = StoryIndexRecoveryScanner.scan(source)

        assertEquals(0, report.validCount)
        assertEquals(0, report.invalidCount)
        assertEquals(2, report.duplicateIdCount)
        assertTrue(report.records.all { it.status == StoryIndexRecordStatus.DUPLICATE_ID })
    }
}
