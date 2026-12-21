package com.hybridai.storyengine

import com.hybridai.storyengine.data.StoryMemory
import com.hybridai.storyengine.data.ChatSegmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrativeRulesTest {
    @Test
    fun directSpeakerValidationDropsWrongNpcWithoutReassigningTheirWords() {
        val segments = listOf(
            NarrativeSegment("Murray responde.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Murray"),
            NarrativeSegment("Azazel se adelanta.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Azazel"),
            NarrativeSegment("La sala queda en silencio.", ChatSegmentKind.NARRATION.key)
        )

        val result = validateDialogueSpeakerAttribution(segments, listOf("Murray"))

        assertEquals(listOf("Murray", ""), result.segments.map { it.speakerName })
        assertEquals(listOf("Azazel"), result.rejectedSpeakerNames)
        assertEquals("Murray responde.", result.segments.first().text)
        assertEquals("La sala queda en silencio.", result.segments.last().text)
    }

    @Test
    fun routedTurnRejectsRepeatedDialogueBlocksFromTheSameNpc() {
        val segments = listOf(
            NarrativeSegment("Murray propone avanzar.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Murray"),
            NarrativeSegment("Azazel discrepa.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Azazel"),
            NarrativeSegment("Azazel repite la misma postura.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Azazel"),
            NarrativeSegment("La discusión continúa.", ChatSegmentKind.NARRATION.key)
        )

        val result = validateDialogueSpeakerAttribution(segments, listOf("Murray", "Azazel"))

        assertEquals(listOf("Murray", "Azazel", ""), result.segments.map { it.speakerName })
        assertEquals(listOf("Azazel (bloque repetido)"), result.rejectedSpeakerNames)
    }

    @Test
    fun emptyAllowedSpeakerListRejectsAllNpcDialogueButKeepsNarration() {
        val segments = listOf(
            NarrativeSegment("No debería hablar.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Belfish"),
            NarrativeSegment("La puerta permanece cerrada.", ChatSegmentKind.NARRATION.key)
        )

        val result = validateDialogueSpeakerAttribution(segments, emptyList())

        assertEquals(listOf("La puerta permanece cerrada."), result.segments.map { it.text })
        assertEquals(listOf("Belfish"), result.rejectedSpeakerNames)
    }

    @Test
    fun nullAllowedSpeakerListDoesNotRestrictOrdinaryOpenTurn() {
        val segments = listOf(
            NarrativeSegment("Murray habla.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Murray"),
            NarrativeSegment("Azazel responde.", ChatSegmentKind.CHARACTER_DIALOGUE.key, "Azazel")
        )

        val result = validateDialogueSpeakerAttribution(segments, null)

        assertEquals(segments, result.segments)
        assertTrue(result.rejectedSpeakerNames.isEmpty())
    }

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
