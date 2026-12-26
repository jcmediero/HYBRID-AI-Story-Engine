package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class StoryIndexStartupRouterTest {
    @Test
    fun missingInspectionNeverAllowsStoryHome() {
        assertEquals(
            StoryIndexStartupRoute.INSPECTING,
            StoryIndexStartupRouter.decide(null, recoveryGateResolved = false)
        )
    }

    @Test
    fun missingIndexAllowsNormalStoryHome() {
        assertEquals(
            StoryIndexStartupRoute.STORY_HOME,
            StoryIndexStartupRouter.decide(StoryIndexVaultInspection.Missing, false)
        )
    }

    @Test
    fun fullyValidIndexAllowsNormalStoryHome() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray().put(JSONObject().put("id", "one").put("title", "One"))
        )
        assertEquals(
            StoryIndexStartupRoute.STORY_HOME,
            StoryIndexStartupRouter.decide(StoryIndexVaultInspection.Scanned(report), false)
        )
    }

    @Test
    fun legacyIdsRequireRecoveryGateBeforeNormalReader() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray().put(JSONObject().put("title", "Legacy"))
        )
        assertEquals(
            StoryIndexStartupRoute.RECOVERY_GATE,
            StoryIndexStartupRouter.decide(StoryIndexVaultInspection.Scanned(report), false)
        )
    }

    @Test
    fun duplicateAndInvalidRecordsRequireRecoveryGate() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray()
                .put(JSONObject().put("id", "same").put("title", "First"))
                .put(JSONObject().put("id", "same").put("title", 42))
        )
        assertEquals(
            StoryIndexStartupRoute.RECOVERY_GATE,
            StoryIndexStartupRouter.decide(StoryIndexVaultInspection.Scanned(report), false)
        )
    }

    @Test
    fun unreadableIndexNeverEntersNormalStoryHomeAutomatically() {
        val unreadable = StoryIndexVaultInspection.Unreadable(
            StoryIndexVaultInspection.UnreadableReason.ENCRYPTED_BLOB
        )
        assertEquals(
            StoryIndexStartupRoute.RECOVERY_GATE,
            StoryIndexStartupRouter.decide(unreadable, false)
        )
    }


    @Test
    fun unreadableIndexCannotBeBypassedByStaleContinueState() {
        val unreadable = StoryIndexVaultInspection.Unreadable(
            StoryIndexVaultInspection.UnreadableReason.JSON_DOCUMENT
        )
        assertEquals(
            StoryIndexStartupRoute.RECOVERY_GATE,
            StoryIndexStartupRouter.decide(unreadable, recoveryGateResolved = true)
        )
    }

    @Test
    fun explicitUserChoiceCanContinueToNormalReaderAfterFindings() {
        val report = StoryIndexRecoveryScanner.scan(
            JSONArray().put(JSONObject().put("title", "Legacy"))
        )
        assertEquals(
            StoryIndexStartupRoute.STORY_HOME,
            StoryIndexStartupRouter.decide(StoryIndexVaultInspection.Scanned(report), true)
        )
    }
}
