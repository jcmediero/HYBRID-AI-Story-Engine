package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Test

class NarratorHistorySanitizerTest {
    @Test
    fun removesAssistantBubbleThatContainsOnlySpeakerLabel() {
        val input = listOf(
            "user" to "¿Qué insinúas, Liana?",
            "assistant" to "Liana dijo:",
            "user" to "¿Qué insinúas Liana?"
        )

        val result = NarratorHistorySanitizer.removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(input)

        assertEquals(listOf("user" to "¿Qué insinúas Liana?"), result)
    }

    @Test
    fun keepsAssistantRepliesWithActualDialogue() {
        val input = listOf(
            "user" to "Liana, informa.",
            "assistant" to "Liana dijo: La frontera sigue en pie."
        )

        assertEquals(input, NarratorHistorySanitizer.removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(input))
    }

    @Test
    fun onlyCollapsesAdjacentEquivalentPlayerTurns() {
        val input = listOf(
            "user" to "¿Qué insinúas, Liana?",
            "assistant" to "Liana dijo: El vino no espera.",
            "user" to "¿Qué insinúas Liana?",
            "assistant" to "Liana dijo: Me refiero a la guerra."
        )

        assertEquals(4, NarratorHistorySanitizer.removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(input).size)
    }
    @Test
    fun collapsesEquivalentPlayerTurnsDespiteAccentAndPunctuationDifferences() {
        val input = listOf(
            "user" to "¿Qué insinúas, Liana?",
            "assistant" to "Liana dijo:",
            "user" to "Que insinuas Liana!"
        )
        assertEquals(
            listOf("user" to "Que insinuas Liana!"),
            NarratorHistorySanitizer.removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(input)
        )
    }


    @Test
    fun preservesConsecutiveEquivalentPlayerMessagesWithoutAnEmptyAssistantBetweenThem() {
        val input = listOf(
            "user" to "¿Qué insinúas, Liana?",
            "user" to "Que insinuas Liana?"
        )
        assertEquals(
            input,
            NarratorHistorySanitizer.removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(input)
        )
    }

    @Test
    fun collapsesEquivalentPlayerRetryOnlyAcrossAnEmptyAssistantBubble() {
        val input = listOf(
            "user" to "¿Qué insinúas, Liana?",
            "assistant" to "Liana dijo:",
            "user" to "Que insinuas Liana?"
        )
        assertEquals(
            listOf("user" to "Que insinuas Liana?"),
            NarratorHistorySanitizer.removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(input)
        )
    }
}
