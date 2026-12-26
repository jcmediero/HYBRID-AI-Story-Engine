package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class PersistedStoryDecodeResult(
    val stories: List<Story>,
    val requiresIdMigration: Boolean
)

/**
 * Strict decoder for the encrypted persisted story index.
 *
 * Missing/null optional fields retain their legacy defaults, but present values
 * must have the expected JSON type. This prevents optString() coercion from
 * turning damaged objects, arrays, numbers or booleans into plausible strings.
 */
internal object PersistedStoryDecoder {
    private fun requiredString(item: JSONObject, field: String, index: Int): String {
        require(item.has(field) && !item.isNull(field)) {
            "Falta el campo obligatorio '$field' en la historia $index."
        }
        val value = item.get(field)
        require(value is String) {
            "Tipo inválido para '$field' en la historia $index."
        }
        return value
    }

    private fun optionalString(
        item: JSONObject,
        field: String,
        defaultValue: String,
        index: Int
    ): String {
        if (!item.has(field) || item.isNull(field)) return defaultValue
        val value = item.get(field)
        require(value is String) {
            "Tipo inválido para '$field' en la historia $index."
        }
        return value
    }

    fun decode(
        array: JSONArray,
        generateMissingIds: Boolean = true
    ): PersistedStoryDecodeResult {
        var requiresIdMigration = false
        val seenIds = mutableSetOf<String>()
        val stories = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val storedId = optionalString(item, "id", "", index)
            val id = storedId.ifBlank {
                requiresIdMigration = true
                if (generateMissingIds) UUID.randomUUID().toString() else ""
            }
            // Blank IDs are migration placeholders when generation is disabled.
            // They are not persisted identities and must not collide with one another.
            if (id.isNotBlank()) {
                require(seenIds.add(id)) {
                    "Identificador de historia duplicado: $id."
                }
            }
            val characters = if (!item.has("characters") || item.isNull("characters")) {
                emptyList()
            } else {
                StoryCharacterJson.decodeStrict(item.getJSONArray("characters"))
            }
            Story(
                title = requiredString(item, "title", index),
                premise = optionalString(item, "premise", "", index),
                id = id,
                characterName = optionalString(item, "characterName", "", index),
                characterDescription = optionalString(item, "characterDescription", "", index),
                characterBackground = optionalString(item, "characterBackground", "", index),
                storyline = optionalString(item, "storyline", "", index),
                narratorStyleProfile = optionalString(item, "narratorStyleProfile", "balanced", index),
                narratorTone = optionalString(item, "narratorTone", "neutral", index),
                narratorIntensity = optionalString(item, "narratorIntensity", "balanced", index),
                narratorPresenceMode = optionalString(item, "narratorPresenceMode", "invisible", index),
                narratorPresencePersona = optionalString(item, "narratorPresencePersona", "neutral", index),
                narratorFourthWall = optionalString(item, "narratorFourthWall", "never", index),
                narratorCharacterName = optionalString(item, "narratorCharacterName", "", index),
                narratorCharacterDescription = optionalString(item, "narratorCharacterDescription", "", index),
                characters = characters
            )
        }
        return PersistedStoryDecodeResult(stories, requiresIdMigration)
    }
}
