package com.hybridai.storyengine.data

internal enum class StoryIndexStartupRoute {
    INSPECTING,
    STORY_HOME,
    RECOVERY_GATE
}

/**
 * Allows the normal story reader only after a read-only index inspection.
 * Unreadable indexes can never be bypassed by a previous continue choice.
 */
internal object StoryIndexStartupRouter {
    fun decide(
        inspection: StoryIndexVaultInspection?,
        recoveryGateResolved: Boolean
    ): StoryIndexStartupRoute {
        return when (inspection) {
            null -> StoryIndexStartupRoute.INSPECTING
            StoryIndexVaultInspection.Missing -> StoryIndexStartupRoute.STORY_HOME
            is StoryIndexVaultInspection.Unreadable -> StoryIndexStartupRoute.RECOVERY_GATE
            is StoryIndexVaultInspection.Scanned -> {
                val hasFindings = inspection.report.records.any { record ->
                    record.status != StoryIndexRecordStatus.VALID || record.findings.isNotEmpty()
                }
                if (!hasFindings || recoveryGateResolved) {
                    StoryIndexStartupRoute.STORY_HOME
                } else {
                    StoryIndexStartupRoute.RECOVERY_GATE
                }
            }
        }
    }
}
