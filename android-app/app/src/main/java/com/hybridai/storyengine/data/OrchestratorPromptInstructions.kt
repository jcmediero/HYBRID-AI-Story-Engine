package com.hybridai.storyengine.data

/** Compact incremental contract for the small on-device Orchestrator. */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Continuidad, no escenas; solo pendientes, no rumores/planes. NPC solo saben lo vivido/aprendido. " +
        "character=ficha; relationship/secret/knowledge privados: owner=sujeto, known_by=lectores; vacío=nadie. " +
        "world/event/chronology/location/plot/protagonist: known_by vacío=público; lista=lectores. " +
        "Temporal: source_sequence [MENSAJE #N] + evidence literal única (≤120) del lote; sin ella, omite. " +
        "location: event_state=ordered|travelling|arrived|cancelled|provisional; origin/destination; scene_presence=present|absent|unknown. " +
        "Orden jugador=pendiente: ordered no mueve; travelling no llega; arrived solo implica escena si present. unknown no confirma presencia. " +
        "Narración confirma movimiento NPC fuera de escena; diálogo NPC sin corroborar=provisional. " +
        "event/chronology: confirmed|provisional|corrected|cancelled; provisional=hypothesis|unknown, scene_presence=unknown. " +
        "Corrección mismo owner+title prevalece por secuencia; corrected sustituye anterior. Cancelado sin origin no revela ubicación. " +
        "No inventes ETA ni distancias. Meta ≠ memoria. character_developments: solo cambios temporales; nunca rasgos permanentes ni protagonista. " +
        "JSON memory_blocks + character_developments; máximo 2 bloques/1 evolución; vacío si nada; ≤320 tokens. " +
        "Bloque: category,owner,title,content,confidence,importance,known_by,tags; owner/title/target≤48, content≤160, change/evidence≤120, tags≤4×24, known_by≤4×48. " +
        "Campos temporales planos: source_sequence,event_state,origin,destination,story_time,scene_presence,evidence. " +
        """{"memory_blocks":[],"character_developments":[]}"""
}
