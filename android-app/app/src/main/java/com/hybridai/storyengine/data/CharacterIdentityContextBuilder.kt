package com.hybridai.storyengine.data

/**
 * Builds one bounded, character-scoped identity projection for the Narrator.
 *
 * Canonical identity, approved evolution and character-owned biography are kept
 * together, while private knowledge/relationship blocks remain in the existing
 * authorization-aware scene-memory selector.
 */
internal object CharacterIdentityContextBuilder {
    fun prioritizeDirectRecipients(
        sceneCharacterNames: List<String>,
        directlyAddressedCharacterNames: List<String>
    ): List<String> {
        val presentKeys = sceneCharacterNames.map(StoryCharacterCatalog::normalizeName).toSet()
        return (directlyAddressedCharacterNames.filter {
            StoryCharacterCatalog.normalizeName(it) in presentKeys
        } + sceneCharacterNames).distinctBy(StoryCharacterCatalog::normalizeName)
    }

    fun build(
        characters: List<StoryCharacter>,
        archive: SegmentedStoryMemory,
        personality: CharacterPersonalityMemory,
        identities: NarrativeMemory = NarrativeMemory(),
        activeCharacterNames: List<String>,
        maxChars: Int = DEFAULT_MAX_CHARS,
        privateIdentityReaderNames: List<String> = activeCharacterNames.takeIf { it.size == 1 } ?: emptyList()
    ): String {
        require(maxChars > 0) { "maxChars must be positive" }
        if (characters.isEmpty() || activeCharacterNames.isEmpty()) return ""

        val activeKeys = activeCharacterNames.map(StoryCharacterCatalog::normalizeName)
            .filter { it.isNotBlank() }.toSet()
        // Preserve the caller's priority order. Direct recipients are passed first,
        // followed by other player-established scene participants.
        val active = activeCharacterNames.mapNotNull { requestedName ->
            characters.firstOrNull { character ->
                (listOf(character.name) + character.aliases)
                    .any { StoryCharacterCatalog.normalizeName(it) == StoryCharacterCatalog.normalizeName(requestedName) }
            }
        }.distinctBy { it.id }.filter { character ->
            (listOf(character.name) + character.aliases)
                .map(StoryCharacterCatalog::normalizeName)
                .any { it in activeKeys }
        }
        if (active.isEmpty()) return ""

        // StoryCharacter.background has no reader/visibility metadata, so treat it as
        // private narrator context: only expose it when exactly one NPC is addressed.
        // Resolve aliases to canonical identities before checking any scoped profile.
        val privateIdentityKeys = privateIdentityReaderNames.mapNotNull { requestedName ->
            val requestedKey = StoryCharacterCatalog.normalizeName(requestedName)
            characters.firstOrNull { character ->
                (listOf(character.name) + character.aliases).any {
                    StoryCharacterCatalog.normalizeName(it) == requestedKey
                }
            }?.name ?: requestedName
        }.map(StoryCharacterCatalog::normalizeName).filter { it.isNotBlank() }.toSet()
        val roster = characters.joinToString(", ") { character ->
            character.name + if (character.aliases.isEmpty()) "" else " (${character.aliases.joinToString(", ")})"
        }
        // Keep global guidance compact: identity records must retain most of the
        // budget, especially when a scene contains several NPCs.
        val header = buildString {
            append("REPARTO: ${roster.take(220)}\n")
            append("FICHAS INDIVIDUALES: cada dato pertenece a su personaje; no transfieras recuerdos, conocimientos ni rasgos.\n")
            append("VOCES: cada NPC debe sonar reconocible por su propio ritmo, vocabulario, franqueza, humor y forma de razonar. Prioriza su perfil explícito; no copies giros de otros. Sin perfil, deriva con prudencia de su identidad y oficio, sin inventar acentos ni muletillas.\n")
            if (identities.identityCorrections.isNotEmpty()) {
                append("DISTINCIONES DE IDENTIDAD CONFIRMADAS POR EL JUGADOR: ")
                append(identities.identityCorrections.takeLast(4).joinToString(" | ").take(420))
                append(". No fusiones ni intercambies estas identidades.\n")
            }
        }
        val output = StringBuilder(truncateAtLineBoundary(header, maxChars))
        for ((characterIndex, character) in active.withIndex()) {
            val section = buildString {
                appendLine("PERSONAJE · ${character.name} · ID ${character.id}")
                if (character.isProvisional) appendLine("FICHA PROVISIONAL: identidad detectada por evidencia de escena; no inventes trasfondo, personalidad ni conocimientos que aún no estén confirmados.")
                if (character.aliases.isNotEmpty()) appendLine("Alias canónicos: ${character.aliases.joinToString(", ")}")
                if (character.description.isNotBlank()) appendLine("Identidad estable: ${character.description}")
                if (character.voice.isNotBlank()) appendLine("VOZ PROPIA Y CANÓNICA: ${character.voice}. Respeta este perfil sin convertirlo en una muletilla ni repetir siempre la misma fórmula.")
                val characterKey = StoryCharacterCatalog.normalizeName(character.name)
                // Each directly addressed NPC receives only their own private biography.
                // Multiple direct interlocutors no longer suppress one another's identity.
                val hasPrivateIdentityAccess = characterKey in privateIdentityKeys
                if (hasPrivateIdentityAccess && character.background.isNotBlank()) {
                    appendLine("Biografía privada confirmada de este interlocutor: ${character.background}")
                }
                val identity = identities.characters.firstOrNull {
                    StoryCharacterCatalog.normalizeName(it.name) == StoryCharacterCatalog.normalizeName(character.name)
                }
                if (identity != null && hasPrivateIdentityAccess) {
                    val relationLabel = if (identity.confidence.equals("confirmed", true)) "Relación confirmada con el protagonista" else "Relación no confirmada con el protagonista"
                    if (identity.relationshipToProtagonist.isNotBlank()) {
                        appendLine("$relationLabel: ${identity.relationshipToProtagonist}")
                    }
                }

                val directives = personality.directives.filter {
                    StoryCharacterCatalog.normalizeName(it.target) == StoryCharacterCatalog.normalizeName(character.name)
                }.takeLast(MAX_DIRECTIVES_PER_CHARACTER)
                if (directives.isNotEmpty()) {
                    appendLine("Rasgos canónicos indicados por el jugador:")
                    directives.forEach { appendLine("- ${it.instruction}") }
                }

                val evolution = personality.activeEvolution.filter {
                    StoryCharacterCatalog.normalizeName(it.target) == StoryCharacterCatalog.normalizeName(character.name)
                }.takeLast(MAX_EVOLUTION_PER_CHARACTER)
                if (evolution.isNotEmpty()) {
                    appendLine("Evolución contextual aprobada (no sustituye la personalidad base):")
                    evolution.forEach { appendLine("- ${it.change} Evidencia: ${it.evidence}") }
                }

                val profileBlocks = archive.blocks.asSequence()
                    .filter { it.category.equals("character", ignoreCase = true) }
                    .filter { block ->
                        val characterNames = listOf(character.name) + character.aliases
                        val belongsToCharacter = characterNames.any { ownerName ->
                            StoryCharacterCatalog.normalizeName(block.owner) == StoryCharacterCatalog.normalizeName(ownerName)
                        }
                        val readers = block.knownBy.map(StoryCharacterCatalog::normalizeName)
                            .filter { it.isNotBlank() }.toSet()
                        val publicProfile = readers.isEmpty()
                        val restrictedProfileAuthorized =
                            characterKey in privateIdentityKeys && characterKey in readers
                        belongsToCharacter && (publicProfile || restrictedProfileAuthorized)
                    }
                    .sortedWith(compareByDescending<StoryMemoryBlock> { it.importance }.thenByDescending { it.updatedAt })
                    .take(MAX_MEMORY_BLOCKS_PER_CHARACTER)
                    .toList()
                if (profileBlocks.isNotEmpty()) {
                    appendLine("Memoria biográfica propia:")
                    profileBlocks.forEach { block ->
                        val certainty = when (block.confidence.lowercase()) {
                            "confirmed", "confirmado", "fact", "confirmed_fact" -> "confirmado"
                            "hypothesis", "hipótesis", "hipotesis", "unconfirmed" -> "hipótesis no confirmada"
                            "unknown", "unknown_fact", "incognito" -> "desconocido"
                            else -> block.confidence
                        }
                        val authorizedReaders = block.knownBy
                            .filter { StoryCharacterCatalog.normalizeName(it) in privateIdentityKeys }
                        if (authorizedReaders.isNotEmpty()) {
                            appendLine("Acceso a esta ficha: ${authorizedReaders.joinToString(", ")}.")
                        }
                        appendLine("- [${certainty}] ${block.title}: ${block.content.take(MAX_BLOCK_CONTENT_CHARS)}")
                    }
                }
            }.trim()
            val separator = if (output.isEmpty()) "" else "\n\n"
            val availableForSection = (maxChars - output.length - separator.length).coerceAtLeast(0)
            if (availableForSection <= 0) break

            // Reserve enough room for a minimal record for every later NPC. A long
            // biography or memory line is optional and must not starve other speakers.
            val laterCharacters = active.size - characterIndex - 1
            val reserveForLater = laterCharacters * MIN_CHARS_PER_CHARACTER
            val sectionBudget = (availableForSection - reserveForLater)
                .coerceAtLeast(if (laterCharacters == 0) availableForSection else MIN_CHARS_PER_CHARACTER)
                .coerceAtMost(availableForSection)
            val selectedLines = StringBuilder()
            for (line in section.lineSequence()) {
                if (line.isBlank()) continue
                val extra = line.length + if (selectedLines.isEmpty()) 0 else 1
                if (selectedLines.length + extra <= sectionBudget) {
                    if (selectedLines.isNotEmpty()) selectedLines.append('\n')
                    selectedLines.append(line)
                }
                // Oversized optional fields are skipped, not used as a reason to
                // discard this NPC or all subsequent NPCs.
            }
            if (selectedLines.isNotEmpty()) output.append(separator).append(selectedLines)
        }
        return output.toString().trim()
    }

    /** Keep complete identity fields; omit a lower-priority line rather than cutting it mid-fact. */
    private fun truncateAtLineBoundary(value: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (value.length <= maxChars) return value
        val result = StringBuilder()
        for (line in value.lineSequence()) {
            val separatorLength = if (result.isEmpty()) 0 else 1
            if (result.length + separatorLength + line.length > maxChars) break
            if (separatorLength > 0) result.append('\n')
            result.append(line)
        }
        return result.toString()
    }

    private const val DEFAULT_MAX_CHARS = 1800
    private const val MIN_CHARS_PER_CHARACTER = 90
    private const val MAX_DIRECTIVES_PER_CHARACTER = 4
    private const val MAX_EVOLUTION_PER_CHARACTER = 3
    private const val MAX_MEMORY_BLOCKS_PER_CHARACTER = 3
    private const val MAX_BLOCK_CONTENT_CHARS = 420
}
