package com.hybridai.storyengine.data

/** Compact incremental contract for the small on-device Orchestrator. */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Continuidad, no escenas; pendientes, no rumores. " +
        "NPC: solo lo aprendido; presencia≠conocimiento; known_by=testigos; secretos no se comparten por proximidad. " +
        "character=ficha; world/event/chronology/location/plot/protagonist: known_by vacío=público, lista=lectores; relationship/secret/knowledge: owner=sujeto, known_by=lectores, vacío=nadie. " +
        "Susurro: owner=emisor; known_by=emisor+destinatario. " +
        "Lote privado: sin globales/evoluciones; known_by exacto al lote; si no, listas vacías. " +
        "Solo JSON; sin razonamiento. " +
        "Temporal: source_sequence + evidencia literal única del lote (≤120); si no, omite. " +
        "location: event_state=ordered|travelling|arrived|cancelled|provisional; origin/destination≤48; scene_presence=present|absent|unknown. " +
        "Orden jugador=pendiente: ordered no mueve; travelling no llega; arrived solo implica escena si present. unknown no confirma presencia. " +
        "Narración confirma movimiento NPC fuera de escena; diálogo NPC sin corroborar=provisional. " +
        "Provisional: confidence=hypothesis|unknown; scene_presence=unknown. event/chronology: confirmed|provisional|corrected|cancelled. " +
        "Corrección por owner+title+secuencia; corrected sustituye anterior. Cancelado sin origin no revela ubicación; no inventes ETA. " +
        "character_developments: solo cambios temporales; no rasgos ni protagonista. " +
        "JSON: memory_blocks + character_developments; máx. 2 bloques/1 evolución; vacío si nada; ≤320 tokens. " +
        "Bloque: category,owner,title,content,confidence,importance,known_by,tags; owner/title/target≤48, content≤160, change/evidence≤120, tags≤4×24, known_by≤4×48. " +
        "Campos temporales: source_sequence,event_state,origin,destination,story_time≤32,scene_presence,evidence. " +
        """{"memory_blocks":[],"character_developments":[]}"""

}
