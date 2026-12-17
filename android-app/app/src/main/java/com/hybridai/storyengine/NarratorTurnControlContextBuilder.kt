package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.StoryCharacter
import java.text.Normalizer
import java.util.Locale

/**
 * Adds a small deterministic control layer to the Narrator turn.
 *
 * Only player-authored messages are used to project explicit entrances/exits.
 * The model's own narration is deliberately excluded as a source of canonical
 * presence, because a hallucinated entrance must not validate itself later.
 */
internal object NarratorTurnControlContextBuilder {

    fun build(
        characters: List<StoryCharacter>,
        history: List<ChatMessage>,
        currentAction: String,
        rawCurrentInput: String = "",
        isContinuation: Boolean = false
    ): String {
        if (characters.isEmpty()) return ""

        val playerTexts = history.asSequence()
            .filter { it.role == "user" }
            .map { it.text }
            .toMutableList()
        val effectiveCurrentText = rawCurrentInput.ifBlank { currentAction }
        if (effectiveCurrentText.isNotBlank() && playerTexts.lastOrNull() != effectiveCurrentText) {
            playerTexts += effectiveCurrentText
        }

        val presence = linkedMapOf<String, Boolean>()
        playerTexts.forEach { text ->
            val normalized = normalize(text)
            if (isExclusivePair(normalized)) {
                characters.forEach { character ->
                    presence[character.id] = character.names().any { containsName(normalized, it) }
                }
            } else {
                characters.forEach { character ->
                    val event = latestPresenceEvent(normalized, character.names(), characters.flatMap { it.names() })
                    if (event != null) presence[character.id] = event
                }
            }
        }

        val addressed = directlyAddressedCharacters(currentAction, characters)
        val lines = mutableListOf<String>()
        // Permanent sovereignty and NPC-autonomy contracts already live in
        // NarratorCoreRules. Do not duplicate them in every turn: keep this
        // context focused on dynamic facts (addressed NPCs and scene presence).
        if (addressed.isNotEmpty()) {
            val names = addressed.joinToString(", ") { it.name }
            lines += "INTERLOCUTORES DIRECTOS: $names."
            lines += "RESPUESTA EN VOZ PROPIA OBLIGATORIA: cada interlocutor debe contestar directamente a la pregunta, petición u orden del jugador mediante diálogo con su identidad. Usa para cada uno el formato [[D:Nombre]]respuesta propia[[/D]], sustituyendo Nombre por su nombre canónico exacto. Si se interpela a varios, incluye un bloque de diálogo independiente para cada uno; no los fusiones en una respuesta colectiva ni sustituyas sus voces por un resumen del Narrador. No repitas la pregunta del jugador. Si un interlocutor no puede responder por una ausencia o impedimento ya establecido en el canon, explica brevemente ese impedimento sin hacerlo aparecer ni inventar una llegada."
        }

        val absent = characters.filter { presence[it.id] == false }
        val present = characters.filter { presence[it.id] == true }
        if (absent.isNotEmpty()) {
            lines += "FUERA DE ESCENA SEGÚN LA ÚLTIMA ACCIÓN DEL JUGADOR: ${absent.joinToString(", ") { it.name }}. No los hagas aparecer, hablar ni actuar en esta escena hasta que el jugador establezca explícitamente su regreso o entrada."
        }
        if (present.isNotEmpty() && isExclusivePair(normalize(rawCurrentInput.ifBlank { currentAction }))) {
            lines += "ÚNICOS PERSONAJES DEL REPARTO PRESENTES EN ESTA ESCENA: ${present.joinToString(", ") { it.name }}. Respeta esta exclusividad."
        }

        if (isContinuation) {
            lines += "CONTINUACIÓN SIN NUEVA ACCIÓN DEL JUGADOR: no reinicies la escena ni repitas la respuesta anterior; añade únicamente un avance nuevo y coherente con el estado actual."
        }
        return lines.joinToString("\n")
    }

    private fun directlyAddressedCharacters(
        action: String,
        characters: List<StoryCharacter>
    ): List<StoryCharacter> {
        if (action.isBlank()) return emptyList()
        val text = normalize(action)
        val matched = linkedSetOf<String>()

        characters.forEach { character ->
            character.names().forEach { rawName ->
                val name = Regex.escape(normalize(rawName))
                val directPunctuation = Regex(
                    "(?<![\\p{L}\\p{N}])$name(?![\\p{L}\\p{N}])\\s*[,!:]"
                ).containsMatchIn(text)
                val directVerb = Regex(
                    "(?<![\\p{L}\\p{N}])$name(?![\\p{L}\\p{N}])\\s+(?:responde|responded|respondeis|responded|dime|dame|decid|di|informa|informe|reporta|reporte|habla|hablad|necesito|quiero|acompaname|acompanadme|ven|venid|guia|guiad|vigila|vigilad|explica|explicame|cuentame|contesta|contestad)\\b"
                ).containsMatchIn(text)
                val explicitReference = Regex(
                    "\\b(?:me dirijo a|pregunto a|hablo con|le digo a|digo a|ordeno a)\\s+$name(?![\\p{L}\\p{N}])"
                ).containsMatchIn(text)
                if (directPunctuation || directVerb || explicitReference) matched += character.id
            }
        }

        // A coordinated vocative such as "Murray y Belfish, informadme" must
        // select both characters, not just the name immediately before the comma.
        val boundaries = Regex("[.!?;:\\n]").findAll(text).map { it.range.last + 1 }.toList()
        Regex(",").findAll(text).forEach { comma ->
            val start = boundaries.lastOrNull { it <= comma.range.first } ?: 0
            val prefix = text.substring(start, comma.range.first).trim()
            if (prefix.isBlank()) return@forEach
            val namesInPrefix = characters.filter { character ->
                character.names().any { containsName(prefix, it) }
            }
            if (namesInPrefix.isEmpty()) return@forEach
            var residue = prefix
            characters.flatMap { it.names() }.forEach { rawName ->
                residue = residue.replace(
                    Regex("(?<![\\p{L}\\p{N}])${Regex.escape(normalize(rawName))}(?![\\p{L}\\p{N}])"),
                    " "
                )
            }
            residue = residue.replace(Regex("\\b(?:y|e|a|al|oye|escucha|digo)\\b"), " ")
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()
            if (residue.isEmpty()) namesInPrefix.forEach { matched += it.id }
        }

        return characters.filter { it.id in matched }
    }

    /** Returns true for an entrance and false for a departure, if either is explicit. */
    private fun latestPresenceEvent(text: String, names: List<String>, allNames: List<String>): Boolean? {
        data class Event(val position: Int, val present: Boolean)
        val events = mutableListOf<Event>()
        val departure = listOf(
            "se fue", "se marcha", "se marcho", "partio", "desaparece",
            "desaparecio", "salio", "abandona", "abandono", "se retiro",
            "se alejo", "se dirigio", "se marcha por"
        )
        val arrival = listOf(
            "aparece", "aparecio", "entro", "entra", "llego", "llega",
            "regresa", "regreso", "volvio", "vuelve", "se acerco",
            "se unio", "acudio", "acompaname", "acompanadme", "ven", "venid", "unete"
        )
        names.forEach { rawName ->
            val name = Regex.escape(normalize(rawName))
            val nameRegex = Regex("(?<![\\p{L}\\p{N}])$name(?![\\p{L}\\p{N}])")
            nameRegex.findAll(text).forEach { nameMatch ->
                (departure.map { it to false } + arrival.map { it to true }).forEach { (verb, isPresent) ->
                    val verbRegex = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(verb)}(?![\\p{L}\\p{N}])")
                    val after = text.substring(nameMatch.range.last + 1, minOf(text.length, nameMatch.range.last + 101))
                    val before = text.substring(maxOf(0, nameMatch.range.first - 100), nameMatch.range.first)
                    val afterMatch = verbRegex.find(after)
                    if (afterMatch != null) {
                        val between = after.substring(0, afterMatch.range.first)
                        val anotherCharacter = allNames.any { other ->
                            normalize(other) != normalize(rawName) && containsName(between, other)
                        }
                        val reportedAction = Regex("\\b(?:dijo que|informa que|afirma que|explica que|cuenta que|pregunta si|vio como|escucho que)\\b")
                            .containsMatchIn(between)
                        val precedingClause = before.substringAfterLast('.', before)
                            .substringAfterLast(';').substringAfterLast(':')
                        val reportedByAnother = allNames.any { other ->
                            normalize(other) != normalize(rawName) && containsName(precedingClause, other)
                        } && Regex("\\b(?:dijo que|informa que|afirma que|explica que|cuenta que|pregunta si|vio como|escucho que)\\b")
                            .containsMatchIn(precedingClause)
                        if (!anotherCharacter && !reportedAction && !reportedByAnother &&
                            !between.trim().endsWith("no") && !between.trim().endsWith("nunca")) {
                            events += Event(nameMatch.range.first + afterMatch.range.first, isPresent)
                        }
                    }
                    val beforeMatch = verbRegex.findAll(before).lastOrNull()
                    if (beforeMatch != null) {
                        val between = before.substring(beforeMatch.range.last + 1)
                        val anotherCharacter = allNames.any { other ->
                            normalize(other) != normalize(rawName) && containsName(between, other)
                        }
                        if (!anotherCharacter && !between.contains("no ") && !between.contains("nunca ")) {
                            events += Event(nameMatch.range.first - (before.length - beforeMatch.range.first), isPresent)
                        }
                    }
                }
            }
        }
        return events.maxByOrNull { it.position }?.present
    }

    private fun isExclusivePair(text: String): Boolean =
        Regex("\\bsolo nosotros\\b|\\bsolo tu y yo\\b|\\bsolo ella y yo\\b|\\bsolo el y yo\\b")
            .containsMatchIn(text)

    private fun StoryCharacter.names(): List<String> =
        (listOf(name) + aliases).filter { it.isNotBlank() }.distinct()

    private fun containsName(text: String, rawName: String): Boolean {
        val name = normalize(rawName)
        if (name.isBlank()) return false
        return Regex("(?<![\\p{L}\\p{N}])${Regex.escape(name)}(?![\\p{L}\\p{N}])")
            .containsMatchIn(text)
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
