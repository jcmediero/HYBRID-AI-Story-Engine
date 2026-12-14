package com.hybridai.storyengine

import com.hybridai.storyengine.data.StoryMemory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NarrativeRulesTest {
    @Test
    fun personalityOnlyDirectionSkipsOrchestrator() {
        assertFalse(
            shouldUpdateContinuity(
                "(Haz que Hermans sea más sarcástico y bromista.)",
                StoryMemory()
            )
        )
    }

    @Test
    fun relationshipAliasPersonalityDirectionSkipsOrchestrator() {
        assertFalse(
            shouldUpdateContinuity(
                "(A partir de ahora, mi hermana es más desconfiada con los desconocidos.)",
                StoryMemory()
            )
        )
    }

    @Test
    fun personalityDirectionWithCanonicalEventStillUsesOrchestrator() {
        assertTrue(
            shouldUpdateContinuity(
                "(Haz que Hermans sea más bromista y recuerda que ha encontrado la llave.)",
                StoryMemory()
            )
        )
    }

    @Test
    fun ordinaryCanonicalEventStillUsesOrchestrator() {
        assertTrue(
            shouldUpdateContinuity(
                "He encontrado la llave que abre la cripta.",
                StoryMemory()
            )
        )
    }

    @Test
    fun nonPersonalityParentheticalStillUsesOrchestrator() {
        assertTrue(
            shouldUpdateContinuity(
                "(Recuerda que la llave está en el sótano.)",
                StoryMemory()
            )
        )
    }

    @Test
    fun removesPersonalityOnlyMetaTextFromRecentDialogue() {
        val result = removePersonalityOnlyParentheticalInstructions(
            "Hermans (Haz que sea más bromista.) se acerca."
        )

        assertFalse(result.contains("Haz que sea más bromista"))
        assertTrue(result.contains("Hermans"))
        assertTrue(result.contains("se acerca"))
    }

    @Test
    fun preservesNonPersonalityMetaInstructionsInRecentDialogue() {
        val instruction = "(Recuerda que la llave está en el sótano.)"

        assertTrue(
            removePersonalityOnlyParentheticalInstructions(instruction).contains("Recuerda")
        )
    }
}
