package com.hybridai.storyengine

internal object NarratorFollowUpContextBuilder {
    private val FOLLOW_UP_PATTERN = Regex(
        """(?iu)\b(?:que\s+(?:insinuas|quieres\s+decir|has\s+querido\s+decir)|a\s+que\s+te\s+refieres|que\s+significa\s+eso|explica\s+eso|por\s+que\s+(?:dices|has\s+dicho))\b"""
    )

    fun build(currentPlayerAction: String, previousNarratorReply: String, addressedCharacterNames: List<String>, maxChars: Int = 280): String {
        require(maxChars > 0) { "maxChars must be positive" }
        val normalizedAction = currentPlayerAction.lowercase()
            .replace("á", "a").replace("é", "e").replace("í", "i").replace("ó", "o").replace("ú", "u")
        if (!FOLLOW_UP_PATTERN.containsMatchIn(normalizedAction)) return ""
        val name = addressedCharacterNames.firstOrNull { candidate ->
            val namePattern = Regex(
                """(?iu)(?<![\p{L}\p{N}])__NAME__(?![\p{L}\p{N}])""".replace("__NAME__", Regex.escape(candidate))
            )
            namePattern.containsMatchIn(currentPlayerAction)
        } ?: return ""
        val rawPreviousReply = previousNarratorReply.trim()
        val anySpeakerPrefix = Regex("""(?iu)^\s*([\p{L}][\p{L} .'-]{0,48})\s+dijo\s*:""")
        val previousSpeaker = anySpeakerPrefix.find(rawPreviousReply)?.groupValues?.get(1)?.trim()
        if (previousSpeaker != null && !previousSpeaker.equals(name, ignoreCase = true)) return ""
        val speakerPrefix = Regex(
            """(?iu)^\s*__NAME__\s+dijo\s*:\s*""".replace("__NAME__", Regex.escape(name))
        )
        val statement = rawPreviousReply.replace(speakerPrefix, "").trim()
        if (statement.isBlank()) return ""
        val bounded = statement.take(maxChars)
        return "ACLARACIÓN DE SEGUIMIENTO: el jugador pregunta qué quiso decir $name en su intervención inmediatamente anterior. Aclara esa frase concreta, sin cambiar de tema ni inventar otra insinuación: «$bounded»."
    }
}
