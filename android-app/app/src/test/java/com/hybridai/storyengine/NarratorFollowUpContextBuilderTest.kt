package com.hybridai.storyengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NarratorFollowUpContextBuilderTest {
    @Test
    fun anchorsDirectQuestionToTheAddressedNpcPreviousStatement() {
        val result = NarratorFollowUpContextBuilder.build(
            currentPlayerAction = "Liana, ¿qué insinúas?",
            previousNarratorReply = "Liana dijo: Mientras los otros actúan, el momento es solo nuestro. La noche es larga, y el vino no espera.",
            addressedCharacterNames = listOf("Liana")
        )
        assertTrue(result.contains("Liana"))
        assertTrue(result.contains("el momento es solo nuestro"))
        assertTrue(result.contains("Aclara esa frase concreta"))
    }

    @Test
    fun doesNotAddAnchorForOrdinaryQuestionsOrMissingAntecedent() {
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build("Liana, trae el informe.", "Liana dijo: Hecho.", listOf("Liana"))
        )
        assertEquals(
            "",
            NarratorFollowUpContextBuilder.build("Liana, ¿qué insinúas?", "Liana dijo:", listOf("Liana"))
        )
    }

    @Test
    fun boundsTheQuotedAntecedent() {
        val result = NarratorFollowUpContextBuilder.build(
            "Liana, ¿qué insinúas?",
            "Liana dijo: " + "x".repeat(500),
            listOf("Liana"),
            maxChars = 40
        )
        assertTrue(result.length < 280)
        assertTrue(result.contains("x".repeat(40)))
    }
}
