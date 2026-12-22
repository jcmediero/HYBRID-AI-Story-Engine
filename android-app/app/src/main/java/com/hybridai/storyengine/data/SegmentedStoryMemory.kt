package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Long-form, semantic memory blocks. A block is an independently retrievable
 * piece of canon; its content is deliberately not limited to 1,000 words.
 */
data class StoryMemoryBlock(
    val id: String,
    val category: String,
    val owner: String = "",
    val title: String,
    val content: String,
    val tags: List<String> = emptyList(),
    val confidence: String = "confirmed",
    val importance: Int = 3,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Characters explicitly established as knowing this fact or relationship. */
    val knownBy: List<String> = emptyList(),
    /** Legacy relationship without per-character visibility metadata. */
    val legacyRelationship: Boolean = false,
    /** Evidence-backed temporal event metadata; absent on legacy memory blocks. */
    val worldEvent: WorldEventRecord? = null
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("category", category)
        .put("owner", owner)
        .put("title", title)
        .put("content", content)
        .put("tags", JSONArray(tags))
        .put("confidence", confidence)
        .put("importance", importance)
        .put("updated_at", updatedAt)
        .put("known_by", JSONArray(knownBy))
        .put("legacy_relationship", legacyRelationship)
        .apply { worldEvent?.let { put("world_event", it.toJson()) } }
}

data class SegmentedStoryMemory(
    val blocks: List<StoryMemoryBlock> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): String = JSONObject()
        .put("version", 3)
        .put("updated_at", updatedAt)
        .put("blocks", JSONArray().apply { blocks.forEach { put(it.toJson()) } })
        .toString()

    fun isEmpty(): Boolean = blocks.isEmpty()

    fun upsert(block: StoryMemoryBlock): SegmentedStoryMemory {
        val existing = blocks.firstOrNull { it.id == block.id }
        if (existing != null &&
            existing.category == block.category &&
            existing.owner == block.owner &&
            existing.title == block.title &&
            existing.content == block.content &&
            existing.tags == block.tags &&
            existing.confidence == block.confidence &&
            existing.importance == block.importance &&
            existing.knownBy == block.knownBy &&
            existing.legacyRelationship == block.legacyRelationship &&
            existing.worldEvent == block.worldEvent
        ) return this
        val next = blocks.filterNot { it.id == block.id } + block.copy(updatedAt = System.currentTimeMillis())
        return copy(blocks = retainDurableWorldEvents(next), updatedAt = System.currentTimeMillis())
    }

    /**
     * Reconcile temporal evidence after a chat edit without silently retconning
     * confirmed world history. Confirmed event/chronology facts remain canonical
     * when their original chat message is edited or deleted; an explicit, validated
     * correction event is required to supersede them. Mutable location projections
     * and unconfirmed temporal claims still require their source evidence.
     */
    fun retainWorldEventsBackedBy(messages: List<ChatMessage>): SegmentedStoryMemory {
        val sourcesBySequence = messages.asSequence()
            .filter { it.sequence > 0L && !it.isIncomplete }
            .associate { message ->
                message.sequence to RecoveryMessage(
                    sequence = message.sequence,
                    role = message.role,
                    text = message.text,
                    isIncomplete = message.isIncomplete,
                    segmentKind = message.segmentKind,
                    speakerName = message.speakerName
                )
            }
        val retained = blocks.mapNotNull { block ->
            val event = block.worldEvent ?: return@mapNotNull block
            val durableCanonEvent =
                block.category.trim().lowercase() in setOf("event", "chronology") &&
                    block.confidence.trim().lowercase() == "confirmed" &&
                    event.isValidForCategory(block.category, block.confidence) &&
                    event.state in setOf("confirmed", "corrected", "cancelled")
            val source = sourcesBySequence[event.sourceSequence]
            if (source == null) {
                return@mapNotNull if (durableCanonEvent) block else null
            }
            val boundEvent = event.bindTo(source)
            if (boundEvent == null || !boundEvent.isValidForCategory(block.category, block.confidence)) {
                return@mapNotNull if (durableCanonEvent) block else null
            }
            block.copy(
                id = stableEventId(block.category, block.owner, boundEvent),
                worldEvent = boundEvent
            )
        }
        return if (retained == blocks) this else copy(blocks = retained)
    }

    fun merge(other: SegmentedStoryMemory): SegmentedStoryMemory {
        var result = this
        other.blocks.forEach { result = result.upsert(it) }
        return result
    }

    /**
     * Retrieves semantically relevant blocks using cheap local lexical matching.
     * The character budget is soft: one relevant long-form block may exceed it,
     * so a memory section longer than 1,000 words is never silently discarded.
     */
    fun selectForScene(
        sceneText: String,
        knownCharacterNames: List<String> = emptyList(),
        maxChars: Int = DEFAULT_CONTEXT_CHARS,
        priorityCharacterNames: List<String> = emptyList(),
        characterProfileNames: List<String>? = null,
        privateKnowledgeReaderNames: List<String> = emptyList()
    ): String {
        if (blocks.isEmpty()) return ""
        val characterNameTokens = knownCharacterNames.flatMap(::tokenize).toSet()
        val queryTokens = tokenize(sceneText) - characterNameTokens
        val hasProtagonistCue = Regex(
            """(?iu)(?<![\p{L}\p{N}])(?:yo|mi|mis|recuerdo|recordé|recordaba|pasado|infancia|familia|madre|padre|hermana|hermano|origen)(?![\p{L}\p{N}])"""
        ).containsMatchIn(sceneText)
        fun containsPhrase(text: String, value: String): Boolean {
            if (value.isBlank()) return false
            val pattern = Regex("""(?iu)(?<![\p{L}\p{N}])${Regex.escape(value.trim())}(?![\p{L}\p{N}])""")
            return pattern.containsMatchIn(text)
        }
        fun mentionsPhrase(value: String): Boolean = containsPhrase(sceneText, value)
        val candidateOwners = (
            blocks.flatMap { block -> listOf(block.owner) + block.knownBy } +
                knownCharacterNames
            ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val mentionedOwners = candidateOwners
            .filter { owner -> mentionsPhrase(owner) }
            .map { it.lowercase() }
            .toSet() + priorityCharacterNames.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
        val priorityOwners = priorityCharacterNames.map { it.trim().lowercase() }
            .filter { it.isNotBlank() }.toSet()
        val privateReaderNames = privateKnowledgeReaderNames.map { it.trim() }
            .filter { it.isNotBlank() }
        val privateReaderKeys = privateReaderNames.map { it.lowercase() }.toSet()
        val allowedCharacterProfiles = characterProfileNames?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() }?.toSet()
        // Text mentions help retrieve public context, but never grant access to
        // private knowledge. Private blocks require an explicitly authorized
        // present character (or the protagonist) in priorityCharacterNames.
        val eligibleBlocks = blocks.filter { block ->
            val owner = block.owner.trim().lowercase()
            val category = block.category.trim().lowercase()
            when (category) {
                // Owned character profiles are scene-scoped. If no character is
                // explicitly present, do not inject every profile into the Narrator.
                // Owner-less generic blocks remain eligible as shared context.
                "character" -> {
                    val profileVisible = owner.isBlank() || owner in (allowedCharacterProfiles ?: mentionedOwners)
                    val readers = block.knownBy.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
                    val ownerCanKnowProfile = readers.isEmpty() || (owner.isNotBlank() && owner in readers)
                    profileVisible && ownerCanKnowProfile
                }
                "relationship", "secret", "knowledge" -> {
                    // Retrieve each addressed character's own knowledge independently.
                    // A scene with several NPCs must not require every NPC to know the fact.
                    if (privateReaderKeys.isEmpty()) {
                        false
                    } else if (block.legacyRelationship && category == "relationship") {
                        privateReaderNames.any { name -> containsPhrase(block.content, name) }
                    } else {
                        val readers = block.knownBy.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
                        privateReaderKeys.any { it in readers }
                    }
                }
                // Only explicitly public categories are shared. Unknown categories
                // fail closed so a misclassified secret cannot become world knowledge.
                "world", "event", "chronology", "location", "plot", "protagonist" -> {
                    val readers = block.knownBy.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
                    // A restricted world fact remains private. In a multi-NPC scene, each
                    // authorized reader may receive their own labelled projection; do not
                    // require unrelated interlocutors to share the same knowledge.
                    readers.isEmpty() || (
                        privateReaderKeys.isNotEmpty() && privateReaderKeys.any { it in readers }
                    )
                }
                else -> false
            }
        }
        // The latest authorized location remains a temporal anchor. Other blocks
        // must match the current player-authored query or an explicit retrieval
        // rule; importance and recency alone do not make a block relevant.
        // Location is tracked per character, not as one global latest location.
        // Structured event sequence wins over wall-clock update time.
        val latestEventLocations = eligibleBlocks
            .filter { block ->
                val event = block.worldEvent
                block.category.trim().equals("location", ignoreCase = true) &&
                    event != null &&
                    event.isValidForCategory(block.category, block.confidence) &&
                    block.confidence == "confirmed" &&
                    event.sourceRole in setOf("player", "narrator") &&
                    event.state in setOf("ordered", "travelling", "arrived", "cancelled")
            }
            .groupBy { it.owner.trim().lowercase().ifBlank { "__shared__" } }
            .values
            .mapNotNull { candidates ->
                candidates.maxWithOrNull(
                    compareBy<StoryMemoryBlock> { it.worldEvent?.sourceSequence ?: 0L }
                        .thenBy { it.worldEvent?.sourceOffset ?: 0 }
                        .thenBy { blocks.indexOf(it) }
                )
            }
            .filter { block ->
                val owner = block.owner.trim().lowercase()
                owner.isNotBlank() && (owner in priorityOwners || owner in mentionedOwners)
            }
            .sortedBy { block ->
                val index = priorityOwners.indexOf(block.owner.trim().lowercase())
                if (index < 0) Int.MAX_VALUE else index
            }
            .take(MAX_PRIORITY_LOCATION_BLOCKS)
        val priorityLocationIds = latestEventLocations.map { it.id }.toSet()
        val priorityEventIds = eligibleBlocks
            .filter { block ->
                val event = block.worldEvent
                val category = block.category.trim().lowercase()
                val owner = block.owner.trim().lowercase()
                category in setOf("event", "chronology") &&
                    event != null &&
                    event.isValidForCategory(block.category, block.confidence) &&
                    block.confidence == "confirmed" &&
                    event.state in setOf("confirmed", "corrected", "cancelled") &&
                    (owner.isBlank() || owner in priorityOwners || owner in mentionedOwners || owner in setOf("world", "mundo"))
            }
            .groupBy { it.owner.trim().lowercase().ifBlank { "__shared__" } }
            .values
            .mapNotNull { candidates ->
                candidates.maxWithOrNull(
                    compareBy<StoryMemoryBlock> { it.worldEvent?.sourceSequence ?: 0L }
                        .thenBy { it.worldEvent?.sourceOffset ?: 0 }
                        .thenBy { blocks.indexOf(it) }
                )
            }
            .sortedWith(
                compareByDescending<StoryMemoryBlock> { it.worldEvent?.sourceSequence ?: 0L }
                    .thenByDescending { it.worldEvent?.sourceOffset ?: 0 }
            )
            .take(MAX_PRIORITY_EVENT_BLOCKS)
            .map { it.id }
            .toSet()

        val rankedByScore = eligibleBlocks.mapNotNull { block ->
            // Search beyond the opening paragraph: long memories often place a key
            // name or event well after the first 1,800 characters.
            val searchable = (
                block.title + " " + block.owner + " " +
                    block.tags.joinToString(" ") + " " +
                    block.content.take(MAX_SEARCHABLE_CONTENT_CHARS)
                ).lowercase()
            val blockTokens = tokenize(searchable)
            val overlap = queryTokens.count { it in blockTokens }
            val namedCharacter = knownCharacterNames.any { name ->
                name.isNotBlank() && mentionsPhrase(name) && block.owner.equals(name, true)
            }
            val category = block.category.trim().lowercase()
            val priorityCharacter = category == "character" &&
                block.owner.trim().lowercase() in priorityOwners
            val readers = block.knownBy.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
            val genericSharedCharacter = category == "character" &&
                block.owner.isBlank() && readers.isEmpty()
            val priorityLocation = category == "location" && block.id in priorityLocationIds
            val priorityEvent = category in setOf("event", "chronology") && block.id in priorityEventIds
            val protagonistCueMatch = category == "protagonist" && hasProtagonistCue
            val authorizedPrivateKnowledge = category in setOf("relationship", "secret", "knowledge") &&
                privateReaderKeys.isNotEmpty() &&
                (if (category == "relationship" && block.legacyRelationship) {
                    privateReaderNames.any { name -> containsPhrase(block.content, name) }
                } else {
                    privateReaderKeys.any { it in readers }
                })
            val namedCharacterProfile = category == "character" && namedCharacter
            val relevant = overlap > 0 || priorityCharacter || namedCharacterProfile ||
                genericSharedCharacter || priorityLocation || priorityEvent || protagonistCueMatch || authorizedPrivateKnowledge
            if (!relevant) return@mapNotNull null
            val categoryBoost = when (category) {
                "character" -> when {
                    priorityCharacter -> 50
                    namedCharacter -> 12
                    else -> 0
                }
                "world" -> 2
                "protagonist" -> if (hasProtagonistCue) 5 else 1
                "event", "chronology" -> 3
                "relationship" -> if (namedCharacter) 8 else 1
                else -> 0
            }
            val recency = if (block.worldEvent != null || block.updatedAt > 0L) 1 else 0
            val score = overlap * 2 + categoryBoost + block.importance.coerceIn(1, 5) + recency
            block to score
        }.sortedWith(compareByDescending<Pair<StoryMemoryBlock, Int>> { it.second }
            .thenByDescending { it.first.worldEvent?.sourceSequence ?: 0L }
            .thenByDescending { it.first.worldEvent?.sourceOffset ?: 0 }
            .thenByDescending { it.first.importance }
            .thenByDescending { if (it.first.worldEvent == null) it.first.updatedAt else 0L })

        val priorityRanked = rankedByScore.filter { (block, _) ->
            block.category.trim().lowercase() == "character" && block.owner.trim().lowercase() in priorityOwners
        }
        val priorityLocations = rankedByScore
            .filter { it.first.id in priorityLocationIds }
            .sortedBy { (block, _) ->
                val index = priorityOwners.indexOf(block.owner.trim().lowercase())
                if (index < 0) Int.MAX_VALUE else index
            }
        val priorityEvents = rankedByScore
            .filter { it.first.id in priorityEventIds }
            .sortedWith(
                compareByDescending<Pair<StoryMemoryBlock, Int>> { it.first.worldEvent?.sourceSequence ?: 0L }
                    .thenByDescending { it.first.worldEvent?.sourceOffset ?: 0 }
            )
        val currentLocationOrderByOwner = priorityLocations.mapNotNull { (block, _) ->
            block.worldEvent?.let { event ->
                block.owner.trim().lowercase() to (event.sourceSequence to event.sourceOffset)
            }
        }.toMap()
        val secondaryLocationBlocks = rankedByScore.filter { (block, _) ->
            if (!block.category.trim().equals("location", ignoreCase = true) || block.id in priorityLocationIds) {
                false
            } else {
                val owner = block.owner.trim().lowercase()
                val matchingTokens = tokenize(block.title + " " + block.content + " " + block.tags.joinToString(" "))
                    .intersect(queryTokens)
                val eventPlaces = block.worldEvent?.let { tokenize(it.origin + " " + it.destination) }.orEmpty()
                val specificPlaceTokens = if (block.worldEvent != null) eventPlaces
                    else tokenize(block.title + " " + block.content + " " + block.tags.joinToString(" "))
                val specificLocationReference = specificPlaceTokens.any { it in queryTokens }
                val currentOrder = currentLocationOrderByOwner[owner]
                val laterMovementOrder = block.worldEvent?.let { event ->
                    event.state == "ordered" && currentOrder != null &&
                        (event.sourceSequence > currentOrder.first ||
                            (event.sourceSequence == currentOrder.first && event.sourceOffset > currentOrder.second))
                } == true
                if (currentOrder == null) matchingTokens.isNotEmpty()
                else specificLocationReference || laterMovementOrder
            }
        }
        val ranked = priorityRanked + priorityLocations + priorityEvents + secondaryLocationBlocks +
            rankedByScore.filterNot { (block, _) ->
                (block.category.trim().lowercase() == "character" && block.owner.trim().lowercase() in priorityOwners) ||
                    block.category.trim().equals("location", ignoreCase = true) ||
                    (block.category.trim().lowercase() in setOf("event", "chronology") && block.id in priorityEventIds)
            }

        val selected = mutableListOf<StoryMemoryBlock>()
        var chars = 0
        var priorityProfilesAdded = 0
        for ((originalBlock, score) in ranked) {
            if (score <= 0) continue
            val isPriorityProfile = originalBlock.category.trim().lowercase() == "character" &&
                originalBlock.owner.trim().lowercase() in priorityOwners
            val isPriorityLocation = originalBlock.id in priorityLocationIds
            val isPriorityEvent = originalBlock.id in priorityEventIds
            val eventContextChars = worldEventContext(originalBlock).length
            val remainingContentChars = (maxChars - chars - eventContextChars).coerceAtLeast(0)
            val block = when {
                isPriorityProfile && priorityProfilesAdded < MAX_PRIORITY_CHARACTER_PROFILES ->
                    originalBlock.copy(content = originalBlock.content.take(MAX_PRIORITY_PROFILE_CHARS))
                isPriorityLocation ->
                    originalBlock.copy(content = originalBlock.content.take(
                        minOf(MAX_PRIORITY_LOCATION_CHARS, remainingContentChars)
                    ))
                isPriorityEvent ->
                    originalBlock.copy(content = originalBlock.content.take(
                        minOf(MAX_PRIORITY_EVENT_CHARS, remainingContentChars)
                    ))
                else -> originalBlock
            }
            val blockCost = block.content.length + eventContextChars
            if (selected.isNotEmpty() && chars + blockCost > maxChars) continue
            selected += block
            chars += blockCost
            if (isPriorityProfile) priorityProfilesAdded++
            if (chars >= maxChars) break
        }
        if (selected.isEmpty()) ranked.firstOrNull()?.first?.let { selected += it }
        if (selected.isEmpty()) return ""
        return buildString {
            appendLine("BLOQUES DE MEMORIA RECUPERADOS (solo los pertinentes a esta escena):")
            selected.forEach { block ->
                val certaintyLabel = when (block.confidence.trim().lowercase()) {
                    "confirmed", "confirmado", "confirmed_fact", "fact" -> "HECHO CONFIRMADO"
                    "unknown", "unknown_fact", "incognito", "incógnita" -> "DATO DESCONOCIDO"
                    "hypothesis", "hipótesis", "hipotesis", "unconfirmed", "no_confirmado" -> "HIPÓTESIS NO CONFIRMADA"
                    "rumor", "rumour" -> "RUMOR"
                    else -> "CERTEZA: ${block.confidence}"
                }
                appendLine("[${block.category.uppercase()} · ${block.title} · $certaintyLabel]")
                append(worldEventContext(block))
                if (block.owner.isNotBlank()) appendLine("Responsable: ${block.owner}")
                val categoryKey = block.category.trim().lowercase()
                val authorizedReadersForBlock = when (categoryKey) {
                    "relationship", "secret", "knowledge" -> {
                        if (block.legacyRelationship && categoryKey == "relationship") {
                            privateReaderNames.filter { name -> containsPhrase(block.content, name) }
                        } else {
                            block.knownBy.filter { reader -> reader.trim().lowercase() in privateReaderKeys }
                        }
                    }
                    "world", "event", "chronology", "location", "plot", "protagonist" ->
                        block.knownBy.filter { reader -> reader.trim().lowercase() in privateReaderKeys }
                    else -> emptyList()
                }
                if (authorizedReadersForBlock.isNotEmpty()) {
                    appendLine("CONOCIMIENTO PRIVADO EXCLUSIVO DE: ${authorizedReadersForBlock.distinct().joinToString(", ")}.")
                    appendLine("Este dato no pertenece al conocimiento de los demás personajes.")
                } else if (block.knownBy.isNotEmpty() && categoryKey !in setOf("relationship", "secret", "knowledge")) {
                    appendLine("Conocido por: ${block.knownBy.joinToString(", ")}")
                } else if (block.legacyRelationship && categoryKey == "relationship") {
                    appendLine("Conocido por: participantes nombrados explícitamente en esta relación heredada")
                }
                appendLine(block.content)
                if (block.tags.isNotEmpty()) appendLine("Etiquetas: ${block.tags.joinToString(", ")}")
                appendLine()
            }
            append(
                "REGLAS DE CERTEZA Y CONOCIMIENTO: trata como hechos únicamente los bloques marcados HECHO CONFIRMADO. " +
                    "Los DATOS DESCONOCIDOS siguen sin respuesta. Las HIPÓTESIS NO CONFIRMADAS y los RUMORES nunca " +
                    "se convierten en hechos por aparecer en la memoria: conserva la duda hasta que la historia aporte " +
                    "pruebas explícitas. No deduzcas parentescos, identidades ni relaciones como confirmados por una " +
                    "pregunta, parecido físico, sospecha o afirmación no verificada. Cada personaje solo conoce lo que " +
                    "ha presenciado o aprendido. En relationship, secret y knowledge, solo conocen los personajes de " +
                    "Conocido por o CONOCIMIENTO PRIVADO EXCLUSIVO DE; lista vacía significa nadie. En world, event, chronology, location, plot y protagonist, " +
                    "lista vacía significa público; si hay lista o etiqueta privada, solo esos lectores. En character, la ficha pertenece " +
                    "al owner. Nunca transfieras conocimiento entre personajes ni reveles datos privados sin autorización."
            )
        }.trim()
    }

    private fun worldEventContext(block: StoryMemoryBlock): String = buildString {
        val event = block.worldEvent ?: return@buildString
        if (block.category.equals("location", ignoreCase = true)) {
            val stateLabel = when (event.state) {
                "ordered" -> "ORDENADO: la orden existe, pero no demuestra que el viaje haya comenzado."
                "travelling" -> "EN TRÁNSITO: el personaje no ha llegado al destino."
                "arrived" -> when (event.scenePresence) {
                    "present" -> "LLEGADA CONFIRMADA: ha alcanzado el destino y está en la escena actual."
                    "absent" -> "LLEGADA CONFIRMADA: ha alcanzado el destino fuera de la escena actual."
                    else -> "LLEGADA CONFIRMADA: ha alcanzado el destino; presencia en la escena actual no confirmada."
                }
                "cancelled" -> "CANCELADO: destino no alcanzado; ubicación actual desconocida si falta el origen."
                "provisional" -> "PROVISIONAL: declaración no corroborada; no cambia ubicación ni presencia."
                else -> event.state.uppercase()
            }
            appendLine("Estado del desplazamiento: $stateLabel")
            if (event.origin.isNotBlank()) appendLine("Origen: ${event.origin}")
            if (event.destination.isNotBlank()) appendLine("Destino: ${event.destination}")
            val presenceLabel = when (event.scenePresence) {
                "present" -> "presente en la escena actual"
                "absent" -> "fuera de la escena actual"
                else -> "no determina presencia en la escena actual"
            }
            appendLine("Presencia en escena: $presenceLabel.")
        } else {
            val eventLabel = when (event.state) {
                "confirmed" -> "CONFIRMADO"
                "provisional" -> "PROVISIONAL: no tratar como hecho."
                "corrected" -> "CORREGIDO: prevalece sobre la versión anterior del mismo hecho."
                "cancelled" -> "CANCELADO"
                else -> event.state.uppercase()
            }
            appendLine("Estado del acontecimiento: $eventLabel.")
        }
        if (event.storyTime.isNotBlank()) appendLine("Tiempo narrativo explícito: ${event.storyTime}")
        appendLine("Orden temporal: secuencia ${event.sourceSequence}; posición de evidencia ${event.sourceOffset}; fuente ${event.sourceRole}. No uses la hora del dispositivo como cronología ficticia.")
        appendLine("Evidencia literal: «${event.evidence}»")
    }

    fun mergeLegacy(memory: StoryMemory, story: Story): SegmentedStoryMemory {
        var result = this
        fun add(
            category: String,
            title: String,
            content: String,
            owner: String = "",
            tags: List<String> = emptyList(),
            importance: Int = 3,
            confidence: String = "confirmed",
            legacyRelationship: Boolean = false
        ) {
            if (content.isBlank()) return
            val id = stableId(category, owner, title)
            result = result.upsert(StoryMemoryBlock(
                id = id, category = category, owner = owner, title = title,
                content = content, tags = tags, importance = importance, confidence = confidence,
                legacyRelationship = legacyRelationship
            ))
        }
        add("world", "Premisa del mundo", story.premise, tags = listOf("premisa", "mundo"), importance = 4)
        if (story.characterBackground.isNotBlank()) {
            add("protagonist", "Trasfondo inicial del protagonista", story.characterBackground,
                owner = story.characterName, tags = listOf("origen", "pasado", "protagonista"), importance = 5)
        }
        add("world", "Resumen canónico", memory.summary, tags = listOf("resumen", "canon"), importance = 4)
        memory.characters.forEach { value ->
            val name = value.substringBefore(":").trim().ifBlank { "Personaje" }
            add("character", "Ficha de $name", value, owner = name, tags = listOf("personaje", name.lowercase()), importance = 4)
        }
        memory.relationships.forEachIndexed { index, value ->
            add(
                "relationship", "Relación ${index + 1}", value,
                tags = listOf("relación", "vínculo"), importance = 3,
                legacyRelationship = true
            )
        }
        memory.facts.forEachIndexed { index, value ->
            add("world", "Hecho canónico ${index + 1}", value, tags = listOf("hecho", "canon"), importance = 3)
        }
        memory.locations.forEach { value ->
            add("world", "Localización: ${value.take(70)}", value, tags = listOf("lugar", "localización"), importance = 3)
        }
        memory.openThreads.forEachIndexed { index, value ->
            add("plot", "Trama pendiente ${index + 1}", value, tags = listOf("trama", "pendiente"), importance = 3)
        }
        add("protagonist", "Trasfondo confirmado del protagonista", memory.protagonistBackground,
            owner = story.characterName, tags = listOf("pasado", "recuerdo", "origen"), importance = 5)
        memory.protagonistBackgroundUnknowns.forEachIndexed { index, value ->
            add("protagonist", "Incógnita del pasado ${index + 1}", value, owner = story.characterName,
                tags = listOf("incógnita", "misterio"), importance = 3, confidence = "unknown")
        }
        memory.protagonistBackgroundHypotheses.forEachIndexed { index, value ->
            add("protagonist", "Hipótesis del pasado ${index + 1}", value, owner = story.characterName,
                tags = listOf("hipótesis", "no confirmado"), importance = 2, confidence = "hypothesis")
        }
        return result
    }

    companion object {
        const val DEFAULT_CONTEXT_CHARS = 2200
        private const val MAX_SEARCHABLE_CONTENT_CHARS = 12000
        private const val MAX_PRIORITY_CHARACTER_PROFILES = 3
        private const val MAX_PRIORITY_PROFILE_CHARS = 700
        private const val MAX_PRIORITY_LOCATION_CHARS = 320
        private const val MAX_PRIORITY_LOCATION_BLOCKS = 8
        private const val MAX_PRIORITY_EVENT_BLOCKS = 3
        private const val MAX_PRIORITY_EVENT_CHARS = 240
        private const val MAX_BLOCKS = 500

        /**
         * Confirmed world-changing events are canon, not disposable cache entries.
         * Keep every evidence-backed event/chronology block regardless of archive
         * size; bound only descriptive and auxiliary memory to protect device storage.
         */
        private fun retainDurableWorldEvents(blocks: List<StoryMemoryBlock>): List<StoryMemoryBlock> {
            // De-duplicate before selecting the bounded supporting window so duplicate
            // IDs cannot consume slots or cause a durable event to be inserted twice.
            val uniqueBlocks = blocks.distinctBy { it.id }
            fun isDurableWorldEvent(block: StoryMemoryBlock): Boolean =
                block.category.trim().lowercase() in setOf("event", "chronology") &&
                    block.confidence.trim().lowercase() == "confirmed" &&
                    block.worldEvent?.isValidForCategory(block.category, block.confidence) == true &&
                    block.worldEvent.state in setOf("confirmed", "corrected", "cancelled")

            val durableEvents = uniqueBlocks.filter(::isDurableWorldEvent)
                .sortedWith(
                    compareBy<StoryMemoryBlock> { it.worldEvent?.sourceSequence ?: Long.MAX_VALUE }
                        .thenBy { it.worldEvent?.sourceOffset ?: Int.MAX_VALUE }
                )
            val retainedSupportingIds = uniqueBlocks.filterNot(::isDurableWorldEvent)
                .takeLast(MAX_BLOCKS)
                .mapTo(hashSetOf()) { it.id }

            // Preserve the original slots of retained blocks. Only the durable-event
            // values are reordered within their existing slots, giving them canonical
            // chronology without shuffling the relative order of supporting memories.
            val retainedSlots = uniqueBlocks.filter { isDurableWorldEvent(it) || it.id in retainedSupportingIds }
            val orderedEvents = durableEvents.iterator()
            return retainedSlots.map { block ->
                if (isDurableWorldEvent(block)) orderedEvents.next() else block
            }
        }

        private val SPANISH_STOPWORDS = setOf(
            "a", "al", "algo", "algunas", "algunos", "ante", "antes", "aquel", "aquella", "aquello",
            "aquellas", "aquellos", "asi", "aun", "aunque", "bajo", "bien", "cada", "casi", "como",
            "con", "contra", "cual", "cuales", "cuando", "cuanto", "cuanta", "cuantos", "cuantas",
            "cómo", "cuál", "cuáles", "cuándo", "cuánto", "cuánta", "cuántos", "cuántas",
            "de", "del", "desde", "donde", "durante", "dónde", "e", "el", "ella", "ellas", "ello",
            "ellos", "en", "entre", "era", "eran", "eras", "eres", "es", "esa", "esas", "ese",
            "eso", "esos", "esta", "estaba", "estaban", "estado", "estas", "este", "esto", "estos",
            "fue", "fueron", "ha", "habia", "habian", "habra", "han", "hasta", "hay", "la", "las",
            "le", "les", "lo", "los", "mas", "me", "mi", "mis", "mucho", "muchos", "muy", "nada",
            "ni", "no", "nos", "nosotros", "nuestra", "nuestras", "nuestro", "nuestros", "o", "os",
            "otra", "otras", "otro", "otros", "para", "pero", "poco", "por", "porque", "que", "quien",
            "quienes", "qué", "quién", "quiénes", "se", "sea", "sean", "ser", "si", "sin", "sobre",
            "son", "su", "sus", "te", "tiene", "tienen", "todo", "todos", "tu", "tus", "un", "una",
            "uno", "unos", "unas", "y", "ya"
        )

        private fun tokenize(value: String): Set<String> =
            Regex("""[\p{L}\p{N}]{3,}""").findAll(value.lowercase())
                .map { it.value }
                .filterNot { it in SPANISH_STOPWORDS }
                .toSet()

        private fun stableId(category: String, owner: String, title: String): String =
            UUID.nameUUIDFromBytes("$category|$owner|$title".toByteArray(StandardCharsets.UTF_8)).toString()

        private fun stableEventId(category: String, owner: String, event: WorldEventRecord): String =
            UUID.nameUUIDFromBytes(
                "world-event|$category|$owner|${event.sourceSequence}|${event.sourceOffset}|${event.state}|${event.origin}|${event.destination}|${event.evidence}"
                    .toByteArray(StandardCharsets.UTF_8)
            ).toString()

        fun fromJson(raw: String): SegmentedStoryMemory? = runCatching {
            val json = JSONObject(raw)
            val array = json.optJSONArray("blocks") ?: json.optJSONArray("memory_blocks") ?: JSONArray()
            val parsed = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val title = item.optString("title").trim()
                val content = item.optString("content").trim()
                if (title.isBlank() || content.isBlank()) return@mapNotNull null
                val tagsArray = item.optJSONArray("tags") ?: JSONArray()
                val tags = (0 until tagsArray.length()).map { tagsArray.optString(it) }
                    .filter { it.isNotBlank() }.distinct().take(24)
                val category = item.optString("category", "world").take(32)
                val owner = item.optString("owner").take(100)
                val knownByArray = item.optJSONArray("known_by") ?: JSONArray()
                val knownBy = (0 until knownByArray.length())
                    .map { knownByArray.optString(it).trim() }
                    .filter { it.isNotBlank() }.distinct().take(24)
                val candidateWorldEvent = item.optJSONObject("world_event")?.let { WorldEventRecord.fromPersistedJson(it) }
                    ?: if (item.has("source_sequence")) WorldEventRecord.fromOrchestratorFields(item) else null
                val confidence = item.optString("confidence", "confirmed").take(24)
                val worldEvent = candidateWorldEvent?.takeIf { it.isValidForCategory(category, confidence) }
                val requiresTemporalEvent = category in setOf("event", "chronology") ||
                    (category == "location" &&
                        (item.has("world_event") ||
                            listOf("source_sequence", "event_state", "evidence", "scene_presence", "origin", "destination", "story_time")
                                .any { key -> item.has(key) }))
                if (requiresTemporalEvent && worldEvent == null) return@mapNotNull null
                val id = if (worldEvent != null) stableEventId(category, owner, worldEvent)
                    else item.optString("id").ifBlank { stableId(category, owner, title) }
                StoryMemoryBlock(
                    id = id,
                    category = category,
                    owner = owner,
                    title = title.take(160),
                    content = content.take(30000),
                    tags = tags,
                    confidence = confidence,
                    importance = item.optInt("importance", 3).coerceIn(1, 5),
                    updatedAt = item.optLong("updated_at", System.currentTimeMillis()),
                    knownBy = knownBy,
                    legacyRelationship = item.optBoolean("legacy_relationship", false),
                    worldEvent = worldEvent
                )
            }
            SegmentedStoryMemory(retainDurableWorldEvents(parsed), json.optLong("updated_at", System.currentTimeMillis()))
        }.getOrNull()

        /**
         * Accept incremental Orchestrator memory while binding every temporal event
         * to an exact source message in the pending batch. Uncited or out-of-batch
         * events are discarded; they cannot become canonical location state.
         */
        internal fun mergeOrchestratorJson(
            raw: String,
            previous: SegmentedStoryMemory,
            sourceMessages: List<RecoveryMessage> = emptyList()
        ): SegmentedStoryMemory {
            val objectText = OrchestratorJsonExtractor.extractSingleObject(raw) ?: return previous
            val parsed = fromJson(objectText) ?: return previous
            val sourcesBySequence = sourceMessages.associateBy { it.sequence }
            val boundBlocks = parsed.blocks.mapNotNull { block ->
                val event = block.worldEvent ?: return@mapNotNull block
                val source = sourcesBySequence[event.sourceSequence] ?: return@mapNotNull null
                val boundEvent = event.bindTo(source) ?: return@mapNotNull null
                if (!boundEvent.isValidForCategory(block.category, block.confidence)) return@mapNotNull null
                block.copy(
                    id = stableEventId(block.category, block.owner, boundEvent),
                    worldEvent = boundEvent
                )
            }
            val candidateCorrections = boundBlocks.filter { block ->
                block.category.trim().lowercase() in setOf("event", "chronology") &&
                    block.worldEvent?.state == "corrected"
            }
            // A correction is canonical only when its exact sequence+offset target
            // exists in the current archive or in this same incoming batch.
            // Otherwise it is an unsupported claim and must not enter memory.
            val corrections = candidateCorrections.filter { correction ->
                val event = correction.worldEvent ?: return@filter false
                (previous.blocks + boundBlocks).any { target ->
                    val targetEvent = target.worldEvent ?: return@any false
                    target.id != correction.id &&
                        target.category.equals(correction.category, ignoreCase = true) &&
                        target.owner.trim().equals(correction.owner.trim(), ignoreCase = true) &&
                        targetEvent.sourceSequence == event.supersedesSourceSequence &&
                        targetEvent.sourceOffset == event.supersedesSourceOffset &&
                        targetEvent.sourceSequence < event.sourceSequence
                }
            }
            val acceptedCorrectionIds = corrections.map { it.id }.toSet()
            val acceptedBoundBlocks = boundBlocks.filter { block ->
                block.worldEvent?.state != "corrected" || block.id in acceptedCorrectionIds
            }
            fun isSuperseded(old: StoryMemoryBlock, correction: StoryMemoryBlock): Boolean {
                if (old.id == correction.id ||
                    !old.category.equals(correction.category, ignoreCase = true) ||
                    !old.owner.trim().equals(correction.owner.trim(), ignoreCase = true)
                ) return false
                val previousEvent = old.worldEvent ?: return false
                val correctedEvent = correction.worldEvent ?: return false
                // A correction must name the exact source event it replaces. Titles are
                // descriptive labels, not identities: two independent events can share one.
                return correctedEvent.supersedesSourceSequence == previousEvent.sourceSequence &&
                    correctedEvent.supersedesSourceOffset == previousEvent.sourceOffset
            }
            val supersededPrevious = previous.blocks.filter { old ->
                corrections.any { correction -> isSuperseded(old, correction) }
            }
            val supersededIncoming = acceptedBoundBlocks.filter { old ->
                corrections.any { correction -> isSuperseded(old, correction) }
            }.toSet()
            val archiveWithoutSupersededVersions = if (supersededPrevious.isEmpty()) previous
                else previous.copy(blocks = previous.blocks - supersededPrevious.toSet())
            return archiveWithoutSupersededVersions.merge(
                parsed.copy(blocks = acceptedBoundBlocks.filterNot { it in supersededIncoming })
            )
        }
    }
}
