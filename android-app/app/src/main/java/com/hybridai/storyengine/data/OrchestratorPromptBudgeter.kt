package com.hybridai.storyengine.data

/**
 * Builds a bounded Orchestrator prompt while preserving the complete pending
 * recovery batch. Optional context is clipped by priority, never the events
 * whose sequence will be committed by the recovery cursor.
 */
internal object OrchestratorPromptBudgeter {
    const val MAX_PROMPT_CHARS = 5_500

    data class OptionalSection(
        val label: String,
        val content: String,
        val maxChars: Int
    )

    fun build(
        instructions: String,
        pendingEvents: String,
        optionalSections: List<OptionalSection>,
        maxChars: Int = MAX_PROMPT_CHARS
    ): String {
        require(maxChars > 0) { "El presupuesto del prompt debe ser positivo." }
        require(optionalSections.all { it.maxChars >= 0 }) {
            "Los límites de contexto opcional no pueden ser negativos."
        }

        val pendingSection = "\nEVENTOS PENDIENTES PARA PROCESAR (única fuente para extraer cambios y avanzar el cursor): " +
            pendingEvents.ifBlank { "Ninguno." }
        val mandatory = instructions.trim() + pendingSection
        require(mandatory.length <= maxChars) {
            "El lote pendiente supera el presupuesto seguro del Orquestador; no se debe avanzar el cursor."
        }

        val result = StringBuilder(mandatory)
        var remaining = maxChars - mandatory.length
        optionalSections.forEach { section ->
            if (remaining <= 0 || section.content.isBlank()) return@forEach
            val label = "\n${section.label}: "
            val available = (remaining - label.length).coerceAtLeast(0)
            if (available == 0) return@forEach
            val value = section.content.take(minOf(section.maxChars, available))
            if (value.isNotBlank()) {
                result.append(label).append(value)
                remaining -= label.length + value.length
            }
        }
        return result.toString()
    }
}
