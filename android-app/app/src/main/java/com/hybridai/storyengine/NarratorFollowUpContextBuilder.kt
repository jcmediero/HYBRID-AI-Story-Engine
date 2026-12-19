package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.StoryCharacter
import java.text.Normalizer
import java.util.Locale

internal object NarratorFollowUpContextBuilder {
    fun previousTurnNpcReplies(messages: List<ChatMessage>): List<Pair<String, String>> {
        val previousTurnUserIndex = messages.indexOfLast { it.role == "user" }
        if (previousTurnUserIndex < 0) return emptyList()
        return messages.drop(previousTurnUserIndex + 1)
            .filter { message ->
                message.role == "assistant" &&
                    message.segmentKind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
                    message.speakerName.isNotBlank() &&
                    message.text.isNotBlank()
            }
            .map { it.speakerName to it.text }
    }

    private val FOLLOW_UP_PATTERN = Regex(
        """(?iu)\b(?:que\s+(?:insinuas|quisiste\s+insinuar|querias\s+decir|quereis\s+decir|quieres\s+decir|has\s+querido\s+decir)|a\s+que\s+te\s+refieres|que\s+significa\s+eso|explica\s+eso|por\s+que\s+(?:dices|has\s+dicho))\b"""
    )

    fun build(
        currentPlayerAction: String,
        previousTurnNpcReplies: List<Pair<String, String>>,
        characters: List<StoryCharacter>,
        activeCharacterNames: List<String>,
        maxCharsPerReply: Int = 240,
        maxTotalQuotedChars: Int = 480
    ): String {
        require(maxCharsPerReply > 0) { "maxCharsPerReply must be positive" }
        require(maxTotalQuotedChars > 0) { "maxTotalQuotedChars must be positive" }
        val normalizedAction = normalize(currentPlayerAction)
        if (!FOLLOW_UP_PATTERN.containsMatchIn(normalizedAction)) return ""

        val activeNames = activeCharacterNames.map(::normalize).toSet()
        var remainingQuotedChars = maxTotalQuotedChars
        val anchors = characters.filter { character ->
            normalize(character.name) in activeNames &&
                (listOf(character.name) + character.aliases).any { candidate ->
                    candidate.isNotBlank() && Regex(
                        """(?iu)(?<![\p{L}\p{N}])__NAME__(?![\p{L}\p{N}])""".replace("__NAME__", Regex.escape(normalize(candidate)))
                    ).containsMatchIn(normalizedAction)
                }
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
