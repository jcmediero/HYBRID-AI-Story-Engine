package com.hybridai.storyengine

import java.text.Normalizer
import java.util.Locale
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.StoryCharacterCatalog
import com.hybridai.storyengine.data.Story

internal object NarratorHistorySanitizer {

    /**
     * Repeated assistant sentences may be collapsed only inside the same narrative
     * voice. NPC dialogue must never be deduplicated against another character.
     */
    fun assistantSentenceDeduplicationKey(
        segmentKind: String,
        speakerId: String,
        speakerName: String,
        normalizedSentence: String,
        sentenceText: String = "",
        characters: List<StoryCharacter> = emptyList()
    ): String {
        val kind = ChatSegmentKind.fromKey(segmentKind)
        val legacySpeakerId = if (
            kind == ChatSegmentKind.NARRATION && speakerId.isBlank() && speakerName.isBlank()
        ) resolveLegacyAttributedSpeakerId(sentenceText, characters) else null
        val speaker = when (kind) {
            ChatSegmentKind.CHARACTER_DIALOGUE ->
                "character:${speakerId.ifBlank { normalizeSpeakerName(speakerName) }}"
            ChatSegmentKind.NARRATOR_CHARACTER ->
                "narrator-character:${speakerId.ifBlank { normalizeSpeakerName(speakerName) }}"
            ChatSegmentKind.NARRATOR_ASIDE ->
                "narrator-aside:${speakerId.ifBlank { normalizeSpeakerName(speakerName) }}"
            ChatSegmentKind.NARRATION ->
                legacySpeakerId?.let { "character:$it" } ?: "narration"
            else -> "narration"
        }
        return "$speaker|${normalizedSentence}"
    }


    /**
     * Legacy history may contain explicit prose labels ("Murray dijo:") saved
     * before speaker metadata existed. Re-encode only catalog-resolved dialogue
     * as the same protocol used by newly parsed turns before sending it back.
     */
    fun normalizeLegacySpeakerAttributionForPrompt(text: String, story: Story): String {
        if (text.isBlank() || story.characters.isEmpty()) return text
        val segments = splitNarrativeSegments(text, story)
        if (segments.none { it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key }) return text
        return segments.joinToString("\n") { segment ->
            if (segment.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key && segment.speakerName.isNotBlank()) {
                "[[D:${segment.speakerName}]]${segment.text}[[/D]]"
            } else {
                segment.text
            }
        }
    }

    private fun resolveLegacyAttributedSpeakerId(
        sentence: String,
        characters: List<StoryCharacter>
    ): String? {
        if (sentence.isBlank() || characters.isEmpty()) return null
        val aliases = characters.flatMap { character ->
            (listOf(character.name) + character.aliases).map { alias -> alias to character.id }
        }.sortedByDescending { it.first.length }
        if (aliases.isEmpty()) return null
        val alternatives = aliases.joinToString("|") { Regex.escape(it.first) }
        val prefix = Regex(
            """(?iu)^\s*($alternatives)\s+(?:dijo|respondio|respondió|contesto|contestó|pregunto|preguntó|añadio|añadió|exclamo|exclamó|murmuro|murmuró|grito|gritó|said|replied|asked)\s*:"""
        ).find(sentence) ?: return null
        val name = prefix.groupValues[1]
        return aliases.firstOrNull {
            StoryCharacterCatalog.normalizeName(it.first) == StoryCharacterCatalog.normalizeName(name)
        }?.second
    }

    private fun normalizeSpeakerName(value: String): String =
        Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(DIACRITICS_PATTERN, "")
            .replace(Regex("""\s+"""), " ")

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
            .replace(Regex("""(?iu)(?:^|\s)[\p{L}][\p{L} .'-]{0,48}\s+(?:dijo|respondió|respondio|contestó|contesto|preguntó|pregunto|añadió|anadio|exclamó|exclamo|murmuró|murmuro|gritó|grito|said|replied|asked)\s*:"""), " ")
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
