package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.StoryCharacterCatalog
import com.hybridai.storyengine.data.Story

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun removesEmptyAssistantBubblesAcrossAllSupportedLegacySpeakerVerbs() {
        val labels = listOf(
            "Liana dijo:",
            "Liana respondió:",
            "Liana respondio:",
            "Liana contestó:",
            "Liana preguntó:",
            "Liana añadió:",
            "Liana exclamó:",
            "Liana murmuró:",
            "Liana gritó:",
            "Liana said:",
            "Liana replied:",
            "Liana asked:"
        )
        labels.forEach { label ->
            assertTrue("Expected empty speaker label to be removed: $label",
                NarratorHistorySanitizer.isEmptyAssistantReply(label))
        }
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

    @Test
    fun legacyUntypedNpcSentencesAreScopedByTheirExplicitAttribution() {
        val murray = StoryCharacterCatalog.create("legacy-dedupe-story", "Murray")!!
        val belfish = StoryCharacterCatalog.create("legacy-dedupe-story", "Belfish")!!
        val characters = listOf(murray, belfish)
        val murrayKey = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            segmentKind = ChatSegmentKind.NARRATION.key,
            speakerId = "",
            speakerName = "",
            normalizedSentence = "el enemigo avanza",
            sentenceText = "Murray dijo: El enemigo avanza.",
            characters = characters
        )
        val belfishKey = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            segmentKind = ChatSegmentKind.NARRATION.key,
            speakerId = "",
            speakerName = "",
            normalizedSentence = "el enemigo avanza",
            sentenceText = "Belfish respondió: El enemigo avanza.",
            characters = characters
        )

        assertEquals(false, murrayKey == belfishKey)
    }

    @Test
    fun legacyUntypedNpcSentencesRemainDeduplicableForTheSameCharacter() {
        val murray = StoryCharacterCatalog.create("legacy-dedupe-story", "Murray")!!
        val characters = listOf(murray)
        val first = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.NARRATION.key, "", "", "el enemigo avanza",
            "Murray dijo: El enemigo avanza.", characters
        )
        val repeated = NarratorHistorySanitizer.assistantSentenceDeduplicationKey(
            ChatSegmentKind.NARRATION.key, "", "", "el enemigo avanza",
            "Murray dijo: El enemigo avanza.", characters
        )

        assertEquals(first, repeated)
    }

    @Test
    fun legacyNpcAttributionIsRestoredWhenHistoryReturnsToTheNarrator() {
        val murray = StoryCharacterCatalog.create("legacy-prompt-story", "Murray")!!
        val belfish = StoryCharacterCatalog.create("legacy-prompt-story", "Belfish")!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "legacy-prompt-story",
            characters = listOf(murray, belfish)
        )

        val normalized = NarratorHistorySanitizer.normalizeLegacySpeakerAttributionForPrompt(
            "Murray dijo: La frontera resiste.\nBelfish respondió: Debemos reforzar el flanco.",
            story
        )

        assertEquals(
            "[[D:Murray]]La frontera resiste.[[/D]]\n[[D:Belfish]]Debemos reforzar el flanco.[[/D]]",
            normalized
        )
    }

    @Test
    fun unknownLegacyNamesAreNotPromotedToNpcDialogueInPromptHistory() {
        val murray = StoryCharacterCatalog.create("legacy-prompt-story", "Murray")!!
        val story = Story(
            title = "Test",
            premise = "",
            id = "legacy-prompt-story",
            characters = listOf(murray)
        )
        val input = "El desconocido dijo: No confío en nadie."

        assertEquals(
            input,
            NarratorHistorySanitizer.normalizeLegacySpeakerAttributionForPrompt(input, story)
        )
    }
}
