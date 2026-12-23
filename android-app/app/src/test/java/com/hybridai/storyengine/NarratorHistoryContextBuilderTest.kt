package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage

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
    @Test
    fun regenerationRemovesEveryAssistantSegmentAfterLatestPlayerMessage() {
        val history = listOf(
            ChatMessage(role = "user", text = "Primera orden"),
            ChatMessage(role = "assistant", text = "Primera respuesta"),
            ChatMessage(role = "assistant", text = "Segunda voz de la primera respuesta"),
            ChatMessage(role = "user", text = "Murray, siéntate a mi lado"),
            ChatMessage(role = "assistant", text = "Respuesta anterior de Murray"),
            ChatMessage(role = "assistant", text = "Segundo segmento anterior")
        )

        val replayBase = NarratorHistoryContextBuilder.historyBeforeLatestPlayerTurnReplay(history)

        assertEquals(4, replayBase.size)
        assertEquals("Primera orden", replayBase[0].text)
        assertEquals("Primera respuesta", replayBase[1].text)
        assertEquals("Segunda voz de la primera respuesta", replayBase[2].text)
        assertEquals("Murray, siéntate a mi lado", replayBase[3].text)
        assertTrue(replayBase.none { it.text.contains("Respuesta anterior de Murray") })
        assertTrue(replayBase.none { it.text.contains("Segundo segmento anterior") })
    }

    @Test
    fun regenerationWithoutPlayerMessageLeavesHistoryUnchanged() {
        val history = listOf(ChatMessage(role = "assistant", text = "Apertura"))

        assertEquals(history, NarratorHistoryContextBuilder.historyBeforeLatestPlayerTurnReplay(history))
    }

}
