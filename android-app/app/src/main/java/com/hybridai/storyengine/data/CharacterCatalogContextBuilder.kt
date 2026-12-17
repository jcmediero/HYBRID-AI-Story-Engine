package com.hybridai.storyengine.data

/**
 * Projects the story's explicit character catalog into a bounded Narrator context.
 *
 * The complete roster is kept compact. Full descriptions/backgrounds are supplied
 * only for characters referenced in the current action or immediately preceding
 * scene, so a large cast cannot crowd out the active turn.
 */
internal object CharacterCatalogContextBuilder {
    fun build(
        story: Story,
        sceneText: String,
        maxChars: Int = DEFAULT_MAX_CHARS
    ): String {
        require(maxChars > 0) { "maxChars must be positive" }
        val characters = story.characters
        if (characters.isEmpty()) return ""

        val roster = characters.joinToString(", ") { character ->
            buildString {
                append(character.name)
                if (character.aliases.isNotEmpty()) {
                    append(" (").append(character.aliases.joinToString(", ")).append(")")
                }
            }
        }
        val output = StringBuilder("REGISTRO CANÓNICO DE PERSONAJES (identidades confirmadas):\n")
        output.append("Reparto: ").append(roster).append('\n')

        val relevant = characters.filter { character ->
            (listOf(character.name) + character.aliases).any { name ->
                name.isNotBlank() && containsName(sceneText, name)
            }
        }
        if (relevant.isNotEmpty()) {
            output.append("FICHAS RELEVANTES PARA ESTA ESCENA:\n")
            relevant.forEach { character ->
                val card = buildString {
                    append("- ").append(character.name)
                    if (character.aliases.isNotEmpty()) {
                        append(" (también conocido como ")
                            .append(character.aliases.joinToString(", ")).append(')')
                    }
                    if (character.description.isNotBlank()) {
                        append(". Descripción: ").append(character.description)
                    }
                    if (character.background.isNotBlank()) {
                        append(". Trasfondo: ").append(character.background)
                    }
                }
                val remaining = maxChars - output.length
                if (remaining > 0) output.append(card.take(remaining)).append('\n')
            }
        }
        return output.toString().trim().take(maxChars)
    }

    private fun containsName(text: String, name: String): Boolean {
        val normalizedText = StoryCharacterCatalog.normalizeName(text)
        val normalizedName = StoryCharacterCatalog.normalizeName(name)
        if (normalizedName.isBlank()) return false
        val pattern = Regex(
            "(?<![\\p{L}\\p{N}])" + Regex.escape(normalizedName) + "(?![\\p{L}\\p{N}])"
        )
        return pattern.containsMatchIn(normalizedText)
    }

    const val DEFAULT_MAX_CHARS = 1800
}
