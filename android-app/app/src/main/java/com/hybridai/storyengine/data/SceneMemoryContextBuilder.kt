package com.hybridai.storyengine.data

/**
 * Builds a bounded lookup query for scene-scoped memory retrieval.
 *
 * Only the player's current action and the immediately preceding Narrator
 * response are eligible. Older turns remain in the chat prompt history but
 * cannot make an absent character appear present for memory retrieval.
 */
object SceneMemoryContextBuilder {
    fun build(
        currentPlayerAction: String,
        previousNarratorReply: String,
        maxChars: Int = DEFAULT_MAX_CHARS
    ): String {
        require(maxChars > 0) { "maxChars must be positive" }
        val current = currentPlayerAction.trim()
        val previous = previousNarratorReply.trim()
        if (current.length >= maxChars) return current.takeLast(maxChars)
        val previousBudget = (maxChars - current.length - if (current.isNotEmpty() && previous.isNotEmpty()) 1 else 0)
            .coerceAtLeast(0)
        val boundedPrevious = previous.takeLast(previousBudget)
        return listOf(boundedPrevious, current)
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }

    const val DEFAULT_MAX_CHARS = 5000
}
