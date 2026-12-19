package com.hybridai.storyengine

import java.text.Normalizer
import java.util.Locale
import com.hybridai.storyengine.data.ChatSegmentKind

internal object NarratorHistorySanitizer {

    /**
     * Repeated assistant sentences may be collapsed only inside the same narrative
     * voice. NPC dialogue must never be deduplicated against another character.
     */
    fun assistantSentenceDeduplicationKey(
        segmentKind: String,
        speakerId: String,
        speakerName: String,
        normalizedSentence: String
    ): String {
        val speaker = when (ChatSegmentKind.fromKey(segmentKind)) {
            ChatSegmentKind.CHARACTER_DIALOGUE ->
                "character:${speakerId.ifBlank { normalizeSpeakerName(speakerName) }}"
            ChatSegmentKind.NARRATOR_CHARACTER ->
                "narrator-character:${speakerId.ifBlank { normalizeSpeakerName(speakerName) }}"
            ChatSegmentKind.NARRATOR_ASIDE ->
                "narrator-aside:${speakerId.ifBlank { normalizeSpeakerName(speakerName) }}"
            else -> "narration"
        }
        return "$speaker|${normalizedSentence}"
    }

    private fun normalizeSpeakerName(value: String): String =
        Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(DIACRITICS_PATTERN, "")
            .replace(Regex("""\\s+"""), " ")

    fun removeEmptyAssistantRepliesAndAdjacentDuplicatePlayerTurns(messages: List<Pair<String, String>>): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        var emptyAssistantBetweenDuplicateUsers = false
        messages.forEach { message ->
            val (role, content) = message
            if (role == "assistant" && isEmptyAssistantReply(content)) {
                if (result.lastOrNull()?.first == "user") {
                    emptyAssistantBetweenDuplicateUsers = true
                }
                return@forEach
            }
            val previous = result.lastOrNull()
            if (
                role == "user" &&
                previous?.first == "user" &&
                emptyAssistantBetweenDuplicateUsers &&
                normalizePlayerText(content) == normalizePlayerText(previous.second)
            ) {
                result[result.lastIndex] = message
            } else {
                result += message
            }
            emptyAssistantBetweenDuplicateUsers = false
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
            .replace(Regex("""[\p{Punct}¿¡]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}
