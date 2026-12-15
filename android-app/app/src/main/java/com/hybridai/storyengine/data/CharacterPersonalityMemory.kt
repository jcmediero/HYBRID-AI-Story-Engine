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

    /**
     * Reads only explicit parenthetical directions. Character resolution prefers
     * known names and aliases, longest first, so "mi hermana" cannot be mistaken
     * for the target "mi" and ambiguous resets never guess a character.
     */
    fun applyParentheticalText(text: String, identities: NarrativeMemory): CharacterPersonalityMemory {
        val updated = directives.toMutableList()
        val parenthetical = Regex("""\(([^()]{3,500})\)""")
            .findAll(text)
            .map { it.groupValues[1].trim() }

        val personalityTerms = Regex(
            """(?iu)personalidad|carácter|caracter|temperamento|bromist|sarcástic|sarcastic|desconfi|reservad|protector|cariños|solemn|cotidian|extrovert|introvert|frí[oa]|distante|afectuos|impacient|sentido del humor|forma de hablar|manera de hablar|confianz|tímid|impulsiv|paciente|amable|seri[oa]|voz|expresiv|direct[oa]|seca|seco|irónic|ironic|optimist|pesimist|educad|groser|hablador|callad|dulce|arisc|despreocupad|ansios|valiente|miedos[oa]|orgullos|humild"""
        )
        val resetTerms = Regex(
            """(?iu)recupera|restablece|vuelve\s+a|recobra|elimina.{0,30}(?:cambio|modificación)|quita.{0,30}(?:cambio|modificación)"""
        )

        for (instruction in parenthetical) {
            val isReset = resetTerms.containsMatchIn(instruction)
            val targetText = removeTargetPrefix(instruction, isReset)
            var target = resolveTarget(targetText, identities)

            if (target.isBlank() && isReset) {
                val knownTargets = updated.map { it.target }.distinct()
                if (knownTargets.size == 1) target = knownTargets.single()
            }
            if (target.isBlank()) continue

            if (isReset) {
                updated.removeAll { it.target.equals(target, ignoreCase = true) }
                continue
            }
            if (!personalityTerms.containsMatchIn(instruction)) continue

            updated += CharacterPersonalityDirective(
                target = target,
                instruction = instruction.take(500)
            )
        }
        return copy(directives = updated.takeLast(24))
    }

    private fun removeTargetPrefix(instruction: String, isReset: Boolean): String {
        val prefixes = if (isReset) {
            listOf(
                Regex("""(?iu)^(?:recupera|restablece|recobra)\s+la\s+personalidad\s+(?:original|anterior)(?:\s+de\s+)?"""),
                Regex("""(?iu)^vuelve\s+a\s+la\s+personalidad\s+(?:original|anterior)(?:\s+de\s+)?"""),
                Regex("""(?iu)^recupera\s+"""),
                Regex("""(?iu)^restablece\s+"""),
                Regex("""(?iu)^vuelve\s+a\s+"""),
                Regex("""(?iu)^recobra\s+"""),
                Regex("""(?iu)^(?:elimina|quita)\s+(?:el\s+)?(?:cambio|modificación)\s+(?:de\s+)?""")
            )        } else {
            listOf(
                Regex("""(?iu)^haz\s+que\s+"""),
                Regex("""(?iu)^quiero\s+que\s+"""),
                Regex("""(?iu)^a\s+partir\s+de\s+ahora[, ]*"""),
                Regex("""(?iu)^desde\s+ahora[, ]*"""),
                Regex("""(?iu)^modifica\s+(?:la\s+personalidad\s+de\s+)?"""),
                Regex("""(?iu)^cambia\s+(?:la\s+personalidad\s+de\s+)?""")
            )
        }
        var remainder = instruction.trim()
        for (prefix in prefixes) {
            if (prefix.containsMatchIn(remainder)) {
                remainder = prefix.replaceFirst(remainder, "").trim()
                break
            }
        }
        return remainder.trimStart(',', ':', ' ')
    }

    private fun resolveTarget(targetText: String, identities: NarrativeMemory): String {
        val candidate = targetText.trim().trimStart(',', ':')
        if (candidate.isBlank()) return ""

        val knownReferences = identities.characters
            .filter { it.confidence.equals("confirmed", ignoreCase = true) }
            .flatMap { character ->
                (listOf(character.name) + character.aliases).map { reference ->
                    reference.trim() to character.name
                }
            }.filter { it.first.isNotBlank() }
            .sortedByDescending { it.first.length }

        for ((reference, canonicalName) in knownReferences) {
            if (candidate.startsWith(reference, ignoreCase = true)) {
                val next = candidate.getOrNull(reference.length)
                if (next == null || !next.isLetterOrDigit()) return canonicalName
            }
        }

        // Never create a persistent personality override for an unconfirmed identity.
        return ""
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
