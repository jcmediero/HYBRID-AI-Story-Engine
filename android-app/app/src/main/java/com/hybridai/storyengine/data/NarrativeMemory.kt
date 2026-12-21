package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight, local identity memory. It records only relationships explicitly
 * stated by the player; ambiguous pronouns and descriptions are left unresolved.
 */
data class CharacterIdentity(
    val name: String,
    val aliases: List<String> = emptyList(),
    val relationshipToProtagonist: String = "",
    val confidence: String = "confirmed",
    val evidence: String = ""
)

data class NarrativeMemory(
    val characters: List<CharacterIdentity> = emptyList(),
    /** Explicit player corrections that two named entities are not the same person. */
    val identityCorrections: List<String> = emptyList()
) {
    fun toJson(): String = JSONObject()
        .put("version", 2)
        .put("identityCorrections", JSONArray(identityCorrections.takeLast(12)))
        .put("characters", JSONArray().apply {
            characters.forEach { character ->
                put(JSONObject()
                    .put("name", character.name)
                    .put("aliases", JSONArray(character.aliases))
                    .put("relationship", character.relationshipToProtagonist)
                    .put("confidence", character.confidence)
                    .put("evidence", character.evidence))
            }
        }).toString()

    fun toPromptText(): String {
        if (characters.isEmpty() && identityCorrections.isEmpty()) return "No hay identidades secundarias confirmadas todavía."
        val confirmed = characters.filter { it.confidence.equals("confirmed", ignoreCase = true) }
        val uncertain = characters.filterNot { it.confidence.equals("confirmed", ignoreCase = true) }
        return buildString {
            if (confirmed.isNotEmpty()) {
                appendLine("IDENTIDADES CONFIRMADAS:")
                confirmed.take(24).forEach { character ->
                    append("- ${character.name}")
                    if (character.aliases.isNotEmpty()) append(" | referencias confirmadas: ${character.aliases.joinToString(", ")}")
                    if (character.relationshipToProtagonist.isNotBlank()) append(" | relación confirmada: ${character.relationshipToProtagonist}")
                    appendLine()
                }
            }
            if (uncertain.isNotEmpty()) {
                appendLine("IDENTIDADES O RELACIONES AÚN NO CONFIRMADAS:")
                uncertain.take(12).forEach { character ->
                    appendLine("- Posible identidad: ${character.name}; relación propuesta: ${character.relationshipToProtagonist.ifBlank { "desconocida" }}; certeza: ${character.confidence}.")
                }
                append("No uses estos nombres como alias, parentescos ni identidades establecidos. No los presentes como hechos ni permitas que una sospecha resuelva una pregunta pendiente. ")
            }
            if (identityCorrections.isNotEmpty()) {
                appendLine()
                appendLine("DISTINCIONES DE IDENTIDAD CONFIRMADAS POR EL JUGADOR:")
                identityCorrections.takeLast(12).forEach { appendLine("- $it") }
                append("Estas distinciones son obligatorias: no fusiones, intercambies ni atribuyas acciones, diálogos o recuerdos de una persona a la otra.")
            }
            append("Solo las identidades de la sección confirmada pueden utilizarse como equivalencias. No confundas secundarios con el protagonista y no resuelvas pronombres o descripciones ambiguas sin pruebas.")
        }.take(1200)
    }
    /** Adds only clear first-person family/social identity statements from player text. */
    fun learnFromPlayerText(text: String, contextText: String = ""): NarrativeMemory {
        if (text.isBlank()) return this
        val updated = characters.toMutableList()
        val patterns = listOf(
            Regex("""(?i:\bmi\s+)(hermana|hermano|madre|padre|hija|hijo|prima|primo|abuela|abuelo|esposa|esposo|pareja|amiga|amigo)(?i:\s+(?:se llama|llamada|llamado|es)\s+)([\p{Lu}][\p{L}'-]{1,30})"""),
            Regex("""([\p{Lu}][\p{L}'-]{1,30})(?i:\s+es\s+mi\s+)(hermana|hermano|madre|padre|hija|hijo|prima|primo|abuela|abuelo|esposa|esposo|pareja|amiga|amigo)\b"""),
            Regex("""(?i:\bmi\s+)(hermana|hermano|madre|padre|hija|hijo|prima|primo|abuela|abuelo|esposa|esposo|pareja|amiga|amigo)(?i:,?\s+)([\p{Lu}][\p{L}'-]{1,30})\b""")
        )
        patterns.forEachIndexed { index, regex ->
            regex.findAll(text).forEach { match ->
                val relation = if (index == 1) match.groupValues[2] else match.groupValues[1]
                val name = if (index == 1) match.groupValues[1] else match.groupValues[2]
                val normalizedName = name.trim()
                val aliases = listOf("mi ${relation.lowercase()}", relation.lowercase())
                val existingIndex = updated.indexOfFirst { it.name.equals(normalizedName, ignoreCase = true) }
                if (existingIndex >= 0) {
                    val old = updated[existingIndex]
                    updated[existingIndex] = old.copy(
                        aliases = (old.aliases + aliases).distinct().take(8),
                        relationshipToProtagonist = relation.lowercase(),
                        confidence = "confirmed",
                        evidence = match.value.take(160)
                    )
                } else {
                    updated.add(CharacterIdentity(
                        name = normalizedName,
                        aliases = aliases,
                        relationshipToProtagonist = relation.lowercase(),
                        confidence = "confirmed",
                        evidence = match.value.take(160)
                    ))
                }
            }
        }
        // If the player supplies a name indirectly ("se llama Elena"), link it only
        // when recent context contains exactly one plausible relationship category.
        val contextualRelations = listOf(
            "hermana", "hermano", "madre", "padre", "hija", "hijo", "prima", "primo",
            "abuela", "abuelo", "esposa", "esposo", "pareja", "amiga", "amigo"
        ).filter { relation ->
            Regex("""(?iu)\b${relation}\b""").containsMatchIn(contextText)
        }.distinct()
        val contextualName = Regex(
            """(?i:\b(?:se llama|llamada|llamado|es)\s+)([\p{Lu}][\p{L}'-]{1,30})"""
        ).find(text)?.groupValues?.getOrNull(1)
        if (contextualRelations.size == 1 && !contextualName.isNullOrBlank() &&
            updated.none { it.name.equals(contextualName, ignoreCase = true) && it.confidence == "confirmed" }) {
            val relation = contextualRelations.single()
            val name = contextualName.trim()
            val existingIndex = updated.indexOfFirst { it.name.equals(name, ignoreCase = true) }
            val old = updated.getOrNull(existingIndex)
            val identity = CharacterIdentity(
                name = name,
                aliases = (old?.aliases.orEmpty() + listOf("mi $relation", relation)).distinct().take(8),
                relationshipToProtagonist = relation,
                confidence = "probable",
                evidence = "Identidad deducida por contexto: ${text.take(100)}"
            )
            if (existingIndex >= 0) updated[existingIndex] = identity else updated.add(identity)
        }
        // Accept only an explicit, compact correction that names both entities.
        // This records a distinction, never an alias or an automatic character merge.
        val distinctionPattern = Regex(
            """(?iu)\${token}([\${token}{L}][\${token}{L}'-]{1,30})\${token}+es\${token}+((?:el|la|un|una)\${token}+[\${token}{L}][\${token}{L}' -]{1,35})\${token}*,?\${token}*(?:no\${token}*es|noes|nones)\${token}+([\${token}{L}][\${token}{L}'-]{1,30})\${token}"""
        )
        val corrections = identityCorrections.toMutableList()
        distinctionPattern.findAll(text).forEach { match ->
            val subject = match.groupValues[1].trim()
            val description = match.groupValues[2].trim().replace(Regex("""\${token}+"""), " ")
            val other = match.groupValues[3].trim()
            if (!subject.equals(other, ignoreCase = true)) {
                val correction = "$subject es $description; no es $other."
                if (corrections.none { it.equals(correction, ignoreCase = true) }) {
                    corrections += correction
                }
            }
        }
        return copy(
            characters = updated.takeLast(24),
            identityCorrections = corrections.takeLast(12)
        )
    }

    companion object {
        fun fromJson(raw: String): NarrativeMemory? = runCatching {
            val json = JSONObject(raw)
            val array = json.optJSONArray("characters") ?: JSONArray()
            val characters = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val name = item.optString("name").trim()
                if (name.isBlank()) return@mapNotNull null
                val aliasesArray = item.optJSONArray("aliases") ?: JSONArray()
                val aliases = (0 until aliasesArray.length())
                    .map { aliasesArray.optString(it).trim() }
                    .filter { it.isNotBlank() }.distinct().take(8)
                CharacterIdentity(
                    name = name.take(50),
                    aliases = aliases,
                    relationshipToProtagonist = item.optString("relationship").take(50),
                    confidence = item.optString("confidence", "confirmed").take(20),
                    evidence = item.optString("evidence").take(160)
                )
            }.take(24)
            val correctionsArray = json.optJSONArray("identityCorrections") ?: JSONArray()
            val corrections = (0 until correctionsArray.length())
                .map { correctionsArray.optString(it).trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .takeLast(12)
            NarrativeMemory(characters, corrections)
        }.getOrNull()
    }
}
