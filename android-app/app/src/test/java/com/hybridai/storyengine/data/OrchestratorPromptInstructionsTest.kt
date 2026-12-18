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
            "known_by vacío significa público",
            "importance 1-5",
            "máximo 2 bloques y 1 evolución",
            "límite de 320 tokens",
            "content hasta 160",
            "change y evidence hasta 120",
            "tags hasta 4 de 24 caracteres",
            "known_by hasta 4 nombres de 48 caracteres"
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
    }
}
