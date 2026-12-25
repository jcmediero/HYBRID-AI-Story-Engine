package com.hybridai.storyengine.data

internal enum class StoryIndexStartupRoute {
    INSPECTING,
    STORY_HOME,
    RECOVERY_GATE
}

/**
 * Decides whether the normal story-list reader may run after the read-only inspection.
 * A null inspection is never treated as permission to enter StoryHome.
 */
internal object StoryIndexStartupRouter {
    fun decide(
        inspection: StoryIndexVaultInspection?,
        recoveryGateResolved: Boolean
    ): StoryIndexStartupRoute {
        if (inspection == null) return StoryIndexStartupRoute.INSPECTING
        if (recoveryGateResolved) return StoryIndexStartupRoute.STORY_HOME

        return when (inspection) {
            StoryIndexVaultInspection.Missing -> StoryIndexStartupRoute.STORY_HOME
            is StoryIndexVaultInspection.Unreadable -> StoryIndexStartupRoute.RECOVERY_GATE
            is StoryIndexVaultInspection.Scanned -> {
                val hasFindings = inspection.report.records.any { record ->
                    record.status != StoryIndexRecordStatus.VALID || record.findings.isNotEmpty()
                }
                if (hasFindings) StoryIndexStartupRoute.RECOVERY_GATE
                else StoryIndexStartupRoute.STORY_HOME
            }
        }
    }
}
