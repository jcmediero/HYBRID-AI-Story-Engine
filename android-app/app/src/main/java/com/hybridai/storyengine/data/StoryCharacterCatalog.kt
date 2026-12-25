package com.hybridai.storyengine.data

import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Pure, deterministic catalog operations for characters owned by one story. */
internal object StoryCharacterCatalog {
    enum class Rejection {
        INVALID_ID,
        BLANK_NAME,
        NAME_OR_ALIAS_ALREADY_CLAIMED
    }

    data class UpdateResult(
        val story: Story?,
        val rejection: Rejection? = null
    ) {
        val accepted: Boolean get() = story != null && rejection == null
    }

    fun normalizeName(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")

    /** Matches the legacy speaker-ID algorithm so catalog adoption does not orphan existing dialogue. */
    fun initialId(storyId: String, name: String): String {
        val key = normalizeName(name)
        require(key.isNotBlank()) { "El nombre del personaje no puede estar vacío." }
        return UUID.nameUUIDFromBytes(
            "$storyId|character:$key".toByteArray(StandardCharsets.UTF_8)
        ).toString()
    }

    fun create(
        storyId: String,
        name: String,
        description: String = "",
        background: String = ""
    ): StoryCharacter? {
        val cleanName = name.trim()
        if (normalizeName(cleanName).isBlank()) return null
        return StoryCharacter(
            id = initialId(storyId, cleanName),
            name = cleanName,
            description = description.trim(),
            background = background.trim()
        )
    }

    /**
     * Resolves the stable identity for a speaker that is not currently in the catalog.
     * Keep the legacy name-derived ID whenever it is unclaimed. If a character still
     * owns that ID after a rename, derive a separate deterministic ID for the new
     * unclaimed speaker. This same resolver is used by parsing and catalog registration
     * so registering the speaker never changes the identity already used in chat.
     */
    fun unregisteredSpeakerId(story: Story, name: String): String {
        val key = normalizeName(name)
        require(key.isNotBlank()) { "El nombre del personaje no puede estar vacío." }
        val legacyId = initialId(story.id, name)
        val occupiedIds = story.characters.mapTo(mutableSetOf()) { it.id }
        if (legacyId !in occupiedIds) return legacyId

        var suffix = 0
        while (true) {
            val identityKey = if (suffix == 0) key else "$key:$suffix"
            val candidate = UUID.nameUUIDFromBytes(
                (story.id + "|character-unregistered:" + identityKey).toByteArray(StandardCharsets.UTF_8)
            ).toString()
            if (candidate !in occupiedIds) return candidate
            suffix++
        }
    }

    /**
     * Creates a new catalog entry using exactly the same identity resolver as dialogue
     * parsing. Name/alias ownership is still validated by upsert before persistence.
     */
    fun createNew(
        story: Story,
        name: String,
        description: String = "",
        background: String = ""
    ): StoryCharacter? {
        val cleanName = name.trim()
        if (normalizeName(cleanName).isBlank()) return null
        return StoryCharacter(
            id = unregisteredSpeakerId(story, cleanName),
            name = cleanName,
            description = description.trim(),
            background = background.trim()
        )
    }

    /**
     * Upsert preserves the existing ID. A renamed canonical name is retained as an alias,
     * so historical speaker references continue resolving to the same character.
     */
    fun upsert(story: Story, candidate: StoryCharacter): UpdateResult {
        if (candidate.id.isBlank()) return UpdateResult(null, Rejection.INVALID_ID)
        val cleanName = candidate.name.trim()
        val normalizedName = normalizeName(cleanName)
        if (normalizedName.isBlank()) return UpdateResult(null, Rejection.BLANK_NAME)
        val existing = story.characters.firstOrNull { it.id == candidate.id }
        val aliases = buildList {
            candidate.aliases.map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
            if (existing != null && normalizeName(existing.name) != normalizedName) add(existing.name)
        }.distinctBy(::normalizeName)
            .filter { normalizeName(it) != normalizedName }

        val proposedKeys = (listOf(cleanName) + aliases).map(::normalizeName).toSet()
        val collision = story.characters
            .filterNot { it.id == candidate.id }
            .any { other ->
                (listOf(other.name) + other.aliases).map(::normalizeName).any { it in proposedKeys }
            }
        if (collision) return UpdateResult(null, Rejection.NAME_OR_ALIAS_ALREADY_CLAIMED)

        val saved = candidate.copy(
            name = cleanName,
            aliases = aliases,
            description = candidate.description.trim(),
            background = candidate.background.trim(),
            portraitRef = candidate.portraitRef.trim()
        )
        val updated = if (existing == null) {
            story.copy(characters = story.characters + saved)
        } else {
            story.copy(characters = story.characters.map { if (it.id == candidate.id) saved else it })
        }
        return UpdateResult(updated)
    }

    fun remove(story: Story, characterId: String): Story =
        story.copy(characters = story.characters.filterNot { it.id == characterId })

    fun resolveId(story: Story, speakerName: String): String? {
        val key = normalizeName(speakerName)
        if (key.isBlank()) return null
        return story.characters.firstOrNull { character ->
            normalizeName(character.name) == key ||
                character.aliases.any { normalizeName(it) == key }
        }?.id
    }

    /** Resolve an alias or legacy speaker label to the exact canonical display name. */
    fun resolveCanonicalName(story: Story, speakerName: String): String? {
        val key = normalizeName(speakerName)
        if (key.isBlank()) return null
        return story.characters.firstOrNull { character ->
            normalizeName(character.name) == key ||
                character.aliases.any { normalizeName(it) == key }
        }?.name
    }

    /**
     * Adds canonical names for catalog aliases explicitly mentioned in the scene.
     * Scene-memory authorization uses canonical owner/knownBy names, so this lets
     * an alias resolve to the same character without weakening private-memory rules.
     */
    fun includeCanonicalNamesForMentionedAliases(story: Story, sceneText: String): String {
        val normalizedText = normalizeName(sceneText)
        val resolved = story.characters.filter { character ->
            character.aliases.any { alias ->
                val key = normalizeName(alias)
                key.isNotBlank() && Regex(
                    "(?<![\\p{L}\\p{N}])" + Regex.escape(key) + "(?![\\p{L}\\p{N}])"
                ).containsMatchIn(normalizedText)
            }
        }.map { it.name }.distinct()
        return if (resolved.isEmpty()) sceneText else sceneText + "\n" + resolved.joinToString(" ")
    }
}


/** Backward-compatible JSON codec for the encrypted story record. */
internal object StoryCharacterJson {
    fun encode(characters: List<StoryCharacter>): JSONArray = JSONArray().apply {
        characters.forEach { character ->
            put(JSONObject()
                .put("id", character.id)
                .put("name", character.name)
                .put("aliases", JSONArray(character.aliases))
                .put("description", character.description)
                .put("background", character.background)
                .put("portraitRef", character.portraitRef))
        }
    }


    private fun strictOptionalString(item: JSONObject, field: String, index: Int): String {
        if (!item.has(field) || item.isNull(field)) return ""
        val value = item.get(field)
        require(value is String) { "Campo $field inválido en el personaje $index." }
        return value
    }

    /** Strict decoder for persisted story records: malformed entries must not vanish silently. */
    fun decodeStrict(array: JSONArray): List<StoryCharacter> {
        val decoded = mutableListOf<StoryCharacter>()
        val seenIds = mutableSetOf<String>()
        val claimedNames = mutableSetOf<String>()
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            val rawId = item.get("id")
            require(rawId is String) { "Tipo inválido para el identificador del personaje $index." }
            val id = rawId.trim()
            val rawName = item.get("name")
            require(rawName is String) { "Tipo inválido para el nombre del personaje $index." }
            val name = rawName.trim()
            require(id.isNotBlank()) { "Personaje $index sin identificador." }
            require(name.isNotBlank()) { "Personaje $index sin nombre." }
            require(seenIds.add(id)) { "Identificador de personaje duplicado: $id." }

            val aliases = if (!item.has("aliases") || item.isNull("aliases")) {
                emptyList()
            } else {
                val aliasArray = item.getJSONArray("aliases")
                (0 until aliasArray.length()).map { aliasIndex ->
                    val rawAlias = aliasArray.get(aliasIndex)
                    require(rawAlias is String) {
                        "Tipo inválido para un alias del personaje $id."
                    }
                    rawAlias.trim().also { alias ->
                        require(alias.isNotBlank()) { "Alias vacío en el personaje $id." }
                    }
                }
            }
            val normalizedAliases = aliases.map { StoryCharacterCatalog.normalizeName(it) }
            require(normalizedAliases.distinct().size == normalizedAliases.size) {
                "Alias duplicado en el personaje $id."
            }
            val keys = (listOf(name) + aliases).map { StoryCharacterCatalog.normalizeName(it) }.distinct()
            require(keys.none { it.isBlank() || it in claimedNames }) {
                "Nombre o alias duplicado en el registro del personaje $id."
            }
            claimedNames.addAll(keys)
            decoded += StoryCharacter(
                id = id,
                name = name,
                aliases = aliases.filter {
                    StoryCharacterCatalog.normalizeName(it) != StoryCharacterCatalog.normalizeName(name)
                },
                description = strictOptionalString(item, "description", index),
                background = strictOptionalString(item, "background", index),
                portraitRef = strictOptionalString(item, "portraitRef", index)
            )
        }
        return decoded
    }

    fun decode(array: JSONArray?): List<StoryCharacter> {
        if (array == null) return emptyList()
        val decoded = mutableListOf<StoryCharacter>()
        val seenIds = mutableSetOf<String>()
        val claimedNames = mutableSetOf<String>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id", "").trim()
            val name = item.optString("name", "").trim()
            if (id.isBlank() || name.isBlank() || id in seenIds) continue
            val aliases = item.optJSONArray("aliases")?.let { aliasArray ->
                (0 until aliasArray.length()).map { aliasArray.optString(it).trim() }
                    .filter { it.isNotBlank() }
                    .distinctBy { StoryCharacterCatalog.normalizeName(it) }
            } ?: emptyList()
            val keys = (listOf(name) + aliases)
                .map { StoryCharacterCatalog.normalizeName(it) }
                .distinct()
            if (keys.any { it.isBlank() || it in claimedNames }) continue
            seenIds += id
            claimedNames += keys
            decoded += StoryCharacter(
                id = id,
                name = name,
                aliases = aliases.filter {
                    StoryCharacterCatalog.normalizeName(it) != StoryCharacterCatalog.normalizeName(name)
                },
                description = item.optString("description", ""),
                background = item.optString("background", ""),
                portraitRef = item.optString("portraitRef", "")
            )
        }
        return decoded
    }
}
