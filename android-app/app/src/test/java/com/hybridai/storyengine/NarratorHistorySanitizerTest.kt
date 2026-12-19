package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatSegmentKind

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

    @Test
    fun identicalNpcSentencesAreNotDeduplicatedAcrossDifferentSpeakers() {
        val murrayKey = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.CHARACTER_DIALOGUE.key, "murray-id", "Murray", "el enemigo avanza"
        )
        val belfishKey = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.CHARACTER_DIALOGUE.key, "belfish-id", "Belfish", "el enemigo avanza"
        )
        assertEquals(false, murrayKey == belfishKey)
    }

    @Test
    fun identicalNpcSentencesRemainDeduplicableForTheSameSpeaker() {
        val first = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.CHARACTER_DIALOGUE.key, "murray-id", "Murray", "el enemigo avanza"
        )
        val repeated = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.CHARACTER_DIALOGUE.key, "murray-id", "Murray", "el enemigo avanza"
        )
        assertEquals(first, repeated)
    }

    @Test
    fun narratorSentencesKeepASeparateDeduplicationScopeFromNpcDialogue() {
        val narratorKey = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.NARRATION.key, "", "", "el enemigo avanza"
        )
        val npcKey = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.CHARACTER_DIALOGUE.key, "murray-id", "Murray", "el enemigo avanza"
        )
        assertEquals(false, narratorKey == npcKey)
    }
}
