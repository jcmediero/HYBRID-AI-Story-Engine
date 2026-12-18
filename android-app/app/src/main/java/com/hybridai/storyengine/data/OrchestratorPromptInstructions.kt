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
        "Rumores, planes e hipótesis no son hechos; distingue confirmados, hipótesis y desconocidos. " +
        "Personajes solo saben lo presenciado o aprendido. Categorías permitidas: world, event, chronology, location, plot, protagonist, character, relationship, secret, knowledge. " +
        "character contiene solo ficha o biografía propia; relationship, secret y knowledge usan known_by. En esas categorías, owner es el sujeto y known_by solo incluye quienes recibieron evidencia; si hay duda, queda vacío. " +
        "Meta del jugador no son sucesos ni órdenes de memoria. " +
        "character_developments: solo cambios temporales observables con evidencia; nunca rasgos permanentes ni protagonista. " +
        "Devuelve solo JSON con memory_blocks y character_developments; no repitas memoria previa; máximo 2 bloques. Sin novedades, listas vacías. " +
        "Cada bloque requiere category, owner, title, content, confidence (confirmed|hypothesis|unknown), importance, known_by y tags. " +
        """{"memory_blocks":[],"character_developments":[]}"""
}
