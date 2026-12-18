package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorHistoryContextBuilderTest {
    @Test
    fun keepsTwelveRecentMessagesInChronologicalRolePreservingOrder() {
        val history = (1..16).map { index ->
            (if (index % 2 == 0) "assistant" else "user") to "mensaje-$index"
        }

        val selected = NarratorHistoryContextBuilder.select(history)

        assertEquals(12, selected.size)
        assertEquals("mensaje-5", selected.first().second)
        assertEquals("mensaje-16", selected.last().second)
        assertEquals(history.takeLast(12), selected)
    }

    @Test
    fun trimsOldestRetainedMessageAndPreservesBothEdges() {
        val history = listOf(
            "user" to "A".repeat(100),
            "assistant" to "B".repeat(100),
            "user" to "C".repeat(100)
        )

        val selected = NarratorHistoryContextBuilder.select(
            history,
            maxMessages = 3,
            maxChars = 150
        )

        assertEquals(2, selected.size)
        assertTrue(selected.first().second.startsWith("B".repeat(23)))
        assertTrue(selected.first().second.endsWith("B".repeat(22)))
        assertTrue(selected.first().second.contains("[…]"))
        assertEquals("C".repeat(100), selected.last().second)
        assertTrue(selected.sumOf { it.second.length } <= 150)
    }

    @Test
    fun emptyHistoryStaysEmpty() {
        assertTrue(NarratorHistoryContextBuilder.select(emptyList()).isEmpty())
    }
}
