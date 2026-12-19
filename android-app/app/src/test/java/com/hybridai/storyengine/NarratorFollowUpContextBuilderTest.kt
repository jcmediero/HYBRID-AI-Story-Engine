package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorFollowUpContextBuilderTest {
    @Test
    fun anchorsDirectQuestionToAddressedNpcStatementFromPreviousTurn() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana, ¿qué insinúas?",
            previousTurnNpcReplies = listOf(
                "Liana" to "Mientras los otros actúan, el momento es solo nuestro. La noche es larga, y el vino no espera."
            ),
            addressedCharacterNames = listOf("Liana")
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
            addressedCharacterNames = listOf("Liana", "Murray")
        )
        assertTrue(result.contains("Liana dijo: «La corte está inquieta.»"))
        assertTrue(result.contains("Murray dijo: «La frontera carece de suministros.»"))
    }

    @Test
    fun doesNotUseAnOlderNpcReplyWhenTheNpcDidNotSpeakInThePreviousTurn() {
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build(
                currentPlayerAction = "Liana, ¿qué insinúas?",
                previousTurnNpcReplies = listOf("Murray" to "La frontera está asegurada."),
                addressedCharacterNames = listOf("Liana")
            )
        )
    }

    @Test
    fun doesNotInferSpeakerFromUnlabelledNarrationOrAnotherNpc() {
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build(
                "Liana, ¿qué insinúas?",
                listOf("Murray" to "La frontera está asegurada."),
                listOf("Liana")
            )
        )
    }

    @Test
    fun doesNotAddAnchorForOrdinaryQuestionsOrMissingAntecedent() {
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build(
                "Liana, trae el informe.",
                listOf("Liana" to "Hecho."),
                listOf("Liana")
            )
        )
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build(
                "Liana, ¿qué insinúas?",
                emptyList(),
                listOf("Liana")
            )
        )
    }

    @Test
    fun recognizesAccentedSpanishFollowUpPhrasing() {
        val result = NarratorFollowUpContextBuilder.build(
            "Liana, ¿qué querías decir?",
            listOf("Liana" to "La corte está inquieta."),
            listOf("Liana")
        )
        assertTrue(result.isNotBlank())
    }

    @Test
    fun boundsEachQuotedAntecedent() {
        val result = NarratorFollowUpContextBuilder.build(
            "Liana, ¿qué insinúas?",
            listOf("Liana" to "x".repeat(500)),
            listOf("Liana"),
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

}
