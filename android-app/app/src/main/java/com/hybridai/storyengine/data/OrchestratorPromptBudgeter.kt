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

    data class TokenBudgetResult(
        val prompt: String,
        val promptTokens: Int,
        val initialPromptTokens: Int,
        val maximumPromptTokens: Int,
        val removedOptionalCharacters: Int
    ) {
        val fits: Boolean get() = promptTokens in 1..maximumPromptTokens
    }

    /**
     * Uses the active Orchestrator's exact tokenizer to reduce optional context.
     * Pending events and instructions are mandatory and are never truncated.
     */
    suspend fun fitToTokenBudget(
        instructions: String,
        pendingEvents: String,
        optionalSections: List<OptionalSection>,
        maxPromptTokens: Int,
        countTokens: suspend (String) -> Int,
        maxChars: Int = MAX_PROMPT_CHARS
    ): TokenBudgetResult {
        require(maxPromptTokens > 0) { "El presupuesto de tokens debe ser positivo." }
        val pendingSection = "\\nEVENTOS PENDIENTES PARA PROCESAR (única fuente para extraer cambios y avanzar el cursor): " +
            pendingEvents.ifBlank { "Ninguno." }
        val mandatoryChars = instructions.trim().length + pendingSection.length
        val initialCharLimit = maxOf(maxChars, mandatoryChars)
        val initialPrompt = build(instructions, pendingEvents, optionalSections, initialCharLimit)
        val initialTokens = countTokens(initialPrompt)
        if (initialTokens <= maxPromptTokens) {
            return TokenBudgetResult(initialPrompt, initialTokens, initialTokens, maxPromptTokens, 0)
        }

        val mandatoryPrompt = build(instructions, pendingEvents, emptyList(), mandatoryChars)
        val mandatoryTokens = countTokens(mandatoryPrompt)
        if (mandatoryTokens > maxPromptTokens) {
            return TokenBudgetResult(
                mandatoryPrompt,
                mandatoryTokens,
                initialTokens,
                maxPromptTokens,
                initialPrompt.length - mandatoryPrompt.length
            )
        }

        var low = mandatoryChars
        var high = initialCharLimit
        var bestPrompt = mandatoryPrompt
        var bestTokens = mandatoryTokens
        while (low <= high) {
            val middle = low + (high - low) / 2
            val candidate = build(instructions, pendingEvents, optionalSections, middle)
            val candidateTokens = countTokens(candidate)
            if (candidateTokens <= maxPromptTokens) {
                bestPrompt = candidate
                bestTokens = candidateTokens
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return TokenBudgetResult(
            prompt = bestPrompt,
            promptTokens = bestTokens,
            initialPromptTokens = initialTokens,
            maximumPromptTokens = maxPromptTokens,
            removedOptionalCharacters = initialPrompt.length - bestPrompt.length
        )
    }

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
