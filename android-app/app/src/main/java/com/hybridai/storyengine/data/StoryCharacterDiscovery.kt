package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/**
 * Converts evidence-backed Orchestrator discoveries into provisional canonical NPC records.
 * The source transcript is checked again here: a private whisper can never seed the shared cast.
 */
internal object StoryCharacterDiscovery {
    fun apply(
        story: Story,
        rawOrchestratorJson: String,
        sourceMessages: List<RecoveryMessage>
    ): Story {
        if (sourceMessages.isEmpty() || sourceMessages.any { it.privateReaders.isNotEmpty() }) return story
        val objectText = OrchestratorJsonExtractor.extractSingleObject(rawOrchestratorJson) ?: return story
        val root = runCatching { JSONObject(objectText) }.getOrNull() ?: return story
        val candidates = root.optJSONArray("character_candidates") ?: return story
        if (candidates.length() != 1) return story

        val item = candidates.optJSONObject(0) ?: return story
        val name = item.optString("name").trim().take(48)
        val description = item.optString("description").trim().take(160)
        val evidence = item.optString("evidence").trim().take(120)
        val sequence = item.optLong("source_sequence", -1L)
        if (name.isBlank() || evidence.isBlank() || sequence <= 0L) return story
        val normalizedName = StoryCharacterCatalog.normalizeName(name)
        if (normalizedName.isBlank() || normalizedName in setOf(
                StoryCharacterCatalog.normalizeName(story.characterName),
                StoryCharacterCatalog.normalizeName(story.narratorCharacterName),
                "narrador"
            )) return story

        val source = sourceMessages.firstOrNull { it.sequence == sequence } ?: return story
        if (source.privateReaders.isNotEmpty() || !source.text.contains(evidence)) return story
        val speakerMatches = source.segmentKind == ChatSegmentKind.CHARACTER_DIALOGUE.key &&
            StoryCharacterCatalog.normalizeName(source.speakerName) == normalizedName
        if (!speakerMatches && !evidence.contains(name, ignoreCase = true)) return story

        val aliasesArray = item.optJSONArray("aliases") ?: JSONArray()
        if (aliasesArray.length() > 3 ||
            !(0 until aliasesArray.length()).all { aliasesArray.opt(it) is String }
        ) return story
        val aliases = (0 until aliasesArray.length()).map { aliasesArray.optString(it).trim() }
            .filter { it.isNotBlank() && StoryCharacterCatalog.normalizeName(it) != normalizedName }
            .distinctBy(StoryCharacterCatalog::normalizeName)

        val protagonistKeys = listOf(story.characterName, story.narratorCharacterName)
            .map(::identityKey).filter { it.isNotBlank() }.toSet()
        if (identityKey(name) in protagonistKeys || aliases.any { identityKey(it) in protagonistKeys }) return story
        val explicitUserIntroduction = Regex(
            "\\b(presenta|introduce|crea|entra|se llama|su nombre es|aparece en escena|aparece ante)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(source.text)
        val narratedAction = Regex(
            "\\b(entra|aparece|se acerca|responde|habla|se presenta|irrumpe|llega|pregunta|ordena|avanza)\\b",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(evidence)
        if (source.role == "user" && !explicitUserIntroduction) return story
        if (source.role == "assistant" && !speakerMatches && !narratedAction) return story

        val candidateIdentityKeys = (listOf(name) + aliases).map(::identityKey).filter { it.isNotBlank() }.toSet()
        val matchingIds = story.characters.filter { character ->
            (listOf(character.name) + character.aliases).any { identityKey(it) in candidateIdentityKeys }
        }.map { it.id }.distinct()
        if (matchingIds.size > 1) return story
        val existingId = matchingIds.singleOrNull()
        if (existingId != null) {
            val existing = story.characters.firstOrNull { it.id == existingId } ?: return story
            // A canonical or alias match is the same person. Never create a second record.
            val possibleAliases = existing.aliases + aliases + name
            val safeAliases = possibleAliases.distinctBy(StoryCharacterCatalog::normalizeName)
                .filter { alias ->
                    story.characters.none { other ->
                        other.id != existing.id &&
                            (listOf(other.name) + other.aliases).any {
                                StoryCharacterCatalog.normalizeName(it) == StoryCharacterCatalog.normalizeName(alias)
                            }
                    }
                }
            val enriched = existing.copy(
                aliases = safeAliases,
                description = existing.description.ifBlank { description },
                discoveryEvidence = existing.discoveryEvidence.ifBlank { evidence },
                discoverySequence = if (existing.discoverySequence > 0L) existing.discoverySequence else sequence
            )
            return StoryCharacterCatalog.upsert(story, enriched).story ?: story
        }

        val safeAliases = aliases.filter { StoryCharacterCatalog.resolveId(story, it) == null }
        val created = StoryCharacterCatalog.create(
            storyId = story.id,
            name = name,
            description = description
        )?.copy(
            aliases = safeAliases,
            isProvisional = true,
            discoveryEvidence = evidence,
            discoverySequence = sequence
        ) ?: return story
        return StoryCharacterCatalog.upsert(story, created).story ?: story
    }

    /** Accent-insensitive matching is safe for identity resolution; fuzzy spelling guesses are not. */
    private fun identityKey(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
}
