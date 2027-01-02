package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Compact, per-story continuity memory maintained by the Orchestrator.
 * Lists contain short, atomic facts so they can be selectively reused in prompts.
 */
data class StoryMemory(
    val summary: String = "",
    val characters: List<String> = emptyList(),
    val relationships: List<String> = emptyList(),
    val facts: List<String> = emptyList(),
    val locations: List<String> = emptyList(),
    val openThreads: List<String> = emptyList(),
    val protagonistBackground: String = "",
    val protagonistBackgroundUnknowns: List<String> = emptyList(),
    val protagonistBackgroundHypotheses: List<String> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): String = JSONObject()
        .put("version", 1)
        .put("summary", summary)
        .put("characters", JSONArray(characters))
        .put("relationships", JSONArray(relationships))
        .put("facts", JSONArray(facts))
        .put("locations", JSONArray(locations))
        .put("open_threads", JSONArray(openThreads))
        .put("protagonist_background", protagonistBackground)
        .put("protagonist_background_unknowns", JSONArray(protagonistBackgroundUnknowns))
        .put("protagonist_background_hypotheses", JSONArray(protagonistBackgroundHypotheses))
        .put("updated_at", updatedAt)
        .toString()

    fun toPromptText(): String = buildString {
        if (summary.isNotBlank()) appendLine("RESUMEN: $summary")
        if (protagonistBackground.isNotBlank()) appendLine("TRASFONDO CONFIRMADO DEL PROTAGONISTA: $protagonistBackground")
        appendList("ASPECTOS DESCONOCIDOS DEL PASADO", protagonistBackgroundUnknowns)
        appendList("HIPÓTESIS NO CONFIRMADAS SOBRE EL PASADO", protagonistBackgroundHypotheses)
        appendList("PERSONAJES", characters)
        appendList("RELACIONES", relationships)
        appendList("HECHOS CANÓNICOS", facts)
        appendList("LUGARES", locations)
        appendList("TRAMAS PENDIENTES", openThreads)
        if (isBlank()) append("Todavía no existe memoria consolidada para esta historia.")
    }.take(1200)

    private fun StringBuilder.appendList(label: String, values: List<String>) {
        if (values.isNotEmpty()) {
            appendLine("$label:")
            values.forEach { appendLine("- $it") }
        }
    }

    companion object {
        /**
         * Strict parser for Orchestrator output. A syntactically valid but truncated
         * object such as "{}" must not be mistaken for a completed memory update,
         * otherwise the recovery cursor could skip an unprocessed batch.
         */
        internal fun fromOrchestratorJson(
            raw: String,
            sourceMessages: List<RecoveryMessage> = emptyList()
        ): StoryMemory? = runCatching {
            val objectText = OrchestratorJsonExtractor.extractSingleObject(raw)
                ?: error("El Orquestador no devolvió un único objeto JSON completo.")
            val json = JSONObject(objectText)
            val recognizedKeys = listOf(
                "summary", "protagonist_background", "characters", "relationships",
                "facts", "locations", "open_threads", "protagonist_background_unknowns",
                "protagonist_background_hypotheses", "character_developments", "memory_blocks"
            )
            require(recognizedKeys.any { json.has(it) }) {
                "La respuesta no contiene ningún campo de actualización reconocido."
            }
            // These two arrays form the compact Alpha102 contract. Requiring both
            // prevents a syntactically closed but prematurely truncated object from
            // being mistaken for a completed no-op and advancing the recovery cursor.
            require(json.optJSONArray("memory_blocks") != null) {
                "Falta la lista obligatoria memory_blocks."
            }
            require(json.optJSONArray("character_developments") != null) {
                "Falta la lista obligatoria character_developments."
            }

            // A private recovery batch cannot write into globally visible legacy
            // memory fields or unscoped personality proposals. Its memory blocks
            // must carry exactly the audience that authorized the source messages.
            val sourceScopes = sourceMessages.map { message ->
                message.privateReaders.map { it.trim().lowercase() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                    .toSet()
            }.distinct()
            require(sourceScopes.size <= 1) {
                "El lote de recuperación mezcla ámbitos de privacidad."
            }
            val privateAudience = sourceScopes.singleOrNull().orEmpty()
            if (privateAudience.isNotEmpty()) {
                val globalStringFields = listOf("summary", "protagonist_background")
                globalStringFields.forEach { key ->
                    require(!json.has(key) || json.optString(key).isBlank()) {
                        "Un lote privado no puede modificar memoria global ($key)."
                    }
                }
                val globalArrayFields = listOf(
                    "characters", "relationships", "facts", "locations", "open_threads",
                    "protagonist_background_unknowns", "protagonist_background_hypotheses"
                )
                globalArrayFields.forEach { key ->
                    require(!json.has(key) || json.optJSONArray(key)?.length() == 0) {
                        "Un lote privado no puede modificar memoria global ($key)."
                    }
                }
                require(json.optJSONArray("character_developments")?.length() == 0) {
                    "Un lote privado no puede emitir propuestas de personalidad sin ámbito de privacidad."
                }
                val privateBlocks = checkNotNull(json.optJSONArray("memory_blocks"))
                for (index in 0 until privateBlocks.length()) {
                    val block = privateBlocks.getJSONObject(index)
                    val readers = block.optJSONArray("known_by")
                        ?: error("Un bloque privado debe declarar known_by.")
                    val blockAudience = (0 until readers.length()).map { readerIndex ->
                        readers.getString(readerIndex).trim().lowercase()
                    }.filter { it.isNotBlank() }.distinct().toSet()
                    require(blockAudience == privateAudience) {
                        "Un bloque de memoria no conserva el ámbito privado de su lote."
                    }
                }
            }

            listOf("summary", "protagonist_background").forEach { key ->
                if (json.has(key)) require(json.opt(key) is String) {
                    "El campo $key debe ser texto."
                }
            }

            val simpleStringArrays = listOf(
                "characters", "relationships", "facts", "locations", "open_threads",
                "protagonist_background_unknowns", "protagonist_background_hypotheses"
            )
            simpleStringArrays.forEach { key ->
                if (json.has(key)) {
                    val array = json.optJSONArray(key)
                        ?: error("El campo $key debe ser una lista.")
                    require((0 until array.length()).all { array.opt(it) is String }) {
                        "La lista $key contiene elementos con tipos incorrectos."
                    }
                }
            }

            val developments = json.optJSONArray("character_developments") ?: JSONArray()
            require(developments.length() <= 1) {
                "El Orquestador no puede introducir más de una evolución por lote."
            }
            require((0 until developments.length()).all { index ->
                val item = developments.optJSONObject(index) ?: return@all false
                val target = item.optString("target")
                val change = item.optString("change")
                val evidence = item.optString("evidence")
                listOf("target", "change", "evidence").all { item.opt(it) is String } &&
                    target.isNotBlank() && target.length <= 48 &&
                    change.isNotBlank() && change.length <= 120 &&
                    evidence.isNotBlank() && evidence.length <= 120
            }) { "La evolución de personajes está incompleta o supera el presupuesto compacto." }

            val blocks = json.optJSONArray("memory_blocks") ?: JSONArray()
            require(blocks.length() <= 2) {
                "El Orquestador no puede introducir más de dos bloques por lote."
            }
            val allowedCategories = setOf(
                "world", "event", "chronology", "location", "plot", "protagonist",
                "character", "relationship", "secret", "knowledge"
            )
            require((0 until blocks.length()).all { index ->
                val item = blocks.optJSONObject(index) ?: return@all false
                val requiredBlockStrings = listOf("category", "owner", "title", "content", "confidence")
                val category = item.optString("category").trim().lowercase()
                val owner = item.optString("owner").trim()
                val title = item.optString("title").trim()
                val content = item.optString("content").trim()
                val confidence = item.optString("confidence").trim()
                val importance = item.opt("importance") as? Number
                val tags = item.optJSONArray("tags")
                val knownBy = item.optJSONArray("known_by")
                val locationHasTemporalFields = category == "location" &&
                    (item.has("world_event") ||
                        listOf("source_sequence", "event_state", "evidence", "scene_presence", "origin", "destination", "story_time")
                            .any { key -> item.has(key) })
                val temporalStringsValid = listOf("evidence", "event_state", "origin", "destination", "story_time", "scene_presence")
                    .all { key -> !item.has(key) || item.opt(key) is String }
                val temporalCategory = category in setOf("event", "chronology") || locationHasTemporalFields
                val worldEvent = if (temporalCategory) WorldEventRecord.fromOrchestratorFields(item) else null
                val boundWorldEvent = worldEvent?.let { event ->
                    sourceMessages.firstOrNull { it.sequence == event.sourceSequence }?.let(event::bindTo)
                }
                val temporalRecordValid = when {
                    category == "location" && !locationHasTemporalFields -> true
                    category == "location" -> owner.isNotBlank() &&
                        item.opt("source_sequence") is Number &&
                        item.opt("evidence") is String &&
                        item.opt("event_state") is String &&
                        item.opt("scene_presence") is String &&
                        temporalStringsValid &&
                        boundWorldEvent?.isValidForCategory(category, confidence) == true
                    category in setOf("event", "chronology") -> item.opt("source_sequence") is Number &&
                        item.opt("evidence") is String &&
                        item.opt("event_state") is String &&
                        temporalStringsValid &&
                        boundWorldEvent?.isValidForCategory(category, confidence) == true
                    else -> true
                }
                requiredBlockStrings.all { item.opt(it) is String } &&
                    category in allowedCategories &&
                    (category !in setOf("character", "relationship", "secret", "knowledge") || owner.isNotBlank()) &&
                    owner.length <= 48 &&
                    title.isNotBlank() && title.length <= 48 &&
                    content.isNotBlank() && content.length <= 160 &&
                    confidence in setOf("confirmed", "hypothesis", "unknown") &&
                    tags != null && tags.length() <= 4 &&
                    knownBy != null && knownBy.length() <= 4 &&
                    importance != null &&
                    importance.toDouble() % 1.0 == 0.0 &&
                    importance.toInt() in 1..5 &&
                    temporalRecordValid &&
                    (0 until tags.length()).all {
                        tags.opt(it) is String && (tags.optString(it).length <= 24)
                    } &&
                    (0 until knownBy.length()).all {
                        knownBy.opt(it) is String && (knownBy.optString(it).length <= 48)
                    }
            }) { "Los bloques de memoria contienen elementos incompletos, mal clasificados o mal formados." }

            fromJson(raw) ?: error("La memoria del Orquestador no se pudo interpretar.")
        }.getOrNull()

        fun fromJson(raw: String): StoryMemory? = runCatching {
            val objectText = OrchestratorJsonExtractor.extractSingleObject(raw)
                ?: error("La memoria persistida no contiene un único objeto JSON completo.")
            val json = JSONObject(objectText)
            fun strings(key: String): List<String> {
                val array = json.optJSONArray(key) ?: JSONArray()
                return (0 until array.length()).mapNotNull { index ->
                    array.optString(index).trim().takeIf { it.isNotBlank() }
                }.map { it.take(220) }.take(15)
            }
            StoryMemory(
                summary = json.optString("summary", "").take(1500),
                characters = strings("characters"),
                relationships = strings("relationships"),
                facts = strings("facts"),
                locations = strings("locations"),
                openThreads = strings("open_threads"),
                protagonistBackground = json.optString("protagonist_background", "").take(1200),
                protagonistBackgroundUnknowns = strings("protagonist_background_unknowns"),
                protagonistBackgroundHypotheses = strings("protagonist_background_hypotheses"),
                updatedAt = json.optLong("updated_at", System.currentTimeMillis())
            )
        }.getOrNull()
    }
}
