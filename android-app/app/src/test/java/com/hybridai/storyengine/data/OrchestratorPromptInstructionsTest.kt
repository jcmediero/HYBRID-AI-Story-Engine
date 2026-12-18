package com.hybridai.storyengine.data

import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPromptInstructionsTest {
    @Test
    fun promptDefinesTheCompactIncrementalMemoryContract() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        listOf(
            "character_developments",
            "memory_blocks",
            "known_by",
            "importance",
            "owner=sujeto",
            "Meta no es memoria",
            "location",
            "character=ficha",
            "vacío=público",
            "importance 1-5",
            "máx. 2 bloques/1 evolución",
            "≤320 tokens",
            "content 160",
            "change/evidence 120",
            "tags 4×24",
            "known_by 4×48",
            "source_sequence",
            "evidence",
            "scene_presence",
            "ordered|travelling|arrived|cancelled",
            "No inventes ETA/distancias",
            "confidence=hypothesis|unknown",
            "Diálogo NPC sin corroborar: provisional",
            "present solo en escena",
            "Provisional: confidence=hypothesis|unknown, scene_presence=unknown",
            "unknown no implica presencia",
            "ordered no inicia viaje",
            "arrived no es presencia salvo present",
            "Orden del jugador=orden pendiente",
            "Narrador puede fijar movimientos NPC fuera de escena",
            "Corrección posterior prevalece por secuencia",
            "conserva exactamente owner y title",
            "corrected sustituye su versión previa",
            "cancelado no revela ubicación",
            "Prioriza ubicaciones."
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
    }
}
