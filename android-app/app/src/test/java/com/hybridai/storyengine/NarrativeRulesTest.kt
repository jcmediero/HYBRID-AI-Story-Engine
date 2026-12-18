package com.hybridai.storyengine

import com.hybridai.storyengine.data.StoryMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrativeRulesTest {
    @Test
    fun explicitCorrectionToCurrentVoiceAndEmotionIsNotDiscardedAsPersonality() {
        val correction = "Mi voz no era angustia, sino una orden con rabia desbocada"
        val playerMessage = " (" + correction + ") "

        assertTrue(isTransientPlayerCorrection(correction))
        assertFalse(isPersonalityOnlyDirection(correction))
        assertEquals(listOf(correction), extractParentheticalInstructions(playerMessage))
        assertEquals(playerMessage, removePersonalityOnlyParentheticalInstructions(playerMessage))
        assertEquals(
            listOf(correction),
            extractParentheticalInstructions(playerMessage).filterNot(::isPersonalityOnlyDirection)
        )
    }

    @Test
    fun transientSceneCorrectionDoesNotScheduleOrchestratorMemoryWork() {
        val correction = "(Mi voz no era angustia, sino una orden con rabia desbocada)"

        assertFalse(shouldUpdateContinuity(correction, StoryMemory()))
    }

    @Test
    fun stableVoiceAndPersonalityDirectionStillUsesDedicatedPersonalityMemory() {
        val direction = "Mantén una voz grave, serena y reservada"

        assertFalse(isTransientPlayerCorrection(direction))
        assertTrue(isPersonalityOnlyDirection(direction))
        assertEquals("Alexander entra en la sala.", removePersonalityOnlyParentheticalInstructions(
            "Alexander entra en la sala. ($direction)"
        ))
        assertFalse(shouldUpdateContinuity("($direction)", StoryMemory()))
    }

    @Test
    fun correctionContainingDurableStoryChangeStillSchedulesMemoryReview() {
        val correction = "(Mi voz no era angustia; he descubierto que Murray murió)"

        assertFalse(isTransientPlayerCorrection(correction))
        assertTrue(shouldUpdateContinuity(correction, StoryMemory()))
    }
}
