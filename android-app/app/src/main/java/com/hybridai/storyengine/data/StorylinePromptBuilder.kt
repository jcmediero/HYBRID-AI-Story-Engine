package com.hybridai.storyengine.data

/** Optional player-authored plot outline, deliberately framed as flexible guidance. */
internal object StorylinePromptBuilder {
    const val MAX_CHARS = 5000

    fun toPromptText(storyline: String): String {
        val content = storyline.trim().take(MAX_CHARS)
        if (content.isBlank()) return ""
        return buildString {
            appendLine("STORYLINE PREPARADA POR EL JUGADOR (GUÍA FLEXIBLE, NO GUION OBLIGATORIO):")
            appendLine(
                "Úsala para orientar el tono, los temas y las posibilidades futuras. No des por ocurrido ningún hito hasta que suceda en la historia. " +
                    "No fuerces escenas, decisiones, diálogos ni acciones del protagonista; la agencia del jugador y sus elecciones actuales tienen prioridad. " +
                    "No adelantes giros, secretos ni acontecimientos futuros antes de que la narración los alcance de forma natural. " +
                    "Si el jugador toma otro rumbo, adapta la trama sin romper el canon ya establecido."
            )
            appendLine(content)
        }
    }
}
