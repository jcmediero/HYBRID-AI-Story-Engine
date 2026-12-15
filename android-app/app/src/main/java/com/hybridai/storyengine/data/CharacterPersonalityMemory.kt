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

data class CharacterPersonalityEvolution(
    val id: String = UUID.randomUUID().toString(),
    val target: String,
    val change: String,
    val evidence: String,
    /** proposed, active, or rejected. Only active changes reach the Narrator. */
    val status: String = "proposed",
    val timestamp: Long = System.currentTimeMillis()
)

data class CharacterPersonalityMemory(
    /** Player-authored, persistent changes to the character's canonical personality. */
    val directives: List<CharacterPersonalityDirective> = emptyList(),
    /** Evidence-backed, temporary developments kept separate from canonical traits. */
    val evolution: List<CharacterPersonalityEvolution> = emptyList()
) {
    val canonicalDirectives: List<CharacterPersonalityDirective> get() = directives
    val activeEvolution: List<CharacterPersonalityEvolution>
        get() = evolution.filter { it.status == "active" }
    val pendingEvolution: List<CharacterPersonalityEvolution>
        get() = evolution.filter { it.status == "proposed" }
    val hasContent: Boolean get() = directives.isNotEmpty() || activeEvolution.isNotEmpty() || pendingEvolution.isNotEmpty()
    fun toJson(): String = JSONObject().put("version", 2).put(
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
    ).put("evolution", JSONArray().apply {
        evolution.forEach { item ->
            put(JSONObject()
                .put("id", item.id)
                .put("target", item.target)
                .put("change", item.change)
                .put("evidence", item.evidence)
                .put("status", item.status)
                .put("timestamp", item.timestamp))
        }
    }).toString()

    /**
     * Stores a proposed temporary development only when its target is a confirmed
     * secondary identity and the proposal is tied to concrete narrative evidence.
     * Proposals are not sent to the Narrator until explicitly approved.
     */
    fun proposeEvolution(
        target: String,
        change: String,
        evidence: String,
        identities: NarrativeMemory
    ): CharacterPersonalityMemory {
        val canonicalTarget = identities.characters.firstOrNull {
            it.confidence.equals("confirmed", ignoreCase = true) &&
                it.name.equals(target.trim(), ignoreCase = true)
        }?.name ?: return this
        if (change.isBlank() || evidence.isBlank()) return this
        val normalized = change.trim()
        if (evolution.any {
            it.target.equals(canonicalTarget, true) &&
                it.change.equals(normalized, true) &&
                it.status != "rejected"
        }) return this
        return copy(evolution = (evolution + CharacterPersonalityEvolution(
            target = canonicalTarget,
            change = normalized.take(240),
            evidence = evidence.trim().take(360)
        )).takeLast(32))
    }

    /**
     * Converts Orchestrator suggestions into reviewable proposals. The parser accepts
     * only exact confirmed secondary-character names and requires explicit evidence.
     */
    fun mergeProposalsFromOrchestrator(raw: String, identities: NarrativeMemory): CharacterPersonalityMemory {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return this
        return runCatching {
            val json = JSONObject(raw.substring(start, end + 1))
            val array = json.optJSONArray("character_developments") ?: JSONArray()
            var result = this
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                result = result.proposeEvolution(
                    target = item.optString("target"),
                    change = item.optString("change"),
                    evidence = item.optString("evidence"),
                    identities = identities
                )
            }
            result
        }.getOrDefault(this)
    }

    /** Approval is explicit and rechecks that the target is still a confirmed identity. */
    fun approveEvolution(id: String, identities: NarrativeMemory): CharacterPersonalityMemory {
        val item = evolution.firstOrNull { it.id == id && it.status == "proposed" } ?: return this
        val confirmed = identities.characters.any {
            it.confidence.equals("confirmed", ignoreCase = true) &&
                it.name.equals(item.target, ignoreCase = true)
        }
        if (!confirmed) return this
        return copy(evolution = evolution.map {
            if (it.id == id) it.copy(status = "active") else it
        })
    }

    fun rejectEvolution(id: String): CharacterPersonalityMemory =
        copy(evolution = evolution.map {
            if (it.id == id && it.status == "proposed") it.copy(status = "rejected") else it
        })

    fun clearEvolution(target: String): CharacterPersonalityMemory =
        copy(evolution = evolution.filterNot {
            it.target.equals(target, ignoreCase = true) && it.status == "active"
        })

    fun toPromptText(): String {
        if (!hasContent) return "No hay cambios de personalidad ni evolución contextual activos."
        return buildString {
            if (directives.isNotEmpty()) {
                appendLine("NÚCLEO CANÓNICO DE PERSONALIDAD (cambios persistentes indicados por el jugador):")
                directives.takeLast(16).forEach {
                    appendLine("- Personaje: ${it.target}. Rasgo canónico: ${it.instruction}")
                }
                append("Conserva estos rasgos como identidad estable. Una evolución temporal no los reemplaza. ")
            }
            if (activeEvolution.isNotEmpty()) {
                appendLine()
                appendLine("EVOLUCIÓN NARRATIVA ACTUAL (cambios contextuales aprobados, no rasgos permanentes):")
                activeEvolution.takeLast(12).forEach {
                    appendLine("- Personaje: ${it.target}. Cambio contextual: ${it.change}. Evidencia: ${it.evidence}")
                }
                append("Aplica estos cambios solo como estado actual del arco narrativo. No reescribas el núcleo canónico ni generalices un cambio puntual a toda la personalidad. ")
            }
            if (pendingEvolution.isNotEmpty()) {
                appendLine()
                append("Hay ${pendingEvolution.size} propuestas de evolución pendientes de aprobación. Ignóralas al narrar: todavía no son canon.")
            }
            append("No apliques estas modificaciones al protagonista ni a otro personaje.")
        }.take(2200)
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
            val evolutionArray = json.optJSONArray("evolution") ?: JSONArray()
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
                }.takeLast(24),
                evolution = (0 until evolutionArray.length()).mapNotNull { index ->
                    val item = evolutionArray.optJSONObject(index) ?: return@mapNotNull null
                    val target = item.optString("target").trim()
                    val change = item.optString("change").trim()
                    val evidence = item.optString("evidence").trim()
                    val status = item.optString("status", "proposed").trim()
                    if (target.isBlank() || change.isBlank() || evidence.isBlank() ||
                        status !in setOf("proposed", "active", "rejected")) return@mapNotNull null
                    CharacterPersonalityEvolution(
                        id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                        target = target.take(50),
                        change = change.take(240),
                        evidence = evidence.take(360),
                        status = status,
                        timestamp = item.optLong("timestamp", System.currentTimeMillis())
                    )
                }.takeLast(32)
            )
        }.getOrNull()
    }
}
