package com.hybridai.storyengine.data

/** Keeps the opening flexible while early player turns establish the story. */
internal object NarrativeDiscoveryPhase {
    const val DISCOVERY_TURNS = 6

    fun isActive(playerTurnCount: Int): Boolean = playerTurnCount in 1..DISCOVERY_TURNS

    /**
     * Review frequently while the story establishes its foundations, then less often
     * to keep memory fresh without paying for an Orchestrator pass on every turn.
     */
    fun shouldReviewMemory(playerTurnCount: Int): Boolean = when {
        playerTurnCount in 1..DISCOVERY_TURNS -> playerTurnCount % 2 == 0
        playerTurnCount > DISCOVERY_TURNS -> playerTurnCount % 4 == 0
        else -> false
    }

    fun openingDirective(hasInitialIdea: Boolean): String =
        if (hasInitialIdea) {
            "APERTURA: usa la idea como semilla, no como trama cerrada. Presenta un estímulo concreto sin decidir acciones del protagonista."
        } else {
            "APERTURA LIBRE: presenta una situación abierta sin fijar género, pasado ni personalidad. Deja al jugador elegir el rumbo."
        }

    fun discoveryDirective(playerTurnCount: Int): String =
        if (isActive(playerTurnCount)) {
            "DESCUBRIMIENTO: deja que tono y rumbo surjan de elecciones explícitas. No atribuyas al protagonista rasgos, emociones ni pasado no confirmados; mantén abiertas las posibilidades."
        } else ""
}
