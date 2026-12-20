package com.hybridai.storyengine.data

/** Compact incremental contract for the small on-device Orchestrator. */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Continuidad, no escenas; procesa pendientes, no rumores/planes. NPC solo saben lo vivido/aprendido. " +
        "character=ficha; relationship/secret/knowledge privados: owner=sujeto, known_by=lectores; vacío=nadie. " +
        "world/event/chronology/location/plot/protagonist: known_by vacío=público; lista=lectores. " +
        "Temporal: source_sequence [MENSAJE #N] y evidence literal única (≤120); si no está exacta en lote, omite. " +
        "location: event_state ordered|travelling|arrived|cancelled|provisional; origin/destination ≤48; scene_presence present|absent|unknown; story_time explícito. " +
        "Orden jugador=pendiente: ordered no mueve; travelling no llega; arrived solo implica escena si present. unknown no confirma presencia. " +
        "Solo narración confirma movimiento NPC fuera de escena; diálogo NPC sin corroborar=provisional. " +
        "event/chronology: confirmed|provisional|corrected|cancelled; provisional=hypothesis|unknown, scene_presence=unknown. " +
        "Corrección mismo owner+title prevalece por secuencia; corrected sustituye anterior. Cancelado sin origin no revela ubicación. " +
        "Sin ETA/distancias/resultados inventados. Meta no es memoria. character_developments: solo cambios temporales, nunca rasgos permanentes ni protagonista. " +
        "JSON memory_blocks + character_developments; máximo 2 bloques/1 evolución; vacío si nada; ≤320 tokens. " +
        "Bloque: category,owner,title,content,confidence,importance 1-5,known_by,tags; límites title/owner/target 48, content 160, change/evidence 120, tags 4×24, known_by 4×48. " +
        "Campos temporales planos: source_sequence,event_state,origin,destination,story_time,scene_presence,evidence. " +
        """{"memory_blocks":[],"character_developments":[]}"""
}
