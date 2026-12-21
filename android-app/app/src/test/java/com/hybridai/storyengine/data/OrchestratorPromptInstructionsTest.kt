package com.hybridai.storyengine.data

import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPromptInstructionsTest {
    @Test
    fun promptDefinesTheCompactEvidenceBoundWorldMemoryContract() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        listOf(
            "character=ficha",
            "character=ficha; world/event/chronology/location/plot/protagonist: known_by vacío=público; lista=lectores.",
            "relationship/secret/knowledge privados",
            "known_by=testigos/receptores",
            "presencia no prueba conocimiento",
            "secretos no se comparten por cercanía",
            "[LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO]",
            "conserva ese alcance en cada lote y contexto reciente",
            "No conviertas contenido privado en world/event/chronology/location/plot público",
            "known_by limitado a lectores indicados",
            "Nunca amplíes known_by por presencia, mención o inferencia",
            "Susurro: owner=emisor",
            "known_by=emisor+destinatario",
            "Solo JSON; sin razonamiento",
            "known_by",
            "source_sequence",
            "evidence literal única",
            "event_state=ordered|travelling|arrived|cancelled|provisional",
            "scene_presence=present|absent|unknown",
            "Orden jugador=pendiente:",
            "ordered no mueve",
            "arrived solo implica escena si present",
            "diálogo NPC sin corroborar=provisional",
            "event/chronology",
            "corrected sustituye anterior",
            "No inventes ETA",
            "character_developments",
            "memory_blocks",
            "máximo 2 bloques/1 evolución",
            "320 tokens",
            "content≤160",
            "known_by≤4×48"
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
        assertTrue(prompt.length < 1700)
    }
}
