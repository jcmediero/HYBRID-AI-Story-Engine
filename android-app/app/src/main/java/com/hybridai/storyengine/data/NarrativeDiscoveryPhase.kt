package com.hybridai.storyengine.data

/** Keeps the opening flexible while early player turns establish the story. */
internal object NarrativeDiscoveryPhase {
    const val DISCOVERY_TURNS = 6

    fun isActive(playerTurnCount: Int): Boolean = playerTurnCount in 1..DISCOVERY_TURNS

    fun shouldReviewMemory(playerTurnCount: Int): Boolean =
        playerTurnCount in 1..DISCOVERY_TURNS && playerTurnCount % 2 == 0

    fun openingDirective(hasInitialIdea: Boolean): String =
        if (hasInitialIdea) {
            "APERTURA: toma la idea inicial como punto de partida flexible. Presenta el entorno y un estímulo concreto; no cierres el conflicto ni decidas acciones del protagonista."
        } else {
            "APERTURA LIBRE: no impongas género, pasado ni personalidad al protagonista. Abre con una situación sugerente y un detalle concreto que permita al jugador definir el rumbo."
        }

    fun discoveryDirective(playerTurnCount: Int): String =
        if (isActive(playerTurnCount)) {
            "DESCUBRIMIENTO (${playerTurnCount}/$DISCOVERY_TURNS): deja que el tono y la dirección emerjan de las elecciones explícitas del jugador. No atribuyas rasgos, emociones ni motivaciones no confirmados. Mantén abiertas las posibilidades y adapta el mundo sin forzar un arco."
        } else ""
}
