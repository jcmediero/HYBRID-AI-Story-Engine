package com.hybridai.storyengine

/**
 * Keeps unusable empty assistant shells and accidental repeated player retries
 * out of the model context without mutating the persisted conversation.
 */
internal object NarratorHistorySanitizer {
    fun removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(
        messages: List<Pair<String, String>>
    ): List<Pair<String, String>> {
        val withoutEmptyReplies = messages.filterNot { (role, content) ->
            role == "assistant" && isEmptyAssistantShell(content)
        }
        val result = mutableListOf<Pair<String, String>>()
        withoutEmptyReplies.forEach { message ->
            val previous = result.lastOrNull()
            if (message.first == "user" && previous?.first == "user" &&
                normalizePlayerText(message.second) == normalizePlayerText(previous.second)
            ) {
                // Keep the latest copy: it is the one closest to the current turn.
                result[result.lastIndex] = message
            } else {
                result += message
            }
        }
        return result
    }

    private fun isEmptyAssistantShell(value: String): Boolean {
        val withoutSpeakerMarkers = value
            .replace(Regex("""\\[\\[D:[^\\]]+\\]\\]"""), "")
            .replace("[[/D]]", "")
            .replace(Regex("""(?iu)(?:^|\\s)[\\p{L}][\\p{L} .'-]{0,48}\\s+dijo\\s*:"""), " ")
            .replace(Regex("""(?iu)(?:^|\\s)[\\p{L}][\\p{L} .'-]{0,48}\\s+said\\s*:"""), " ")
            .trim()
        return withoutSpeakerMarkers.isBlank()
    }

    private fun normalizePlayerText(value: String): String =
        value.lowercase()
            .replace(Regex("""[\\p{Punct}¿¡]+"""), " ")
            .replace(Regex("""\\s+"""), " ")
            .trim()
}
