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
        .put("updated_at", updatedAt)
        .toString()

    fun toPromptText(): String = buildString {
        if (summary.isNotBlank()) appendLine("RESUMEN: $summary")
        appendList("PERSONAJES", characters)
        appendList("RELACIONES", relationships)
        appendList("HECHOS CANÓNICOS", facts)
        appendList("LUGARES", locations)
        appendList("TRAMAS PENDIENTES", openThreads)
        if (isBlank()) append("Todavía no existe memoria consolidada para esta historia.")
    }

    private fun StringBuilder.appendList(label: String, values: List<String>) {
        if (values.isNotEmpty()) {
            appendLine("$label:")
            values.forEach { appendLine("- $it") }
        }
    }

    companion object {
        fun fromJson(raw: String): StoryMemory? = runCatching {
            val json = JSONObject(raw)
            fun strings(key: String): List<String> {
                val array = json.optJSONArray(key) ?: JSONArray()
                return (0 until array.length()).mapNotNull { index ->
                    array.optString(index).trim().takeIf { it.isNotBlank() }
                }.take(40)
            }
            StoryMemory(
                summary = json.optString("summary", "").take(5000),
                characters = strings("characters"),
                relationships = strings("relationships"),
                facts = strings("facts"),
                locations = strings("locations"),
                openThreads = strings("open_threads"),
                updatedAt = json.optLong("updated_at", System.currentTimeMillis())
            )
        }.getOrNull()
    }
}
