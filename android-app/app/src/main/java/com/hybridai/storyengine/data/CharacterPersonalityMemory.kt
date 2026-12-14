package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class CharacterPersonalityDirective(
    val id: String = UUID.randomUUID().toString(),
    val target: String,
    val instruction: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class CharacterPersonalityMemory(
    val directives: List<CharacterPersonalityDirective> = emptyList()
) {
    fun toJson(): String = JSONObject().put("version", 1).put(
        "directives",
        JSONArray().apply {
            directives.forEach { directive ->
                put(JSONObject()
                    .put("id", directive.id)
                    .put("target", directive.target)
                    .put("instruction", directive.instruction)
                    .put("timestamp", directive.timestamp))
            }
        }
    ).toString()

    fun toPromptText(): String {
        if (directives.isEmpty()) return "No hay modificaciones manuales de personalidad activas."
        return buildString {
            appendLine("DIRECCIÓN MANUAL Y PERSISTENTE DE PERSONALIDAD:")
            directives.takeLast(16).forEach {
                appendLine("- Personaje: ${it.target}. Instrucción vigente del jugador: ${it.instruction}")
            }
            append("Estas indicaciones son cambios canónicos acumulativos: aplica solo los rasgos indicados, conserva los demás y no anuncies los cambios dentro de la ficción. ")
            append("Si una instrucción posterior revierte un rasgo concreto, prevalece la más reciente para ese rasgo. ")
            append("No apliques estas modificaciones al protagonista ni a otro personaje.")
        }.take(1800)
    }

    fun applyParentheticalText(text: String, identities: NarrativeMemory): CharacterPersonalityMemory {
        val updated = directives.toMutableList()
        val parenthetical = Regex("""\(([^()]{3,500})\)""").findAll(text).map { it.groupValues[1].trim() }
        val personalityTerms = Regex(
            """(?iu)personalidad|carácter|caracter|temperamento|bromista|sarcas|desconfi|reservad|protector|cariños|solemn|cotidian|extrovert|introvert|frío|fria|distante|afectuos|impacient|sentido del humor|forma de hablar|manera de hablar|confianz|tímid|impulsiv|paciente|amable|serio|seria|voz|expresiv|directo|seca|seco|menos\s+|más\s+"""
        )
        val targetPattern = Regex(
            """(?iu)^(?:recupera(?:\\s+la\\s+personalidad\\s+(?:original|anterior)\\s+de)?\\s+|restablece(?:\\s+la\\s+personalidad\\s+(?:original|anterior)\\s+de)?\\s+|haz que|quiero que|a partir de ahora[, ]*|desde ahora[, ]*|modifica(?:\s+la\s+personalidad\s+de)?\s*)(?:mi\s+)?([\p{L}][\p{L}'-]{1,35}|(?:mi\s+)?(?:hermana|hermano|madre|padre|pareja|amiga|amigo|personaje))\b"""
        )
        for (instruction in parenthetical) {
            val isReset = Regex("""(?iu)(recupera|restablece|vuelve a|recobra).{0,45}(personalidad|carácter|caracter|como era antes|original|anterior)|elimina.{0,30}(cambio|modificación)""")
                .containsMatchIn(instruction)
            val targetMatch = targetPattern.find(instruction)
            var rawTarget = targetMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
            if (rawTarget.isBlank() && isReset) {
                val knownTargets = updated.map { it.target }.distinct()
                if (knownTargets.size == 1) rawTarget = knownTargets.single()
            }
            if (rawTarget.isBlank()) continue
            val known = identities.characters.firstOrNull { character ->
                character.name.equals(rawTarget, true) ||
                    character.aliases.any { it.equals(rawTarget, true) || it.equals("mi $rawTarget", true) }
            }
            val target = known?.name ?: rawTarget
            if (isReset) {
                updated.removeAll { it.target.equals(target, true) }
                continue
            }
            if (!personalityTerms.containsMatchIn(instruction)) continue
            updated += CharacterPersonalityDirective(target = target, instruction = instruction.take(500))
        }
        return copy(directives = updated.takeLast(24))
    }

    companion object {
        fun fromJson(raw: String): CharacterPersonalityMemory? = runCatching {
            val json = JSONObject(raw)
            val array = json.optJSONArray("directives") ?: JSONArray()
            CharacterPersonalityMemory(
                directives = (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    val target = item.optString("target").trim()
                    val instruction = item.optString("instruction").trim()
                    if (target.isBlank() || instruction.isBlank()) return@mapNotNull null
                    CharacterPersonalityDirective(
                        id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                        target = target.take(50),
                        instruction = instruction.take(500),
                        timestamp = item.optLong("timestamp", System.currentTimeMillis())
                    )
                }.takeLast(24)
            )
        }.getOrNull()
    }
}
