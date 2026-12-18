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

        // Remove complete oldest user/assistant turns while retaining at
        // least four recent messages. Never leave a dangling half-turn by choice.
        while (promptTokens > maxPromptTokens &&
            compactHistory.size >= MIN_RETAINED_HISTORY_MESSAGES + 2
        ) {
            removeOldestHistoryUnit(compactHistory).forEach { removed ->
                removedHistoryCharacters += removed.second.length
            }
            promptTokens = count()
        }

        // Generic continuity is the first context section sacrificed.
        while (promptTokens > maxPromptTokens && compactParts.continuity.isNotBlank()) {
            compactParts = compactParts.copy(continuity = reducePrefix(compactParts.continuity))
            trimmedSections.addIfAbsent("continuidad")
            promptTokens = count()
        }

        // If still over budget, remove older turns in the same role-safe units.
        while (promptTokens > maxPromptTokens && compactHistory.isNotEmpty()) {
            removeOldestHistoryUnit(compactHistory).forEach { removed ->
                removedHistoryCharacters += removed.second.length
            }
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

    private fun removeOldestHistoryUnit(
        history: MutableList<Pair<String, String>>
    ): List<Pair<String, String>> {
        if (history.isEmpty()) return emptyList()
        val firstRole = history[0].first
        val secondRole = history.getOrNull(1)?.first
        val removeCount = when {
            firstRole == "user" && secondRole == "assistant" -> 2
            firstRole == "assistant" && secondRole == "user" -> 1
            else -> 1
        }
        return buildList {
            repeat(minOf(removeCount, history.size)) {
                add(history.removeAt(0))
            }
        }
    }

    private fun reduceMemorySection(value: String): String {
        val rulesMarker = "REGLAS DE CERTEZA Y CONOCIMIENTO:"
        val rulesIndex = value.indexOf(rulesMarker)
        val memoryContent = if (rulesIndex >= 0) value.substring(0, rulesIndex).trimEnd() else value
        val knowledgeRules = if (rulesIndex >= 0) value.substring(rulesIndex).trim() else ""
        val locationMarker = "Estado temporal: último dato de ubicación registrado."
        val locationMarkerIndex = memoryContent.indexOf(locationMarker)
        if (locationMarkerIndex >= 0) {
            val locationStart = memoryContent.lastIndexOf("[LOCATION ·", locationMarkerIndex)
            if (locationStart >= 0) {
                val nextBlockStart = memoryContent.indexOf("\n[", locationMarkerIndex)
                val locationEnd = if (nextBlockStart >= 0) nextBlockStart else memoryContent.length
                val prefix = memoryContent.substring(0, locationStart).trimEnd()
                val latestLocationBlock = memoryContent.substring(locationStart, locationEnd).trim()
                val trailingContent = memoryContent.substring(locationEnd).trim()
                val reducedPrefix = reducePrefix(prefix)
                val reducedTrailingContent = reducePrefix(trailingContent)
                return listOf(reducedPrefix, latestLocationBlock, reducedTrailingContent, knowledgeRules)
                    .filter { it.isNotBlank() }
                    .joinToString("\n\n")
            }
        }
        val reducedContent = reducePrefix(memoryContent)
        return listOf(reducedContent, knowledgeRules)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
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
