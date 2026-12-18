package com.hybridai.storyengine.data

import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPromptInstructionsTest {
    @Test
    fun promptDefinesTheCompactIncrementalMemoryContract() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        listOf(
            "\"character_developments\"",
            "\"memory_blocks\"",
            "known_by",
            "importance",
            "owner es el sujeto",
            "Meta del jugador",
            "location",
            "character es solo ficha propia",
            "known_by vacío significa público"
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
    }
}
