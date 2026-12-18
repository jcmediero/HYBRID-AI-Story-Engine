package com.hybridai.storyengine

/**
 * Keeps turn-specific context at the end of the structured conversation.
 *
 * The system prompt can therefore remain stable between turns, allowing the
 * native engine to reuse a longer exact KV prefix when prior messages match.
 */
internal data class NarratorTurnDirectiveSections(
    val contextual: String,
    val priority: String
)

/**
 * Splits dynamic turn controls by execution priority without changing their text.
 * Direct-speaker, order, privacy and scene-presence constraints are placed after
 * the player's action so they are the final instructions before generation.
 */
internal fun splitNarratorTurnDirective(value: String): NarratorTurnDirectiveSections {
    val priorityPrefixes = listOf(
        "FIDELIDAD A LAS ÓRDENES:",
        "INTERLOCUTORES DIRECTOS:",
        "FORMATO DE RESPUESTA OBLIGATORIO:",
        "INTERACCIÓN PRIVADA:",
        "FUERA DE ESCENA SEGÚN EL ESTADO CANÓNICO:",
        "CONVOCATORIA PENDIENTE DEL JUGADOR:",
        "PRESENCIA CONFIRMADA EN EL ESTADO CANÓNICO:",
        "ÚNICOS PERSONAJES DEL REPARTO PRESENTES EN ESTA ESCENA:"
    )
    val contextual = mutableListOf<String>()
    val priority = mutableListOf<String>()
    value.lineSequence().map(String::trim).filter(String::isNotBlank).forEach { line ->
        if (priorityPrefixes.any(line::startsWith)) priority += line else contextual += line
    }
    return NarratorTurnDirectiveSections(
        contextual = contextual.joinToString("\n"),
        priority = priority.joinToString("\n")
    )
}

internal fun buildNarratorTurnMessage(
    continuity: String,
    selectedMemoryBlocks: String,
    identities: String,
    personality: String,
    playerInstructions: List<String>,
    turnDirective: String,
    playerAction: String
): String = buildString {
    val directiveSections = splitNarratorTurnDirective(turnDirective)
    val hasReferenceContext = listOf(
        continuity,
        selectedMemoryBlocks,
        identities,
        personality
    ).any { it.isNotBlank() } || playerInstructions.any { it.isNotBlank() }

    if (hasReferenceContext) {
        appendLine("CONTEXTO DE REFERENCIA PARA ESTA ESCENA (no es diálogo ni una acción nueva):")
        if (continuity.isNotBlank()) {
            appendLine("CONTINUIDAD CANÓNICA:")
            appendLine(continuity.trim())
        }
        if (selectedMemoryBlocks.isNotBlank()) {
            appendLine("MEMORIA SEGMENTADA RECUPERADA:")
            appendLine(selectedMemoryBlocks.trim())
        }
        if (identities.isNotBlank()) {
            appendLine("IDENTIDADES:")
            appendLine(identities.trim())
        }
        if (personality.isNotBlank()) {
            appendLine("PERSONALIDAD:")
            appendLine(personality.trim())
        }
        val instructions = playerInstructions.filter { it.isNotBlank() }
        if (instructions.isNotEmpty()) {
            appendLine("INSTRUCCIONES META DEL JUGADOR (no son diálogo):")
            instructions.forEach { appendLine(it) }
        }
    }

    if (directiveSections.contextual.isNotBlank()) {
        appendLine(directiveSections.contextual)
    }
    if (playerAction.isNotBlank()) {
        appendLine("ACCIÓN DEL JUGADOR (responde a esta intervención sin inventar acciones adicionales del protagonista):")
        appendLine(playerAction.trim())
    }
    if (directiveSections.priority.isNotBlank()) {
        appendLine("DIRECTIVAS PRIORITARIAS DE EJECUCIÓN (aplican a la acción inmediatamente anterior):")
        append(directiveSections.priority)
    } else if (playerAction.isBlank() && directiveSections.contextual.isBlank()) {
        append("Continúa desde el último acontecimiento, sin resumir lo anterior.")
    }
}.trim()

/**
 * Bounds very long player actions without discarding the end, where a direct
 * request or order is often placed. The full raw turn remains available to
 * deterministic matching and memory retrieval.
 */
internal fun excerptPlayerActionForPrompt(
    text: String,
    maxChars: Int = 1800
): String {
    require(maxChars > 0) { "maxChars must be positive" }
    if (text.length <= maxChars) return text
    val marker = "\n[...fragmento intermedio omitido...]\n"
    if (maxChars <= marker.length) return text.takeLast(maxChars)
    val retained = maxChars - marker.length
    val headChars = (retained + 1) / 2
    val tailChars = retained - headChars
    return text.take(headChars) + marker + text.takeLast(tailChars)
}

/** True when an existing player message is being replayed for regeneration. */
internal fun isExistingPlayerTurnReplay(
    addUserMessage: Boolean,
    isOpening: Boolean,
    isContinuation: Boolean,
    promptText: String
): Boolean = !addUserMessage && !isOpening && !isContinuation && promptText.isNotBlank()
