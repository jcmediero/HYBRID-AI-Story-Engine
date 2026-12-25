package com.hybridai.storyengine.data

/**
 * Shared tombstone policy for every per-story persistence entry point.
 *
 * Callers must evaluate this while holding VaultStore's memory update lock so
 * the check and the subsequent write are ordered against deleteStory's commit.
 */
internal object StoryDeletionWriteGuard {
    fun isDeleted(storyId: String, deletedStoryIds: Set<String>): Boolean =
        storyId in deletedStoryIds
}
