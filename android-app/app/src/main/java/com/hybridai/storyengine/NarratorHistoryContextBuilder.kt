package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage

/**
 * Selects a bounded, role-preserving recent history for the Narrator.
 *
 * The archive remains complete. This projection keeps more conversational turns
 * than the former eight-message/1,400-character window while trimming only the
 * oldest retained content and preserving both the beginning and the end of clipped messages.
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
                val excerpt = preserveEdges(content, remaining)
                remaining -= excerpt.length
                role to excerpt
            }
        }
        return selected.asReversed()
    }

    private fun preserveEdges(content: String, maxChars: Int): String {
        if (content.length <= maxChars) return content
        val marker = "\n[… ]\n".replace(" ", "")
        if (maxChars <= marker.length) return content.takeLast(maxChars)
        val retainedChars = maxChars - marker.length
        val headChars = (retainedChars + 1) / 2
        val tailChars = retainedChars - headChars
        return content.take(headChars) + marker + content.takeLast(tailChars)
    }
    /**
     * A regeneration replaces the complete assistant response group after the
     * latest player message. Keeping any of those segments would append a second
     * answer to the same player turn and could replay stale dialogue as context.
     */
    fun historyBeforeLatestPlayerTurnReplay(messages: List<ChatMessage>): List<ChatMessage> {
        val latestPlayerIndex = messages.indexOfLast { it.role == "user" }
        return if (latestPlayerIndex < 0) messages else messages.take(latestPlayerIndex + 1)
    }

}
