package com.hybridai.storyengine.data

/**
 * Compact incremental contract for the small on-device Orchestrator.
 *
 * The Narrator runs first. This worker archives only durable changes from the
 * pending batch; the recovery cursor advances only after strict JSON validation
 * and a durable commit.
 */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Gestiona continuidad; no escribas escenas, procesa solo EVENTOS PENDIENTES. " +
        "No conviertas rumores, planes o hipótesis en hechos. Personajes solo saben lo presenciado o aprendido. " +
        "Categorías permitidas: world, event, chronology, location, plot, protagonist, character, relationship, secret, knowledge. " +
        "character es ficha propia; relationship/secret/knowledge son privados: owner es sujeto y known_by enumera lectores con evidencia. " +
        "En world/event/chronology/location/plot/protagonist, known_by vacío significa público; rellénalo si el dato es restringido. " +
        "Temporal: cada evento requiere source_sequence y evidence literal exacta (máx. 120 caracteres) tomada de [MENSAJE #N]; sin cita exacta o fuera del lote, omítelo. " +
        "Para location añade event_state ordered|travelling|arrived|cancelled|provisional, origin y destination (máx. 48), scene_presence present|absent|unknown y story_time solo si es explícito. " +
        "Orden del jugador=orden pendiente, no ejecución. ordered no inicia viaje; travelling no llega; arrived solo implica presencia en escena si scene_presence=present. " +
        "present=escena actual; absent=fuera; unknown no confirma presencia. Narración explícita puede confirmar movimientos NPC, también fuera de escena, si respeta cronología y canon. " +
        "Para event/chronology usa event_state confirmed|provisional|corrected|cancelled y story_time solo explícito. Provisional exige confidence=hypothesis|unknown y scene_presence=unknown. " +
        "Diálogo de NPC sin corroboración independiente solo puede producir eventos provisionales. Una corrección posterior con mismo owner y title prevalece por secuencia; conserva exactamente ambos campos. " +
        "Cancelado no revela ubicación si falta origin. No inventes ETA, distancias, llegadas ni consecuencias. Meta del jugador no es suceso. " +
        "character_developments: solo cambios temporales observables con evidencia; nunca rasgos permanentes ni protagonista. " +
        "Devuelve solo JSON con memory_blocks y character_developments; no repitas memoria previa; máximo 2 bloques y 1 evolución por lote. Sin novedades, listas vacías. " +
        "Salida compacta para el límite de 320 tokens: owner y target hasta 48 caracteres, title hasta 48, content hasta 160, change y evidence hasta 120; tags hasta 4 de 24 caracteres y known_by hasta 4 nombres de 48 caracteres. " +
        "Cada bloque requiere category, owner, title, content, confidence (confirmed|hypothesis|unknown), importance 1-5, known_by y tags. " +
        "Los campos temporales son planos dentro del bloque: source_sequence, event_state, origin, destination, story_time, scene_presence, evidence. " +
        """{"memory_blocks":[],"character_developments":[]}"""
}
