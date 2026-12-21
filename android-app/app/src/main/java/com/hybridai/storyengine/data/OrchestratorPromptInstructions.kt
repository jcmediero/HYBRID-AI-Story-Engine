package com.hybridai.storyengine.data

/** Compact incremental contract for the small on-device Orchestrator. */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Continuidad, no escenas. NPC solo saben lo aprendido; presencia no prueba conocimiento; secretos no se comparten por cercanía. " +
        "character=ficha; categorías públicas: known_by vacío=público; lista=lectores. relationship/secret/knowledge: owner=sujeto, known_by=lectores; vacío=nadie. " +
        "Privado: [LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO] fija known_by; no mezcles alcances ni promociones a memoria pública. Sin destinatario, omite. Susurro: owner=emisor; known_by=jugador+NPC destinatario. " +
        "Solo JSON. " +
        "Temporal: source_sequence [MENSAJE #N] + evidence literal (≤120) del lote; sin ella, omite. " +
        "location: ordered solo para orden explícita del jugador; travelling solo si el desplazamiento ha comenzado y aún no llegó; arrived solo con llegada explícita completada, nunca por 'se dirige/va hacia'; cancelled solo con cancelación explícita; provisional para afirmaciones no corroboradas. origin/destination≤48; scene_presence=present|absent|unknown. " +
        "Orden jugador=pendiente: ordered no mueve; travelling no llega; arrived solo implica escena si present. unknown no confirma presencia. " +
        "Narración confirma movimiento NPC fuera de escena; diálogo NPC sin corroborar=provisional. " +
        "Provisional: hypothesis/unknown; presence=unknown. event/chronology: confirmed/provisional/corrected/cancelled. " +
        "Corrección: corrected debe incluir supersedes_source_sequence y supersedes_source_offset con la secuencia y posición exactas de la evidencia anterior que rectifica, copiadas de su bloque de memoria; nunca inventes offsets. Sin ambas referencias exactas, no sustituye nada. No deduzcas identidad por owner+title. Cancelado sin origen no revela ubicación; No inventes ETA. " +
        "character_candidates: 0-1 NPC nuevo y nombrado, solo si aparece/actúa en el lote; nunca protagonista, grupos ni meras menciones. " +
        "No repitas fichas ni alias existentes. Evidencia literal obligatoria y source_sequence del mensaje exacto; sin evidencia pública, []. " +
        "Campos: name≤48, aliases≤3, description≤160, source_sequence, evidence≤120. No inventes trasfondo ni voz. " +
        "character_developments: solo cambios temporales; nunca rasgos permanentes ni protagonista. " +
        "JSON memory_blocks + character_developments + character_candidates; máximo 2 bloques/1 evolución/1 ficha; vacío si nada; ≤400 tokens. " +
        "Bloque: category,owner,title,content,confidence,importance,known_by,tags; owner/title/target≤48, content≤160, change/evidence≤120, tags≤4×24, known_by≤4×48. " +
        "Campos temporales: source_sequence,event_state,origin,destination,story_time≤32,scene_presence,evidence; corrected añade supersedes_source_sequence y supersedes_source_offset; ambos identifican una evidencia de una secuencia estrictamente anterior y deben copiarse literalmente de la memoria recuperada. " +
        """{"memory_blocks":[],"character_developments":[],"character_candidates":[]}"""
}
