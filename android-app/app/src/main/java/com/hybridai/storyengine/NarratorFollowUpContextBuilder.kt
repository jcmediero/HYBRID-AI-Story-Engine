package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.Story
import java.text.Normalizer
import java.util.Locale

internal object NarratorFollowUpContextBuilder {
    fun previousTurnNpcReplies(
        messages: List<ChatMessage>,
        currentPlayerAction: String = "",
        story: Story? = null
    ): List<Pair<String, String>> {
        fun repliesBetween(startExclusive: Int, endExclusive: Int): List<Pair<String, String>> =
            messages.subList(startExclusive + 1, endExclusive).flatMap { message ->
                if (
                    message.role != "assistant" ||
                    message.text.isBlank() ||
                    NarratorHistorySanitizer.isEmptyAssistantReply(message.text)
                ) {
                    emptyList()
                } else if (
                    message.segmentKind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                    message.speakerName.isNotBlank()
                ) {
                    listOf(message.speakerName to message.text)
                } else if (
                    story != null &&
                    message.segmentKind == ChatSegmentKind.NARRATION.key &&
                    message.speakerName.isBlank()
                ) {
                    splitNarrativeSegments(message.text, story)
                        .filter { it.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key && it.speakerName.isNotBlank() }
                        .map { it.speakerName to it.text }
                } else {
                    emptyList()
                }
            }

        var userIndex = messages.indexOfLast { it.role == "user" }
        if (userIndex < 0) return emptyList()
        var endExclusive = messages.size

        while (userIndex >= 0) {
            val replies = repliesBetween(userIndex, endExclusive)
            if (replies.isNotEmpty()) return replies

            // A repeated player question after an empty Narrator bubble is a retry,
            // not a new conversational subject. Walk back only across that exact
            // failed retry boundary to recover the NPC statement being clarified.
            val previousPlayerAction = messages[userIndex].text
            if (
                currentPlayerAction.isBlank() ||
                normalizePlayerAction(previousPlayerAction) != normalizePlayerAction(currentPlayerAction)
            ) return emptyList()

            val failedAttempt = messages.subList(userIndex + 1, endExclusive)
            if (
                failedAttempt.isEmpty() ||
                failedAttempt.any { message ->
                    message.role != "assistant" ||
                        !NarratorHistorySanitizer.isEmptyAssistantReply(message.text)
                }
            ) return emptyList()

            endExclusive = userIndex
            userIndex = messages.subList(0, endExclusive).indexOfLast { it.role == "user" }
        }
        return emptyList()
    }

    private fun normalizePlayerAction(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(DIACRITICS_PATTERN, "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""\([^()]*\)"""), " ")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private val FOLLOW_UP_PATTERN = Regex(
        """(?iu)\b(?:que\s+(?:insinuas|quisiste\s+insinuar|querias\s+decir|quereis\s+decir|quieres\s+decir|has\s+querido\s+decir)|a\s+que\s+te\s+refieres|que\s+significa\s+eso|explica\s+eso|por\s+que\s+(?:dices|has\s+dicho))\b"""
    )

    fun build(
        currentPlayerAction: String,
        previousTurnNpcReplies: List<Pair<String, String>>,
        characters: List<StoryCharacter>,
        activeCharacterNames: List<String>,
        directlyAddressedCharacterNames: List<String>,
        maxCharsPerReply: Int = 240,
        maxTotalQuotedChars: Int = 480
    ): String {
        require(maxCharsPerReply > 0) { "maxCharsPerReply must be positive" }
        require(maxTotalQuotedChars > 0) { "maxTotalQuotedChars must be positive" }
        val normalizedAction = normalize(currentPlayerAction)
        if (!FOLLOW_UP_PATTERN.containsMatchIn(normalizedAction)) return ""

        val activeNames = activeCharacterNames.map(::normalize).toSet()
        val addressedNames = directlyAddressedCharacterNames.map(::normalize).toSet()
        var remainingQuotedChars = maxTotalQuotedChars
        val anchors = characters.filter { character ->
            normalize(character.name) in activeNames && normalize(character.name) in addressedNames
        }.distinctBy { it.id }.mapNotNull { character ->
            if (remainingQuotedChars <= 0) return@mapNotNull null
            val speakerNames = (listOf(character.name) + character.aliases).map { it.trim() }
            val reply = previousTurnNpcReplies.lastOrNull { (speaker, text) ->
                speakerNames.any { normalize(it) == normalize(speaker) } && text.isNotBlank()
            } ?: return@mapNotNull null
            val excerpt = reply.second.trim().take(minOf(maxCharsPerReply, remainingQuotedChars))
            remainingQuotedChars -= excerpt.length
            character.name to excerpt
        }
        if (anchors.isEmpty()) return ""

        return buildString {
            append("SEGUIMIENTO: responde a la pregunta sobre la intervención inmediatamente anterior de cada interlocutor. ")
            append("No atribuyas a uno la frase de otro ni inventes antecedentes.")
            anchors.forEach { (name, statement) ->
                append("\n$name dijo: «")
                append(statement)
                append("»")
            }
            append("\nResponde directamente a la pregunta, mantén la voz y el conocimiento de cada personaje y no cambies de tema.")
        }
    }

    private val DIACRITICS_PATTERN = Regex("\\p{Mn}+")

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(DIACRITICS_PATTERN, "")
            .trim()
}
