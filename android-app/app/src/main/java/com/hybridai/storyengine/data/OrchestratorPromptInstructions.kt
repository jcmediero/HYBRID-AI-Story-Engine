package com.hybridai.storyengine.data

/** Compact incremental contract for the small on-device Orchestrator. */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Continuidad, no escenas; pendientes, no rumores. NPC saben lo aprendido: known_by=testigos/receptores; presencia no prueba conocimiento; secretos no se comparten por cercanía. " +
        "character=ficha; world/event/chronology/location/plot/protagonist: known_by vacío=público; lista=lectores. relationship/secret/knowledge privados: owner=sujeto, known_by=lectores; vacío=nadie. " +
        "Susurro: [LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO] enumera al jugador y a los NPC destinatarios; es metadato vinculante; conserva ese alcance en cada lote y contexto reciente. known_by debe incluir a todos y solo esos lectores. " +
        "No conviertas contenido privado en world/event/chronology/location/plot público; archívalo solo como secret/knowledge/relationship con known_by limitado a lectores indicados. " +
        "Si falta destinatario explícito, no archives el contenido privado. Nunca amplíes known_by por presencia, mención o inferencia. " +
        "Susurro: owner=emisor; known_by=emisor+destinatario; no presentes por proximidad. " +
        "Solo JSON; sin razonamiento. " +
        "Temporal: source_sequence [MENSAJE #N] + evidence literal única (≤120) del lote; sin ella, omite. " +
        "location: event_state=ordered|travelling|arrived|cancelled|provisional; origin/destination≤48; scene_presence=present|absent|unknown. " +
        "Orden jugador=pendiente: ordered no mueve; travelling no llega; arrived solo implica escena si present. unknown no confirma presencia. " +
        "Narración confirma movimiento NPC fuera de escena; diálogo NPC sin corroborar=provisional. " +
        "Provisional=confidence hypothesis|unknown, scene_presence unknown. event/chronology: confirmed|provisional|corrected|cancelled. " +
        "Corrección por owner+title y secuencia; corrected sustituye anterior. Cancelado sin origin no revela ubicación. No inventes ETA. " +
        "character_developments: solo cambios temporales; nunca rasgos permanentes ni protagonista. " +
        "JSON memory_blocks + character_developments; máximo 2 bloques/1 evolución; vacío si nada; ≤320 tokens. " +
        "Bloque: category,owner,title,content,confidence,importance,known_by,tags; owner/title/target≤48, content≤160, change/evidence≤120, tags≤4×24, known_by≤4×48. " +
        "Campos temporales: source_sequence,event_state,origin,destination,story_time≤32,scene_presence,evidence. " +
        """{"memory_blocks":[],"character_developments":[]}"""
}
