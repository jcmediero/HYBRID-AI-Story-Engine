package com.hybridai.storyengine.data

import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPromptInstructionsTest {
    @Test
    fun promptDefinesTheCompactEvidenceBoundWorldMemoryContract() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        listOf(
            "character=ficha",
            "relationship/secret/knowledge privados",
            "known_by",
            "source_sequence",
            "evidence literal exacta",
            "event_state ordered|travelling|arrived|cancelled|provisional",
            "scene_presence present|absent|unknown",
            "Orden jugador=pendiente, no ejecución",
            "ordered no mueve",
            "arrived no implica escena salvo present",
            "diálogo NPC sin corroborar=provisional",
            "event/chronology",
            "corrected sustituye anterior",
            "No inventes ETA/distancias",
            "character_developments",
            "memory_blocks",
            "máximo 2 bloques/1 evolución",
            "320 tokens",
            "content 160",
            "known_by 4×48"
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
        assertTrue(prompt.length < 1500)
    }
}
