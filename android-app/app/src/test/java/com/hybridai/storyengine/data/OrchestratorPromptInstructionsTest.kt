package com.hybridai.storyengine.data

import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorPromptInstructionsTest {
    @Test
    fun promptDefinesTheCompactEvidenceBoundWorldMemoryContract() {
        val prompt = OrchestratorPromptInstructions.toPromptText()
        listOf(
            "character=ficha",
            "categorías públicas: known_by vacío=público; lista=lectores.",
            "relationship/secret/knowledge",
            "presencia no prueba conocimiento",
            "secretos no se comparten por cercanía",
            "[LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO]",
            "fija known_by",
            "no mezcles alcances ni promociones a memoria pública",
            "Sin destinatario, omite",
            "Susurro: owner=emisor",
            "known_by=jugador+NPC destinatario",
            "Solo JSON",
            "known_by",
            "source_sequence",
            "evidence literal",
            "event_state=ordered|travelling|arrived|cancelled|provisional",
            "scene_presence=present|absent|unknown",
            "Orden jugador=pendiente:",
            "ordered no mueve",
            "arrived solo implica escena si present",
            "diálogo NPC sin corroborar=provisional",
            "event/chronology",
            "supersedes_source_sequence",
            "supersedes_source_offset",
            "arrived solo con llegada explícita completada",
            "cancelled solo con cancelación explícita",
            "sin ambas referencias exactas, no sustituye nada",
            "No inventes ETA",
            "character_developments",
            "character_candidates",
            "source_sequence",
            "evidence literal",
            "máximo 2 bloques/1 evolución/1 ficha",
            "400 tokens",
            "content≤160",
            "known_by≤4×48"
        ).forEach { assertTrue("Missing contract term: $it", prompt.contains(it)) }
        assertTrue(prompt.length < 2200)
    }
}
