package com.hybridai.storyengine.data

/** Compact, synchronous bridge from the Orchestrator's archive to the Narrator. */
internal data class NarratorKnowledgeContext(
    val continuity: String,
    val selectedMemoryBlocks: String,
    val hasCanonicalContinuity: Boolean
)

internal object NarratorKnowledgeContextBuilder {
    const val DEFAULT_MAX_CHARS = 1800

    fun build(
        story: Story,
        memory: StoryMemory,
        archive: SegmentedStoryMemory,
        sceneText: String,
        maxChars: Int = DEFAULT_MAX_CHARS,
        priorityCharacterNames: List<String> = emptyList(),
        characterProfileNames: List<String>? = null,
        privateKnowledgeReaderNames: List<String> = emptyList(),
        sceneParticipantNames: List<String> = privateKnowledgeReaderNames
    ): NarratorKnowledgeContext {
        val knownNames = (
            listOf(story.characterName) +
                memory.characters.map { it.substringBefore(":").trim() } +
                story.characters.flatMap { listOf(it.name) + it.aliases }
        ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val catalogAwareSceneText = StoryCharacterCatalog.includeCanonicalNamesForMentionedAliases(story, sceneText)
        val authorizedCharacterNames = priorityCharacterNames.flatMap { requestedName ->
            val normalized = StoryCharacterCatalog.normalizeName(requestedName)
            val character = story.characters.firstOrNull { candidate ->
                (listOf(candidate.name) + candidate.aliases).any {
                    StoryCharacterCatalog.normalizeName(it) == normalized
                }
            }
            if (character == null) listOf(requestedName) else listOf(character.name) + character.aliases
        }.distinct()
        val authorizedPrivateReaders = privateKnowledgeReaderNames.flatMap { requestedName ->
            val normalized = StoryCharacterCatalog.normalizeName(requestedName)
            val character = story.characters.firstOrNull { candidate ->
                (listOf(candidate.name) + candidate.aliases).any {
                    StoryCharacterCatalog.normalizeName(it) == normalized
                }
            }
            // known_by stores canonical character identities, not every alias.
            if (character == null) listOf(requestedName) else listOf(character.name)
        }.distinct()
        val authorizedSceneParticipants = sceneParticipantNames.flatMap { requestedName ->
            val normalized = StoryCharacterCatalog.normalizeName(requestedName)
            val character = story.characters.firstOrNull { candidate ->
                (listOf(candidate.name) + candidate.aliases).any {
                    StoryCharacterCatalog.normalizeName(it) == normalized
                }
            }
            if (character == null) listOf(requestedName) else listOf(character.name)
        }.distinct()
        val selected = archive.selectForScene(
            catalogAwareSceneText,
            knownNames,
            maxChars,
            priorityCharacterNames = authorizedCharacterNames,
            characterProfileNames = characterProfileNames,
            privateKnowledgeReaderNames = authorizedPrivateReaders,
            sceneParticipantNames = authorizedSceneParticipants
        )
        val hasCanon = memory.summary.isNotBlank() ||
            memory.characters.isNotEmpty() ||
            memory.relationships.isNotEmpty() ||
            memory.facts.isNotEmpty() ||
            memory.locations.isNotEmpty() ||
            memory.openThreads.isNotEmpty() ||
            memory.protagonistBackground.isNotBlank() ||
            memory.protagonistBackgroundUnknowns.isNotEmpty() ||
            memory.protagonistBackgroundHypotheses.isNotEmpty() ||
            archive.blocks.isNotEmpty()

        val continuity = when {
            archive.blocks.isEmpty() -> memory.toPromptText()
            selected.isNotBlank() ->
                "La memoria canónica está organizada en bloques semánticos; consulta únicamente los bloques recuperados para esta escena."
            memory.summary.isNotBlank() ->
                "No se ha encontrado un bloque específico para esta intervención. Resumen general de continuidad: ${memory.summary.take(450)}"
            else ->
                "La memoria canónica está organizada en bloques semánticos; no hay bloques adicionales relevantes para esta escena."
        }
        return NarratorKnowledgeContext(continuity, selected, hasCanon)
    }
}
