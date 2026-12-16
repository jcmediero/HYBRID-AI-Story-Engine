package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorylinePromptBuilderTest {
    @Test
    fun blankStorylineAddsNoPromptTokens() {
        assertEquals("", StorylinePromptBuilder.toPromptText("  \n "))
    }

    @Test
    fun storylineIsGuidanceAndNeverOverridesPlayerAgency() {
        val prompt = StorylinePromptBuilder.toPromptText("La protagonista descubrirá una ciudad oculta.")
        assertTrue(prompt.contains("GUÍA FLEXIBLE, NO GUION OBLIGATORIO"))
        assertTrue(prompt.contains("No fuerces escenas"))
        assertTrue(prompt.contains("la agencia del jugador"))
        assertTrue(prompt.contains("No adelantes giros"))
        assertTrue(prompt.contains("ciudad oculta"))
    }

    @Test
    fun storylineLengthIsBoundedWithoutDroppingItsOpening() {
        val input = "A".repeat(StorylinePromptBuilder.MAX_CHARS + 100)
        val prompt = StorylinePromptBuilder.toPromptText(input)
        assertTrue(prompt.endsWith("A".repeat(StorylinePromptBuilder.MAX_CHARS)))
        assertTrue(prompt.length < StorylinePromptBuilder.MAX_CHARS + 600)
    }
}
