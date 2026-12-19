package com.hybridai.storyengine

/**
 * Adds a short, explicit antecedent only for clear NPC follow-up questions.
 * The quoted source is the immediately preceding assistant turn, not memory
 * retrieval, and is bounded to avoid consuming the prompt budget.
 */
internal object NarratorFollowUpContextBuilder {
    private val FOLLOW_UP_PATTERN = Regex(
        """(?iu)\\b(?:que\\s+(?:insinuas|quieres\\s+decir|has\\s+querido\\s+decir)|a\\s+que\\s+te\\s+refieres|que\\s+significa\\s+eso|explica\\s+eso|por\\s+que\\s+(?:dices|has\\s+dicho))\\b"""
    )

    fun build(
        currentPlayerAction: String,
        previousNarratorReply: String,
        addressedCharacterNames: List<String>,
        maxChars: Int = 280
    ): String {
        require(maxChars > 0) { "maxChars must be positive" }
        if (!FOLLOW_UP_PATTERN.containsMatchIn(currentPlayerAction)) return ""
        val name = addressedCharacterNames.firstOrNull { candidate ->
            Regex("""(?iu)(?<![\\p{L}\\p{N}])${Regex.escape(candidate)}(?![\\p{L}\\p{N}])""")
                .containsMatchIn(currentPlayerAction)
        } ?: return ""
        val escapedName = Regex.escape(name)
        val speakerPrefix = Regex("""(?iu)^\\s*${escapedName}\\s+dijo\\s*:\\s*""")
        val statement = previousNarratorReply.trim().replace(speakerPrefix, "").trim()
        if (statement.isBlank()) return ""
        val bounded = statement.take(maxChars)
        return "ACLARACIÓN DE SEGUIMIENTO: el jugador pregunta qué quiso decir ${name} en su intervención inmediatamente anterior. Aclara esa frase concreta, sin cambiar de tema ni inventar otra insinuación: «${bounded}»."
    }
}
