package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test

class StoryDeletionProjectionTest {
    @Test
    fun staleStoryListCannotResurrectDeletedStory() {
        val retained = Story(title = "Conservar", premise = "A", id = "story-a")
        val deleted = Story(title = "Borrada", premise = "B", id = "story-b")
        val staleSnapshot = listOf(retained, deleted)

        val persisted = StoryDeletionProjection.excludingDeleted(staleSnapshot, setOf("story-b"))

        assertEquals(listOf(retained), persisted)
    }

    @Test
    fun noDeletedIdsPreservesOriginalStoryList() {
        val first = Story(title = "Primera", premise = "A", id = "story-a")
        val existing = listOf(first)

        val persisted = StoryDeletionProjection.excludingDeleted(existing, emptySet())

        assertEquals(existing, persisted)
        assertNotSame(existing, persisted)
    }

    @Test
    fun removesOnlyRequestedStoryAndPreservesRemainingOrder() {
        val first = Story(title = "Primera", premise = "A", id = "story-a")
        val deleted = Story(title = "Eliminar", premise = "B", id = "story-b")
        val last = Story(title = "Última", premise = "C", id = "story-c")
        val existing = listOf(first, deleted, last)

        val remaining = StoryDeletionProjection.remaining(existing, "story-b")

        assertEquals(listOf(first, last), remaining)
        assertNotSame(existing, remaining)
        assertEquals(3, existing.size)
    }

    @Test
    fun unknownStoryIdLeavesExistingStoriesUnchanged() {
        val first = Story(title = "Primera", premise = "A", id = "story-a")
        val last = Story(title = "Última", premise = "C", id = "story-c")
        val existing = listOf(first, last)

        val remaining = StoryDeletionProjection.remaining(existing, "missing")

        assertEquals(existing, remaining)
        assertNotSame(existing, remaining)
    }
}
