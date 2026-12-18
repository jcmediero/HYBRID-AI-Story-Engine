package com.hybridai.storyengine.data

/**
 * Compact incremental contract for the small on-device Orchestrator.
 *
 * The Narrator runs first. This worker archives only durable changes from the
 * pending batch; the recovery cursor advances only after strict validation and commit.
 */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Continuidad, no escenas. Solo pendientes; no rumores/planes/hipótesis. NPC: solo lo vivido/aprendido. " +
        "character=ficha; privados relationship/secret/knowledge: owner=sujeto, known_by=lectores; vacío=público. " +
        "Temporal: source_sequence [#N]+evidence/evidencia literal ≤120; sin cita, omite. " +
        "location dinámica owner=NPC; state ordered|travelling|arrived|cancelled|provisional; origin/destination ≤48; scene_presence present|absent|unknown; story_time solo explícito. " +
        "present solo en escena; absent fuera; unknown no implica presencia. Orden del jugador=orden pendiente, no ejecución. Solo narración explícita mueve. " +
        "Narrador puede fijar movimientos NPC fuera de escena si respeta canon. ordered no inicia viaje; travelling no llega; arrived no es presencia salvo present. " +
        "Corrección posterior prevalece por secuencia; conserva exactamente owner y title; corrected sustituye su versión previa. cancelado no revela ubicación sin origen. Prioriza ubicaciones. " +
        "event/chronology state confirmed|provisional|corrected|cancelled. Provisional: confidence=hypothesis|unknown, scene_presence=unknown. Diálogo NPC sin corroborar: provisional. " +
        "No inventes ETA/distancias. Meta no es memoria. character_developments: cambios temporales. " +
        "JSON memory_blocks + character_developments; máx. 2 bloques/1 evolución; vacío si nada; ≤320 tokens. " +
        "Bloque category,owner,title,content,confidence,importance 1-5,known_by,tags. Límites owner/target/title 48; content 160; change/evidence 120; tags 4×24; known_by 4×48."
}