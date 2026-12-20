package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.Story
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorFollowUpContextBuilderTest {
    private val liana = StoryCharacter(id = "liana", name = "Liana")

    @Test
    fun anchorsDirectQuestionToAddressedNpcStatementFromPreviousTurn() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana, ¿qué insinúas?",
            previousTurnNpcReplies = listOf(
                "Liana" to "Mientras los otros actúan, el momento es solo nuestro. La noche es larga, y el vino no espera."
            ),
            characters = listOf(liana),
            activeCharacterNames = listOf("Liana"),
            directlyAddressedCharacterNames = listOf("Liana")
        )
        assertTrue(result.contains("Liana dijo:"))
        assertTrue(result.contains("el momento es solo nuestro"))
        assertTrue(result.contains("Responde directamente a la pregunta"))
    }

    @Test
    fun supportsSeveralAddressedNpcsWithoutMixingTheirStatements() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana y Murray, ¿qué queréis decir?",
            previousTurnNpcReplies = listOf(
                "Liana" to "La corte está inquieta.",
                "Murray" to "La frontera carece de suministros."
            ),
            characters = listOf(liana, StoryCharacter(id = "murray", name = "Murray")),
            activeCharacterNames = listOf("Liana", "Murray"),
            directlyAddressedCharacterNames = listOf("Liana", "Murray")
        )
        assertTrue(result.contains("Liana dijo: «La corte está inquieta.»"))
        assertTrue(result.contains("Murray dijo: «La frontera carece de suministros.»"))
    }

    @Test
    fun doesNotUseAnNpcReplyWhenThatNpcDidNotSpeakInThePreviousTurn() {
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build(
                currentPlayerAction = "Liana, ¿qué insinúas?",
                previousTurnNpcReplies = listOf("Murray" to "La frontera está asegurada."),
                characters = listOf(liana),
                activeCharacterNames = listOf("Liana"),
                directlyAddressedCharacterNames = listOf("Liana")
            )
        )
    }

    @Test
    fun doesNotAddAnchorForOrdinaryQuestionsOrMissingAntecedent() {
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build(
                currentPlayerAction = "Liana, trae el informe.",
                previousTurnNpcReplies = listOf("Liana" to "Hecho."),
                characters = listOf(liana),
                activeCharacterNames = listOf("Liana"),
                directlyAddressedCharacterNames = listOf("Liana")
            )
        )
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build(
                currentPlayerAction = "Liana, ¿qué insinúas?",
                previousTurnNpcReplies = emptyList(),
                characters = listOf(liana),
                activeCharacterNames = listOf("Liana"),
                directlyAddressedCharacterNames = listOf("Liana")
            )
        )
    }

    @Test
    fun recognizesAccentedSpanishFollowUpPhrasing() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana, ¿qué querías decir?",
            previousTurnNpcReplies = listOf("Liana" to "La corte está inquieta."),
            characters = listOf(liana),
            activeCharacterNames = listOf("Liana"),
                directlyAddressedCharacterNames = listOf("Liana")
        )
        assertTrue(result.isNotBlank())
    }

    @Test
    fun boundsEachQuotedAntecedent() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana, ¿qué insinúas?",
            previousTurnNpcReplies = listOf("Liana" to "x".repeat(500)),
            characters = listOf(liana),
            activeCharacterNames = listOf("Liana"),
            directlyAddressedCharacterNames = listOf("Liana"),
            maxCharsPerReply = 40
        )
        assertTrue(result.contains("x".repeat(40)))
        assertTrue(!result.contains("x".repeat(41)))
    }

    @Test
    fun selectsOnlyTypedNpcDialogueAfterTheMostRecentPlayerTurn() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Primer turno"),
            ChatMessage(role = "assistant", text = "Frase antigua",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana"),
            ChatMessage(role = "user", text = "Turno actual"),
            ChatMessage(role = "assistant", text = "La sala quedó en silencio.",
                segmentKind = ChatSegmentKind.NARRATION.key),
            ChatMessage(role = "assistant", text = "La frontera está debilitada.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Murray")
        )
        assertEquals(
            listOf("Murray" to "La frontera está debilitada."),
            NarratorFollowUpContextBuilder.previousTurnNpcReplies(messages)
        )
    }

    @Test
    fun previousTurnSelectorReturnsNothingWithoutAPlayerTurn() {
        val messages = listOf(
            ChatMessage(role = "assistant", text = "No atribuir esta narración.",
                segmentKind = ChatSegmentKind.NARRATION.key)
        )
        assertTrue(NarratorFollowUpContextBuilder.previousTurnNpcReplies(messages).isEmpty())
    }

    @Test
    fun resolvesPlayerVocativeAndStoredSpeakerAliasToCanonicalCharacter() {
        val character = StoryCharacter(id = "belfish", name = "Belfish", aliases = listOf("Bel"))
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Bel, ¿qué insinúas?",
            previousTurnNpcReplies = listOf("Belfish" to "Las murallas no resistirán."),
            characters = listOf(character),
            activeCharacterNames = listOf("Belfish"),
            directlyAddressedCharacterNames = listOf("Belfish")
        )
        assertTrue(result.contains("Belfish dijo:"))
        assertTrue(result.contains("Las murallas no resistirán."))
    }

    @Test
    fun acceptsStoredAliasAsSpeakerButDoesNotRequireAliasInPreviousReply() {
        val character = StoryCharacter(id = "belfish", name = "Belfish", aliases = listOf("Bel"))
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Belfish, ¿qué insinúas?",
            previousTurnNpcReplies = listOf("Bel" to "Las murallas no resistirán."),
            characters = listOf(character),
            activeCharacterNames = listOf("Belfish"),
            directlyAddressedCharacterNames = listOf("Belfish")
        )
        assertTrue(result.contains("Belfish dijo: «Las murallas no resistirán.»"))
    }
    @Test
    fun doesNotInjectFollowUpContextForAnNpcOutsideTheActiveScene() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana, ¿qué insinúas?",
            previousTurnNpcReplies = listOf("Liana" to "La corte está inquieta."),
            characters = listOf(liana),
            activeCharacterNames = emptyList(),
            directlyAddressedCharacterNames = listOf("Liana")
        )
        assertEquals("", result)
    }

    @Test
    fun enforcesOneTotalQuoteBudgetAcrossSeveralNpcs() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana y Murray, ¿qué queréis decir?",
            previousTurnNpcReplies = listOf(
                "Liana" to "L".repeat(100),
                "Murray" to "M".repeat(100)
            ),
            characters = listOf(liana, StoryCharacter(id = "murray", name = "Murray")),
            activeCharacterNames = listOf("Liana", "Murray"),
            directlyAddressedCharacterNames = listOf("Liana", "Murray"),
            maxCharsPerReply = 100,
            maxTotalQuotedChars = 120
        )
        assertTrue(result.contains("L".repeat(100)))
        assertTrue(result.contains("M".repeat(20)))
        assertTrue(!result.contains("M".repeat(21)))
    }

    @Test
    fun matchesNpcNamesWithoutDependingOnPlayerAccentInput() {
        val character = StoryCharacter(id = "azara", name = "Ázara")
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Azara, ¿que insinuas?",
            previousTurnNpcReplies = listOf("Ázara" to "La frontera arderá antes del alba."),
            characters = listOf(character),
            activeCharacterNames = listOf("Ázara"),
            directlyAddressedCharacterNames = listOf("Ázara")
        )
        assertTrue(result.contains("Ázara dijo:"))
    }


    @Test
    fun recoversNpcStatementWhenPlayerRepeatsSameQuestionAfterEmptyReply() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Quiero disfrutar del vino."),
            ChatMessage(role = "assistant", text = "Mientras los otros actúan, el momento es solo nuestro.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana"),
            ChatMessage(role = "user", text = "que insinuas liana?"),
            ChatMessage(role = "assistant", text = "Liana dijo:",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana")
        )
        assertEquals(
            listOf("Liana" to "Mientras los otros actúan, el momento es solo nuestro."),
            NarratorFollowUpContextBuilder.previousTurnNpcReplies(
                messages = messages,
                currentPlayerAction = "que insinuas Liana?"
            )
        )
    }

    @Test
    fun doesNotRecoverOlderNpcStatementForDifferentPlayerQuestionAfterEmptyReply() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Quiero disfrutar del vino."),
            ChatMessage(role = "assistant", text = "Mientras los otros actúan, el momento es solo nuestro.",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana"),
            ChatMessage(role = "user", text = "que insinuas liana?"),
            ChatMessage(role = "assistant", text = "Liana dijo:",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana")
        )
        assertTrue(
            NarratorFollowUpContextBuilder.previousTurnNpcReplies(
                messages = messages,
                currentPlayerAction = "Murray, informa de la frontera."
            ).isEmpty()
        )
    }

    @Test
    fun ignoresSpeakerLabelOnlyBubbleEvenWhenSpeakerMetadataExists() {
        val messages = listOf(
            ChatMessage(role = "user", text = "Pregunta anterior"),
            ChatMessage(role = "assistant", text = "Liana dijo:",
                segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key, speakerName = "Liana")
        )
        assertTrue(
            NarratorFollowUpContextBuilder.previousTurnNpcReplies(
                messages = messages,
                currentPlayerAction = "Liana, ¿qué insinúas?"
            ).isEmpty()
        )
    }

    @Test
    fun recoversLegacyNpcDialogueForFollowUpWhenSpeakerMetadataWasNotStored() {
        val legacyStory = Story(
            title = "Test",
            premise = "",
            characters = listOf(liana)
        )
        val messages = listOf(
            ChatMessage(role = "user", text = "Quiero disfrutar del vino."),
            ChatMessage(
                role = "assistant",
                text = "Liana dijo: El vino se siente en la piel. Mientras los otros actúan, el momento es solo nuestro.",
                segmentKind = ChatSegmentKind.NARRATION.key
            )
        )

        assertEquals(
            listOf(
                "Liana" to "El vino se siente en la piel. Mientras los otros actúan, el momento es solo nuestro."
            ),
            NarratorFollowUpContextBuilder.previousTurnNpcReplies(
                messages = messages,
                currentPlayerAction = "¿Qué insinúas, Liana?",
                story = legacyStory
            )
        )
    }

    @Test
    fun preservesDistinctSpeakersWhenSeveralLegacyNpcRepliesShareOneMessage() {
        val murray = StoryCharacter(id = "murray", name = "Murray")
        val story = Story(
            title = "Test",
            premise = "",
            characters = listOf(murray, liana)
        )
        val messages = listOf(
            ChatMessage(role = "user", text = "Los generales informan."),
            ChatMessage(
                role = "assistant",
                text = "Murray dijo: La frontera resiste.\\nLiana respondió: El vino no espera.",
                segmentKind = ChatSegmentKind.NARRATION.key
            )
        )

        assertEquals(
            listOf(
                "Murray" to "La frontera resiste.",
                "Liana" to "El vino no espera."
            ),
            NarratorFollowUpContextBuilder.previousTurnNpcReplies(
                messages = messages,
                currentPlayerAction = "Murray y Liana, ¿qué ha ocurrido?",
                story = story
            )
        )
    }
}
