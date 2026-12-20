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
        "character=ficha; relationship/secret/knowledge privados: owner=sujeto, known_by=lectores; vacío=nadie. " +
        "world/event/chronology/location/plot/protagonist: known_by vacío=público; lista=lectores. " +
        "Temporal: source_sequence [MENSAJE #N] + evidence/evidencia literal exacta ≤120; sin cita única del lote, omite. " +
        "location: event_state ordered|travelling|arrived|cancelled|provisional; origin/destination ≤48; scene_presence present|absent|unknown; story_time solo explícito. " +
        "Orden jugador=pendiente, no ejecución. ordered no mueve; travelling no llega; arrived no implica escena salvo present; unknown no implica presencia. " +
        "Solo narración explícita confirma movimientos NPC, también fuera de escena; diálogo NPC sin corroborar=provisional. " +
        "event/chronology: confirmed|provisional|corrected|cancelled; provisional confidence=hypothesis|unknown, scene_presence=unknown. " +
        "Corrección posterior mismo owner+title prevalece por secuencia; corrected sustituye anterior. Cancelado sin origin no revela ubicación. " +
        "No inventes ETA/distancias/resultados. Meta no es memoria. character_developments: solo cambios temporales, nunca rasgos permanentes ni protagonista. " +
        "JSON memory_blocks + character_developments; máximo 2 bloques/1 evolución; vacío si nada; ≤320 tokens. " +
        "Bloque: category,owner,title,content,confidence,importance 1-5,known_by,tags; límites owner/target/title 48, content 160, change/evidence 120, tags 4×24, known_by 4×48. " +
        "Temporal fields planos: source_sequence,event_state,origin,destination,story_time,scene_presence,evidence. " +
        """{"memory_blocks":[],"character_developments":[]}"""
}
