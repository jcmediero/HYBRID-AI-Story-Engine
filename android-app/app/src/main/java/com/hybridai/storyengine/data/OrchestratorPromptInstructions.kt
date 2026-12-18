package com.hybridai.storyengine.data

/**
 * Compact incremental contract for the small on-device Orchestrator.
 *
 * The Narrator runs first. This worker archives only durable changes from the
 * pending batch; the recovery cursor is advanced only after strict JSON
 * validation and a durable commit.
 */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Gestiona continuidad; no escribas escenas, procesa solo EVENTOS PENDIENTES. " +
        "No conviertas rumores, planes o hipótesis en hechos. " +
        "Personajes solo saben lo presenciado o aprendido. Categorías permitidas: world, event, chronology, location, plot, protagonist, character, relationship, secret, knowledge. " +
        "character es solo ficha propia; relationship/secret/knowledge son privados: owner es el sujeto y known_by enumera lectores con evidencia (vacío si nadie). " +
        "En world/event/chronology/location/plot/protagonist, known_by vacío significa público; rellénalo si el dato es restringido. " +
        "Meta del jugador no son sucesos ni órdenes de memoria. " +
        "character_developments: solo cambios temporales observables con evidencia; nunca rasgos permanentes ni protagonista. " +
        "Devuelve solo JSON con memory_blocks y character_developments; no repitas memoria previa; máximo 2 bloques y 1 evolución por lote. Sin novedades, listas vacías. " +
        "Salida compacta para el límite de 320 tokens: owner y target hasta 48 caracteres, title hasta 48, content hasta 160, change y evidence hasta 120; tags hasta 4 de 24 caracteres y known_by hasta 4 nombres de 32 caracteres. " +
        "Cada bloque requiere category, owner, title, content, confidence (confirmed|hypothesis|unknown), importance 1-5, known_by y tags. " +
        """{"memory_blocks":[],"character_developments":[]}"""
}
