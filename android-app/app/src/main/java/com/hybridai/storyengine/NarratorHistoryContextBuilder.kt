package com.hybridai.storyengine

/**
 * Selects a bounded, role-preserving recent history for the Narrator.
 *
 * The archive remains complete. This projection keeps more conversational turns
 * than the former eight-message/1,400-character window while trimming only the
 * oldest retained content and preserving the beginning of each message.
 */
internal object NarratorHistoryContextBuilder {
    const val DEFAULT_MAX_MESSAGES = 12
    const val DEFAULT_MAX_CHARS = 2200

    fun select(
        messages: List<Pair<String, String>>,
        maxMessages: Int = DEFAULT_MAX_MESSAGES,
        maxChars: Int = DEFAULT_MAX_CHARS
    ): List<Pair<String, String>> {
        require(maxMessages > 0) { "maxMessages must be positive" }
        require(maxChars > 0) { "maxChars must be positive" }
        val recent = messages.takeLast(maxMessages)
        var remaining = maxChars
        val selected = recent.asReversed().mapNotNull { (role, content) ->
            if (remaining <= 0 || content.isBlank()) {
                null
            } else {
                val excerpt = content.take(remaining)
                remaining -= excerpt.length
                role to excerpt
            }
        }
        return selected.asReversed()
    }
}
