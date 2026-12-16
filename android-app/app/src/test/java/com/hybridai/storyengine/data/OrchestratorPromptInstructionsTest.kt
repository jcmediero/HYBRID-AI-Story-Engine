package com.hybridai.storyengine.data

import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPromptInstructionsTest {
    @Test
    fun promptDefinesTheStrictMemorySchemaNeededByTheParser() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        listOf(
            "\"summary\"",
            "\"character_developments\"",
            "\"memory_blocks\"",
            "\"known_by\"",
            "\"importance\"",
            "No confundas el sujeto owner",
            "Las instrucciones meta del jugador"
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
    }
}
