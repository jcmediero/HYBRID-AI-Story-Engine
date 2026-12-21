package com.hybridai.storyengine.data

import java.text.Normalizer
import java.util.Locale

/**
 * Projects the story's explicit character catalog into a bounded Narrator context.
 *
 * The complete roster stays compact. Characters directly addressed by the player
 * receive first claim on the biography budget so a large cast cannot crowd out
 * the identities needed for the current response.
 */
internal object CharacterCatalogContextBuilder {
    /**
     * Keeps identity-card retrieval focused on the player's current action and
     * NPCs who actually spoke in the immediately preceding assistant turn.
     * Incidental names in narrator prose must not pull unrelated biographies
     * into the next prompt.
     */
    fun sceneTextForCharacterSelection(
        currentPlayerAction: String,
        previousSpeakerNames: List<String>,
        maxPreviousSpeakers: Int = 4
    ): String {
        require(maxPreviousSpeakers >= 0) { "maxPreviousSpeakers must not be negative" }
        val speakers = previousSpeakerNames.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(maxPreviousSpeakers)
            .toList()
        return (listOf(currentPlayerAction.trim()) + speakers)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    fun previousNpcSpeakers(
        previousMessages: List<ChatMessage>,
        maxSpeakers: Int = 4
    ): List<String> {
        require(maxSpeakers >= 0) { "maxSpeakers must not be negative" }
        return previousMessages.asReversed()
            .takeWhile { it.role == "assistant" }
            .filter { ChatSegmentKind.fromKey(it.segmentKind) == ChatSegmentKind.CHARACTER_DIALOGUE }
            .map { it.speakerName.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(maxSpeakers)
    }

    fun mentionedCanonicalNames(story: Story, text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return story.characters.filter { character ->
            character.names().any { name -> containsName(text, name) }
        }.map { it.name }
    }

    fun build(
        story: Story,
        sceneText: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
        priorityNames: List<String> = emptyList()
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
        val rosterBudget = (maxChars / 4).coerceAtMost(600)
        val output = StringBuilder("REGISTRO CANÓNICO DE PERSONAJES (fichas confirmadas y provisionales):\n")
        output.append("Reparto: ").append(roster.take(rosterBudget))
        if (roster.length > rosterBudget) output.append("…")
        output.append('\n')

        val relevant = characters.filter { character ->
            character.names().any { name -> containsName(sceneText, name) }
        }
        if (relevant.isEmpty()) return output.toString().trim().take(maxChars)

        val priorityKeys = priorityNames.map(::normalizeForMatch).toSet()
        val priority = relevant.filter { character ->
            character.names().any { normalizeForMatch(it) in priorityKeys }
        }
        val ordered = priority + relevant.filterNot { it in priority }
        output.append("FICHAS INDIVIDUALES (cada identidad y voz son exclusivas; no transfieras biografía, especie, género, rango, voz ni opiniones entre personajes. Si un rasgo no figura en su ficha o memoria, no lo inventes ni lo copies de otro NPC; evita lemas y biografías genéricas intercambiables):\n")
        for (character in ordered) {
            val card = buildString {
                append("- FICHA INDIVIDUAL · ").append(character.name)
                if (character.isProvisional) {
                    append(". FICHA PROVISIONAL: identidad detectada en escena; no inventes datos ausentes ni trates hipótesis como canon")
                    if (character.discoveryEvidence.isNotBlank()) {
                        append(". Evidencia de aparición: ").append(character.discoveryEvidence)
                    }
                }
                if (character.aliases.isNotEmpty()) {
                    append(" (también conocido como ")
                        .append(character.aliases.joinToString(", ")).append(')')
                }
                if (character.description.isNotBlank()) {
                    append(". Descripción: ").append(character.description)
                }
                if (character.voice.isNotBlank()) {
                    append(". VOZ PROPIA: ").append(character.voice)
                }
                if (character.background.isNotBlank()) {
                    append(". Trasfondo: ").append(character.background)
                }
            }
            val remaining = maxChars - output.length
            if (remaining <= 0) break
            val isPriority = character in priority
            val boundedCard = if (isPriority) card.take(PRIORITY_CARD_MAX_CHARS) else card.take(SECONDARY_CARD_MAX_CHARS)
            if (boundedCard.length <= remaining) {
                output.append(boundedCard).append('\n')
            } else if (isPriority && remaining >= MIN_PRIORITY_CARD_CHARS) {
                output.append(boundedCard.take(remaining)).append('\n')
            }
        }
        return output.toString().trim().take(maxChars)
    }

    private fun containsName(text: String, name: String): Boolean {
        val normalizedText = normalizeForMatch(text)
        val normalizedName = normalizeForMatch(name)
        if (normalizedName.isBlank()) return false
        val pattern = Regex(
            "(?<![\\p{L}\\p{N}])" + Regex.escape(normalizedName) + "(?![\\p{L}\\p{N}])"
        )
        return pattern.containsMatchIn(normalizedText)
    }

    /** Accent-insensitive input matching without changing canonical character IDs. */
    private fun normalizeForMatch(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun StoryCharacter.names(): List<String> =
        (listOf(name) + aliases).filter { it.isNotBlank() }.distinct()

    private const val PRIORITY_CARD_MAX_CHARS = 700
    private const val SECONDARY_CARD_MAX_CHARS = 400
    private const val MIN_PRIORITY_CARD_CHARS = 160
    const val DEFAULT_MAX_CHARS = 2200
}
