package com.hybridai.storyengine.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryDeletionWriteGuardTest {
    @Test
    fun rejectsOnlyIdsPresentInTheDurableTombstoneSet() {
        val deleted = setOf("deleted-story", "another-deleted-story")

        assertTrue(StoryDeletionWriteGuard.isDeleted("deleted-story", deleted))
        assertTrue(StoryDeletionWriteGuard.isDeleted("another-deleted-story", deleted))
        assertFalse(StoryDeletionWriteGuard.isDeleted("active-story", deleted))
    }

    @Test
    fun emptyTombstoneSetKeepsExistingStoriesWritable() {
        assertFalse(StoryDeletionWriteGuard.isDeleted("story", emptySet()))
    }
}
