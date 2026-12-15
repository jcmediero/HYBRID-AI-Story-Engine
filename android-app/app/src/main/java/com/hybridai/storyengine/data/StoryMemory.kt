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
        fun fromOrchestratorJson(raw: String): StoryMemory? = runCatching {
            val start = raw.indexOf("{")
            val end = raw.lastIndexOf("}")
            require(start >= 0 && end > start) { "El Orquestador no devolvió un objeto JSON." }
            val json = JSONObject(raw.substring(start, end + 1))
            val requiredStrings = listOf("summary", "protagonist_background")
            val requiredArrays = listOf(
                "characters", "relationships", "facts", "locations", "open_threads",
                "protagonist_background_unknowns", "protagonist_background_hypotheses",
                "character_developments", "memory_blocks"
            )
            require(requiredStrings.all { json.has(it) && !json.isNull(it) })
            require(requiredArrays.all { json.optJSONArray(it) != null })
            fromJson(raw) ?: error("La memoria del Orquestador no se pudo interpretar.")
        }.getOrNull()

        fun fromJson(raw: String): StoryMemory? = runCatching {
            val start = raw.indexOf("{")
            val end = raw.lastIndexOf("}")
            require(start >= 0 && end > start) { "El Orquestador no devolvió un objeto JSON." }
            val json = JSONObject(raw.substring(start, end + 1))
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
