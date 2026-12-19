package com.hybridai.storyengine.data

/**
 * Builds a bounded lookup query for scene-scoped memory retrieval.
 *
 * Only player-authored input may steer retrieval. The immediately preceding
 * Narrator reply remains available in chat history, but must not select canon:
 * otherwise a hallucinated or irrelevant detail can reinforce itself through
 * memory retrieval on the next turn.
 */
object SceneMemoryContextBuilder {
    fun build(
        currentPlayerAction: String,
        maxChars: Int = DEFAULT_MAX_CHARS
    ): String {
        require(maxChars > 0) { "maxChars must be positive" }
        return currentPlayerAction.trim().take(maxChars)
    }

    const val DEFAULT_MAX_CHARS = 5000
}
