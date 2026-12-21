package com.hybridai.storyengine

/**
 * Names the exact, post-budget sources that form a Narrator request.
 *
 * Diagnostic overlap must be attributed to these values, not to a parallel
 * human-readable preview that may contain text the model never received.
 */
internal object NarratorPromptAudit {
    fun sourceSections(
        systemPrompt: String,
        budget: NarratorPromptBudgetResult
    ): LinkedHashMap<String, String> {
        val sections = linkedMapOf<String, String>()

        fun add(name: String, value: String) {
            if (value.isNotBlank()) sections[name] = value
        }

        add("SYSTEM_PROMPT", systemPrompt)
        add(
            "HISTORIAL_INYECTADO",
            budget.history.joinToString("\n") { (role, content) ->
                "${role.uppercase()}: $content"
            }
        )
        add("CONTINUIDAD", budget.parts.continuity)
        add("MEMORIA_SEGMENTADA", budget.parts.selectedMemoryBlocks)
        add("IDENTIDADES", budget.parts.identities)
        add("CONFIGURACION_NARRATIVA", budget.parts.personality)
        add(
            "INSTRUCCIONES_META",
            budget.parts.playerInstructions.filter { it.isNotBlank() }.joinToString("\n")
        )
        add("DIRECTIVA_TURNO", budget.parts.turnDirective)
        add("ACCION_JUGADOR", budget.parts.playerAction)
        return sections
    }
}
