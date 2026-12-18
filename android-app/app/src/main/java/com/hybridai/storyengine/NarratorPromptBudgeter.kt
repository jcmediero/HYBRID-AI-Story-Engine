package com.hybridai.storyengine

/** Prompt sections with explicit priority boundaries for safe, token-aware compaction. */
internal data class NarratorPromptParts(
    val continuity: String,
    val selectedMemoryBlocks: String,
    val identities: String,
    val personality: String = "",
    val playerInstructions: List<String> = emptyList(),
    val turnDirective: String,
    val playerAction: String
) {
    fun buildMessage(): String = buildNarratorTurnMessage(
        continuity = continuity,
        selectedMemoryBlocks = selectedMemoryBlocks,
        identities = identities,
        personality = personality,
        playerInstructions = playerInstructions,
        turnDirective = turnDirective,
        playerAction = playerAction
    )
}

internal data class NarratorPromptBudgetResult(
    val history: List<Pair<String, String>>,
    val parts: NarratorPromptParts,
    val promptTokens: Int,
    val maximumPromptTokens: Int,
    val initialPromptTokens: Int,
    val removedHistoryMessages: Int,
    val removedHistoryCharacters: Int,
    val trimmedSections: List<String>
) {
    val fits: Boolean get() = promptTokens in 1..maximumPromptTokens
}

/**
 * Compacts only optional context and old history. The current player action,
 * direct turn-control rules, and explicit player instructions are never cut.
 *
 * countTokens must use the active model's actual chat template and tokenizer.
 */
internal object NarratorPromptBudgeter {
    const val PREFERRED_MAX_PROMPT_TOKENS = 3400
    const val CONTEXT_SAFETY_MARGIN = 64

    suspend fun fit(
        systemPrompt: String,
        history: List<Pair<String, String>>,
        parts: NarratorPromptParts,
        maxPromptTokens: Int,
        countTokens: suspend (String, List<Pair<String, String>>) -> Int
    ): NarratorPromptBudgetResult {
        require(maxPromptTokens > 0) { "maxPromptTokens must be positive" }

        var compactHistory = history.toMutableList()
        var compactParts = parts
        var removedHistoryCharacters = 0
        val trimmedSections = mutableListOf<String>()

        suspend fun count(): Int {
            val messages = compactHistory + ("user" to compactParts.buildMessage())
            return countTokens(systemPrompt, messages)
        }

        var promptTokens = count()
        val initialPromptTokens = promptTokens

        // First remove only the oldest messages, retaining at least four recent
        // messages while optional continuity can still be compacted.
        while (promptTokens > maxPromptTokens && compactHistory.size > MIN_RETAINED_HISTORY_MESSAGES) {
            val removed = compactHistory.removeAt(0)
            removedHistoryCharacters += removed.second.length
            promptTokens = count()
        }

        // Generic continuity is the first context section sacrificed.
        while (promptTokens > maxPromptTokens && compactParts.continuity.isNotBlank()) {
            compactParts = compactParts.copy(continuity = reducePrefix(compactParts.continuity))
            trimmedSections.addIfAbsent("continuidad")
            promptTokens = count()
        }

        // If still over budget, discard remaining old history from oldest to newest.
        while (promptTokens > maxPromptTokens && compactHistory.isNotEmpty()) {
            val removed = compactHistory.removeAt(0)
            removedHistoryCharacters += removed.second.length
            promptTokens = count()
        }

        // Memory and identity blocks are already ordered with the most relevant
        // NPC-specific material first. Prefix compaction preserves that priority.
        while (promptTokens > maxPromptTokens && compactParts.selectedMemoryBlocks.isNotBlank()) {
            val reducedMemory = reduceMemorySection(compactParts.selectedMemoryBlocks)
            if (reducedMemory == compactParts.selectedMemoryBlocks) break
            compactParts = compactParts.copy(selectedMemoryBlocks = reducedMemory)
            trimmedSections.addIfAbsent("memoria segmentada")
            promptTokens = count()
        }

        while (promptTokens > maxPromptTokens && compactParts.identities.isNotBlank()) {
            compactParts = compactParts.copy(identities = reducePrefix(compactParts.identities))
            trimmedSections.addIfAbsent("identidades")
            promptTokens = count()
        }

        return NarratorPromptBudgetResult(
            history = compactHistory,
            parts = compactParts,
            promptTokens = promptTokens,
            maximumPromptTokens = maxPromptTokens,
            initialPromptTokens = initialPromptTokens,
            removedHistoryMessages = history.size - compactHistory.size,
            removedHistoryCharacters = removedHistoryCharacters,
            trimmedSections = trimmedSections
        )
    }

    private fun reduceMemorySection(value: String): String {
        val rulesMarker = "REGLAS DE CERTEZA Y CONOCIMIENTO:"
        val rulesIndex = value.indexOf(rulesMarker)
        if (rulesIndex < 0) return reducePrefix(value)
        val memoryContent = value.substring(0, rulesIndex).trimEnd()
        val knowledgeRules = value.substring(rulesIndex).trim()
        val reducedContent = reducePrefix(memoryContent)
        return listOf(reducedContent, knowledgeRules).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    private fun reducePrefix(value: String): String {
        if (value.isBlank()) return ""
        val suffix = "\n[...contexto opcional reducido...]"
        val targetLength = when {
            value.length > 640 -> (value.length * 3) / 4
            value.length > 240 -> value.length / 2
            value.length > suffix.length + 80 -> value.length - 80
            else -> 0
        }
        if (targetLength <= 0) return ""
        val retained = (targetLength - suffix.length).coerceAtLeast(1)
        return value.take(retained) + suffix
    }

    private fun MutableList<String>.addIfAbsent(value: String) {
        if (value !in this) add(value)
    }

    private const val MIN_RETAINED_HISTORY_MESSAGES = 4
}
