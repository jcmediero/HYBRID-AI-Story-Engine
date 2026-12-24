package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

/** Pure persisted-memory validation, separated from Android storage for direct JVM tests. */
internal object PersistedMemoryDecoder {
    private fun requireStoredArray(json: JSONObject, key: String): JSONArray? {
        if (!json.has(key)) return null
        return json.optJSONArray(key)
            ?: throw IllegalStateException("El campo $key de la memoria no es una lista válida.")
    }

    fun parseStoryMemory(raw: String): StoryMemory {
        val json = JSONObject(raw)
        val fields = listOf(
            "summary", "protagonist_background", "characters", "relationships",
            "facts", "locations", "open_threads", "protagonist_background_unknowns",
            "protagonist_background_hypotheses"
        )
        check(fields.any(json::has)) { "La memoria principal no contiene campos reconocibles." }
        listOf("summary", "protagonist_background").forEach { key ->
            if (json.has(key)) {
                val value = json.opt(key)
                check(value is String) { "El campo $key de la memoria no es texto válido." }
                val maxLength = if (key == "summary") 1500 else 1200
                check(value.length <= maxLength) {
                    "El campo $key supera el límite de lectura y no se truncará silenciosamente."
                }
            }
        }
        val parsed = StoryMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria principal de la historia no tiene un formato válido.")
        val parsedLists = mapOf(
            "characters" to parsed.characters,
            "relationships" to parsed.relationships,
            "facts" to parsed.facts,
            "locations" to parsed.locations,
            "open_threads" to parsed.openThreads,
            "protagonist_background_unknowns" to parsed.protagonistBackgroundUnknowns,
            "protagonist_background_hypotheses" to parsed.protagonistBackgroundHypotheses
        )
        parsedLists.forEach { (key, values) ->
            val array = requireStoredArray(json, key) ?: return@forEach
            check(array.length() <= 15) {
                "La lista $key supera el límite persistido y no se truncará silenciosamente."
            }
            check((0 until array.length()).all {
                val value = array.opt(it)
                value is String && value.isNotBlank() && value.length <= 220
            }) {
                "La lista $key contiene datos vacíos, demasiado largos o con formato incorrecto."
            }
            check(values.size == array.length()) {
                "La lista $key contiene elementos que no se pudieron recuperar."
            }
        }
        return parsed
    }

    fun parseSegmentedMemory(raw: String): SegmentedStoryMemory {
        val json = JSONObject(raw)
        val array = requireStoredArray(json, "blocks")
            ?: requireStoredArray(json, "memory_blocks")
            ?: throw IllegalStateException("La memoria segmentada no contiene su lista de bloques.")
        check(array.length() <= 500) {
            "La memoria segmentada supera el límite admitido y no se truncará durante la lectura."
        }
        check((0 until array.length()).all { index ->
            val item = array.optJSONObject(index) ?: return@all false
            val tags = requireStoredArray(item, "tags")
            val knownBy = requireStoredArray(item, "known_by")
            item.opt("title") is String && item.opt("content") is String &&
                item.optString("title").isNotBlank() && item.optString("content").isNotBlank() &&
                listOfNotNull(tags, knownBy).all { values ->
                    values.length() <= 24 &&
                        (0 until values.length()).all {
                            val value = values.opt(it)
                            value is String && value.isNotBlank()
                        } &&
                        (0 until values.length()).map { values.optString(it) }.distinct().size == values.length()
                } &&
                item.optString("category", "world").length <= 32 &&
                item.optString("owner").length <= 100 &&
                item.optString("title").length <= 160 &&
                item.optString("content").length <= 30000 &&
                item.optString("confidence", "confirmed").length <= 24
        }) {
            "La memoria segmentada contiene bloques o metadatos incompletos."
        }
        val parsed = SegmentedStoryMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria segmentada de la historia no tiene un formato válido.")
        check(parsed.blocks.size == array.length()) {
            "La memoria segmentada contiene bloques que no se pudieron recuperar íntegramente."
        }
        return parsed
    }

    fun parseNarrativeMemory(raw: String): NarrativeMemory {
        val json = JSONObject(raw)
        val array = requireStoredArray(json, "characters")
            ?: throw IllegalStateException("La memoria narrativa no contiene su lista de personajes.")
        check(array.length() <= 24) {
            "La memoria narrativa supera el límite persistido y no se truncarán identidades."
        }
        check((0 until array.length()).all { index ->
            val item = array.optJSONObject(index) ?: return@all false
            val aliases = requireStoredArray(item, "aliases")
            val optionalStringsValid = listOf("relationship", "confidence", "evidence").all { key ->
                !item.has(key) || item.opt(key) is String
            }
            item.opt("name") is String && item.optString("name").isNotBlank() &&
                item.optString("name").length <= 50 &&
                item.optString("relationship").length <= 50 &&
                item.optString("confidence", "confirmed").length <= 20 &&
                item.optString("evidence").length <= 160 &&
                optionalStringsValid &&
                (aliases == null || (
                    aliases.length() <= 8 &&
                        (0 until aliases.length()).all {
                            val value = aliases.opt(it)
                            value is String && value.isNotBlank()
                        } &&
                        (0 until aliases.length()).map { aliases.optString(it) }.distinct().size == aliases.length()
                ))
        }) {
            "La memoria narrativa contiene identidades o alias incompletos."
        }
        val parsed = NarrativeMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria narrativa de la historia no tiene un formato válido.")
        check(parsed.characters.size == array.length()) {
            "La memoria narrativa contiene identidades que no se pudieron recuperar."
        }
        return parsed
    }

    fun parsePersonalityMemory(raw: String): CharacterPersonalityMemory {
        val json = JSONObject(raw)
        val directives = requireStoredArray(json, "directives")
        val evolutions = requireStoredArray(json, "evolution")
        check(directives != null || evolutions != null) {
            "La memoria de personalidad no contiene listas reconocibles."
        }
        check((directives?.length() ?: 0) <= 24 && (evolutions?.length() ?: 0) <= 32) {
            "La memoria de personalidad supera los límites persistidos y no se truncará silenciosamente."
        }
        check((0 until (directives?.length() ?: 0)).all { index ->
            val item = directives!!.optJSONObject(index) ?: return@all false
            listOf("target", "instruction").all { item.opt(it) is String } &&
                item.optString("target").isNotBlank() && item.optString("target").length <= 50 &&
                item.optString("instruction").isNotBlank() && item.optString("instruction").length <= 500
        }) { "La memoria de personalidad contiene directivas incompletas." }
        check((0 until (evolutions?.length() ?: 0)).all { index ->
            val item = evolutions!!.optJSONObject(index) ?: return@all false
            listOf("target", "change", "evidence").all { item.opt(it) is String } &&
                item.optString("target").isNotBlank() && item.optString("target").length <= 50 &&
                item.optString("change").isNotBlank() && item.optString("change").length <= 240 &&
                item.optString("evidence").isNotBlank() && item.optString("evidence").length <= 360 &&
                item.optString("status", "proposed") in setOf("proposed", "active", "rejected")
        }) { "La memoria de personalidad contiene evoluciones incompletas." }
        val parsed = CharacterPersonalityMemory.fromJson(raw)
            ?: throw IllegalStateException("La memoria de personalidad de la historia no tiene un formato válido.")
        check(parsed.directives.size == (directives?.length() ?: 0) &&
            parsed.evolution.size == (evolutions?.length() ?: 0)) {
            "La memoria de personalidad contiene elementos que no se pudieron recuperar."
        }
        return parsed
    }

}
