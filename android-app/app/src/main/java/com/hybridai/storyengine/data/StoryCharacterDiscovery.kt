package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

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
        if (aliasesArray.length() > 3) return story
        val aliases = (0 until aliasesArray.length()).map { aliasesArray.optString(it).trim() }
            .filter { it.isNotBlank() && StoryCharacterCatalog.normalizeName(it) != normalizedName }
            .distinctBy(StoryCharacterCatalog::normalizeName)

        val existingId = StoryCharacterCatalog.resolveId(story, name)
        if (existingId != null) {
            val existing = story.characters.firstOrNull { it.id == existingId } ?: return story
            // An alias hit is already the same person. Never rename or create a second record.
            val safeAliases = (existing.aliases + aliases).distinctBy(StoryCharacterCatalog::normalizeName)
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
}
