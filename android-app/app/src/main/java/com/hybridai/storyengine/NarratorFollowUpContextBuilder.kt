package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind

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
        """(?iu)\b(?:que\s+(?:insinuas|quisiste\s+insinuar|querias\s+decir|quieres\s+decir|has\s+querido\s+decir)|a\s+que\s+te\s+refieres|que\s+significa\s+eso|explica\s+eso|por\s+que\s+(?:dices|has\s+dicho))\b"""
    )

    fun build(
        currentPlayerAction: String,
        previousTurnNpcReplies: List<Pair<String, String>>,
        addressedCharacterNames: List<String>,
        maxCharsPerReply: Int = 280
    ): String {
        require(maxCharsPerReply > 0) { "maxCharsPerReply must be positive" }
        val normalizedAction = currentPlayerAction.lowercase()
            .replace("á", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u")
        if (!FOLLOW_UP_PATTERN.containsMatchIn(normalizedAction)) return ""

        val anchors = addressedCharacterNames.distinctBy { it.lowercase() }.mapNotNull { name ->
            val namePattern = Regex(
                """(?iu)(?<![\p{L}\p{N}])__NAME__(?![\p{L}\p{N}])""".replace("__NAME__", Regex.escape(name))
            )
            if (!namePattern.containsMatchIn(currentPlayerAction)) return@mapNotNull null
            val reply = previousTurnNpcReplies.lastOrNull { (speaker, text) ->
                speaker.equals(name, ignoreCase = true) && text.isNotBlank()
            } ?: return@mapNotNull null
            name to reply.second.trim().take(maxCharsPerReply)
        }
        if (anchors.isEmpty()) return ""

        return buildString {
            append("ACLARACIÓN DE SEGUIMIENTO: el jugador formula una pregunta explícita sobre lo que acaba de decir uno o varios personajes. ")
            append("Cada personaje debe aclarar únicamente su propia intervención inmediatamente anterior; no atribuyas frases de otro personaje ni inventes antecedentes.")
            anchors.forEach { (name, statement) ->
                append("\n$name dijo: «")
                append(statement)
                append("»")
            }
            append("\nResponde directamente a la pregunta, mantén la voz y el conocimiento de cada personaje y no cambies de tema.")
        }
    }
}
