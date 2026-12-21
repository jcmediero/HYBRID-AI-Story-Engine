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

        // Story style, premise, biographies and plot outline are useful references,
        // but lower priority than canonical continuity, privacy rules and current intent.
        while (promptTokens > maxPromptTokens && compactParts.personality.isNotBlank()) {
            val reduced = reducePrefix(compactParts.personality)
            if (reduced == compactParts.personality) break
            compactParts = compactParts.copy(personality = reduced)
            trimmedSections.addIfAbsent("configuración narrativa")
            promptTokens = count()
        }

        // Compact canonical continuity, structured memory and identity projections
        // before removing older dialogue. Current action, turn controls, privacy
        // boundaries and explicit player instructions remain immutable.
        while (promptTokens > maxPromptTokens && compactParts.continuity.isNotBlank()) {
            val reduced = reduceContinuitySection(compactParts.continuity)
            if (reduced == compactParts.continuity) break
            compactParts = compactParts.copy(continuity = reduced)
            trimmedSections.addIfAbsent("continuidad")
            promptTokens = count()
        }

        // Memory and identity blocks are ordered by relevance/recipient priority.
        // Preserve the knowledge-boundary rules and the beginning of each projection.
        while (promptTokens > maxPromptTokens && compactParts.selectedMemoryBlocks.isNotBlank()) {
            val reducedMemory = reduceMemorySection(compactParts.selectedMemoryBlocks)
            if (reducedMemory == compactParts.selectedMemoryBlocks) break
            compactParts = compactParts.copy(selectedMemoryBlocks = reducedMemory)
            trimmedSections.addIfAbsent("memoria segmentada")
            promptTokens = count()
        }

        while (promptTokens > maxPromptTokens && compactParts.identities.isNotBlank()) {
            val reduced = reduceIdentitySection(compactParts.identities)
            if (reduced == compactParts.identities) break
            compactParts = compactParts.copy(identities = reduced)
            trimmedSections.addIfAbsent("identidades")
            promptTokens = count()
        }


        // Only after lower-priority context has been compacted, discard complete
        // oldest turns. The newest four messages remain a hard conversational floor.
        while (promptTokens > maxPromptTokens &&
            compactHistory.size > MIN_RETAINED_HISTORY_MESSAGES
        ) {
            val unitSize = oldestHistoryUnitSize(compactHistory)
            if (compactHistory.size - unitSize < MIN_RETAINED_HISTORY_MESSAGES) break
            val removed = removeOldestHistoryUnit(compactHistory)
            if (removed.isEmpty()) break
            removed.forEach { removedHistoryCharacters += it.second.length }
            promptTokens = count()
        }

        // If optional sections are exhausted, shorten only the oldest retained
        // message. Keep all four message roles and a useful excerpt from each.
        while (promptTokens > maxPromptTokens && compactHistory.isNotEmpty()) {
            val oldestReducibleIndex = compactHistory.indexOfFirst {
                it.second.length > MIN_RETAINED_HISTORY_CHARS
            }
            if (oldestReducibleIndex < 0) break
            val oldest = compactHistory[oldestReducibleIndex]
            val reduced = reduceHistoryExcerpt(oldest.second)
            if (reduced == oldest.second) break
            removedHistoryCharacters += oldest.second.length - reduced.length
            compactHistory[oldestReducibleIndex] = oldest.first to reduced
            trimmedSections.addIfAbsent("historial reciente")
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

    /**
     * A single player turn can produce several assistant segments (for example,
     * separate Murray and Belfish bubbles). Remove the entire oldest turn group,
     * never just its first NPC reply.
     */
    private fun oldestHistoryUnitSize(history: List<Pair<String, String>>): Int {
        if (history.isEmpty()) return 0
        val firstRole = history.first().first
        if (firstRole != "user" && firstRole != "assistant") return 1
        var count = 1
        while (count < history.size && history[count].first == "assistant") {
            count++
        }
        return count
    }

    private fun removeOldestHistoryUnit(
        history: MutableList<Pair<String, String>>
    ): List<Pair<String, String>> {
        val removeCount = oldestHistoryUnitSize(history)
        if (removeCount <= 0) return emptyList()
        return buildList {
            repeat(minOf(removeCount, history.size)) {
                add(history.removeAt(0))
            }
        }
    }

    private fun reduceHistoryExcerpt(value: String): String {
        if (value.length <= MIN_RETAINED_HISTORY_CHARS) return value
        val targetLength = when {
            value.length > 600 -> (value.length * 3) / 4
            value.length > 300 -> value.length / 2
            value.length > MIN_RETAINED_HISTORY_CHARS + 80 ->
                (value.length - 80).coerceAtLeast(MIN_RETAINED_HISTORY_CHARS)
            else -> MIN_RETAINED_HISTORY_CHARS
        }
        return preserveHistoryEdges(value, targetLength.coerceAtLeast(MIN_RETAINED_HISTORY_CHARS))
    }

    private fun preserveHistoryEdges(value: String, targetLength: Int): String {
        if (value.length <= targetLength) return value
        val marker = "\n[… ]\n".replace(" ", "")
        if (targetLength <= marker.length) return value.takeLast(targetLength)
        val retainedChars = targetLength - marker.length
        val headChars = (retainedChars + 1) / 2
        val tailChars = retainedChars - headChars
        return value.take(headChars) + marker + value.takeLast(tailChars)
    }

    /**
     * Identity records are atomic: remove the lowest-priority NPC block first.
     * If only one remains, remove complete trailing facts rather than slicing a
     * biography, personality directive, or speaker label in the middle.
     */
    private fun reduceIdentitySection(value: String): String {
        val starts = Regex("(?m)^PERSONAJE · ").findAll(value).map { it.range.first }.toList()
        if (starts.isEmpty()) return reducePrefix(value)
        val header = value.substring(0, starts.first()).trimEnd()
        val blocks = starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1) ?: value.length
            value.substring(start, end).trim()
        }
        if (blocks.size > 1) {
            return listOf(header, blocks.dropLast(1).joinToString("\n\n"))
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
        }
        val lines = blocks.single().lines().toMutableList()
        if (lines.size <= 1) return header
        lines.removeAt(lines.lastIndex)
        return listOf(header, lines.joinToString("\n"))
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
    }

    /**
     * Canonical continuity is structured as facts/labels followed by descriptive
     * material. Keep the first non-empty line intact (it carries the canonical
     * key/value anchor) and compact only the descriptive tail. If there is no
     * separate tail, fail closed instead of deleting the canonical fact.
     */
    private fun reduceContinuitySection(value: String): String {
        val firstLineEnd = value.indexOf('\n')
        if (firstLineEnd < 0) return value
        val canonicalAnchor = value.substring(0, firstLineEnd)
        val descriptiveTail = value.substring(firstLineEnd + 1).trim()
        if (descriptiveTail.isBlank()) return value
        val reducedTail = reducePrefix(descriptiveTail)
        if (reducedTail == descriptiveTail) return value
        return if (reducedTail.isBlank()) canonicalAnchor else "$canonicalAnchor\n$reducedTail"
    }

    private fun reduceMemorySection(value: String): String {
        val rulesMarker = "REGLAS DE CERTEZA Y CONOCIMIENTO:"
        val rulesIndex = value.indexOf(rulesMarker)
        val memoryContent = if (rulesIndex >= 0) value.substring(0, rulesIndex).trimEnd() else value
        val knowledgeRules = if (rulesIndex >= 0) value.substring(rulesIndex).trim() else ""

        // Structured world-state records are the canonical continuity layer.
        // Keep their complete evidence/state envelope intact while reducing lower-
        // priority descriptive memory around them.
        val headers = Regex("""(?m)^\[([A-Z_]+) · """).findAll(memoryContent).toList()
        val protectedBlocks = mutableListOf<String>()
        val optionalContent = StringBuilder()
        var cursor = 0
        headers.forEachIndexed { index, header ->
            val end = headers.getOrNull(index + 1)?.range?.first ?: memoryContent.length
            val block = memoryContent.substring(header.range.first, end).trim()
            val category = header.groupValues[1]
            val protected = when (category) {
                "LOCATION" -> block.contains("Estado del desplazamiento:") ||
                    block.contains("Estado temporal:")
                "EVENT", "CHRONOLOGY" -> block.contains("Orden temporal:")
                else -> false
            }
            if (protected) {
                optionalContent.append(memoryContent.substring(cursor, header.range.first))
                protectedBlocks += block
                cursor = end
            }
        }
        optionalContent.append(memoryContent.substring(cursor))

        val reducedOptionalContent = reducePrefix(optionalContent.toString().trim())
        return listOf(
            reducedOptionalContent,
            protectedBlocks.joinToString("\n\n"),
            knowledgeRules
        ).filter { it.isNotBlank() }.joinToString("\n\n")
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
    private const val MIN_RETAINED_HISTORY_CHARS = 72
}
