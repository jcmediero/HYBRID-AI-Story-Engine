package com.hybridai.storyengine

import java.text.Normalizer
import java.util.Locale

internal object NarratorHistorySanitizer {
    fun removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(messages: List<Pair<String, String>>): List<Pair<String, String>> {
        val withoutEmptyReplies = messages.filterNot { (role, content) -> role == "assistant" && isEmptyAssistantReply(content) }
        val result = mutableListOf<Pair<String, String>>()
        withoutEmptyReplies.forEach { message ->
            val previous = result.lastOrNull()
            if (message.first == "user" && previous?.first == "user" &&
                normalizePlayerText(message.second) == normalizePlayerText(previous.second)
            ) result[result.lastIndex] = message else result += message
        }
        return result
    }

    fun isEmptyAssistantReply(value: String): Boolean {
        val remaining = value
            .replace(Regex("""\[\[D:[^\]]+\]\]"""), "")
            .replace("[[/D]]", "")
            .replace(Regex("""(?iu)(?:^|\s)[\p{L}][\p{L} .'-]{0,48}\s+dijo\s*:"""), " ")
            .replace(Regex("""(?iu)(?:^|\s)[\p{L}][\p{L} .'-]{0,48}\s+said\s*:"""), " ")
            .trim()
        return remaining.isBlank()
    }

    private val DIACRITICS_PATTERN = Regex("\\p{Mn}+")
    
    private fun normalizePlayerText(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(DIACRITICS_PATTERN, "")
            .replace(Regex("""[\\p{Punct}¿¡]+"""), " ")
            .replace(Regex("""\\s+"""), " ")
            .trim()
}
