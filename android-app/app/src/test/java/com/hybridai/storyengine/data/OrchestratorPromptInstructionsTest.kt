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
            "owner identifica al sujeto del bloque",
            "Las instrucciones meta del jugador"
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
    }
}
