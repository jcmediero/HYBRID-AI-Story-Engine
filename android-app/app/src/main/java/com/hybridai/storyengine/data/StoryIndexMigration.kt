package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds the one-time ID migration from the parsed source index instead of re-encoding
 * decoded Story models. This keeps forward-compatible fields intact while applying
 * the existing deletion tombstones.
 *
 * The result is a normalized JSON representation, not a byte-exact copy of the source.
 */
internal object StoryIndexMigration {
    fun encodePreservingUnknownFields(
        source: JSONArray,
        migratedStories: List<Story>,
        deletedStoryIds: Set<String>
    ): String {
        require(source.length() == migratedStories.size) {
            "El índice original y las historias decodificadas no coinciden."
        }

        val migrated = JSONArray()
        for (index in 0 until source.length()) {
            val migratedId = migratedStories[index].id
            require(migratedId.isNotBlank()) {
                "La migración produjo un identificador vacío."
            }
            if (migratedId in deletedStoryIds) continue

            // Copy each parsed object before changing only its ID. Nested unknown fields
            // and future schema additions survive this migration.
            val record = JSONObject(source.getJSONObject(index).toString())
            record.put("id", migratedId)
            migrated.put(record)
        }
        return migrated.toString()
    }
}
