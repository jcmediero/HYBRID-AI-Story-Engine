package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.ChatSegmentKind
import com.hybridai.storyengine.data.Story
import com.hybridai.storyengine.data.StoryMemory
import com.hybridai.storyengine.data.StoryCharacterCatalog
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

private val NARRATIVE_MARKER_PATTERN = Regex(
    """\[{1,2}\s*(?:(D|A|N)\s*:\s*([^\r\n\]]{1,60}?)\s*\]{1,2}|\s*/\s*(D|A|N)\s*(?:\]{1,2}|(?=$|[\s.,!?])))""",
    RegexOption.IGNORE_CASE
)
// Also strips common one-bracket / incomplete variants emitted by small local models,
 // such as [/D], [[/D], [D:Name] and [[D:Name].
private val NARRATIVE_MARKER_SANITIZER = Regex("""(?i)(?:\[{1,2}\s*/?\s*(?:D|A|N)\s*\]{1,2}|\[{1,2}\s*/?\s*(?:D|A|N)\s*:[^\]\r\n]{0,80}\]{1,2})""")
private val NARRATIVE_PARTIAL_MARKER_SANITIZER = Regex("""(?i)\[{1,2}\s*/?\s*(?:D|A|N)(?::[\p{L}\p{N}_ '’-]{0,60})?\s*\]?$""")
private const val NARRATIVE_SEGMENT_SEPARATOR = "\u001eHYBRID_SEGMENT\u001e"

/**
 * Extracts player meta-instructions without removing them from the original message.
 * Parenthetical content is repeated in a dedicated high-priority prompt section.
 */
internal fun extractParentheticalInstructions(text: String): List<String> =
    Regex("""\(([^()]*)\)""")
        .findAll(text)
        .map { it.groupValues[1].trim() }
        .filter { it.isNotBlank() }
        .toList()

/**
 * The Orchestrator is deliberately not called for ordinary dialogue, small talk,
 * or directions that only adjust a character's personality. Those directions
 * are already stored in the dedicated local personality memory and sent directly
 * to the Narrator, so a second model pass would duplicate work and heat the device.
 */
internal fun shouldUpdateContinuity(userText: String, memory: StoryMemory): Boolean {
    if (userText.isBlank()) return false

    val parenthetical = extractParentheticalInstructions(userText)
    if (parenthetical.any { !isPersonalityOnlyDirection(it) && !isTransientPlayerCorrection(it) }) return true

    // Do not let character names or personality words inside an already handled
    // parenthetical direction accidentally trigger continuity processing below.
    val narrativeText = Regex("""\([^()]*\)""")
        .replace(userText, " ")
        .trim()
    if (narrativeText.isBlank()) return false

    val normalized = narrativeText.lowercase()
    val meaningfulChanges = listOf(
        "he derrotado", "lo he derrotado", "la he derrotado", "he vencido", "hemos vencido",
        "he matado", "ha muerto", "he salvado", "he rescatado", "he capturado",
        "he liberado", "he descubierto", "he revelado", "he encontrado", "he perdido",
        "he destruido", "he roto", "he quemado", "he entregado", "he robado",
        "he aceptado", "he rechazado", "he prometido", "me he comprometido",
        "nos hemos aliado", "somos aliados", "hemos discutido", "nos hemos reconciliado",
        "me he casado", "nos hemos casado", "hemos roto", "hemos terminado",
        "he llegado a", "hemos llegado a", "he entrado en", "hemos entrado en",
        "he salido de", "hemos salido de", "he viajado a", "nos hemos trasladado",
        "he abandonado", "hemos abandonado", "he cambiado de bando",
        "ahora sabe que", "ahora conoce", "le he contado", "le he confesado",
        "ha descubierto que", "ha averiguado que", "la verdad es que",
        "a partir de ahora", "queda establecido que", "recuerda que"
    )
    if (meaningfulChanges.any { normalized.contains(it) }) return true

    val characterNames = memory.characters.mapNotNull { entry ->
        entry.substringBefore(":").trim().lowercase().takeIf { it.length >= 3 }
    }
    val mentionsKnownCharacter = characterNames.any { normalized.contains(it) }
    val relationshipOrStateChange = listOf(
        "confío", "desconfío", "odio", "amo", "quiero", "teme", "amenaza",
        "promete", "traiciona", "perdona", "abandona", "se une", "se separa",
        "se convierte", "revela", "descubre", "recuerda", "olvida"
    ).any { normalized.contains(it) }

    return mentionsKnownCharacter && relationshipOrStateChange
}

/** Accent-insensitive normalization for short player meta-instructions. */
private fun normalize(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)

/**
 * Explicit corrections to the protagonist's current emotional or physical state
 * must reach the Narrator, but are not durable world-memory changes.
 */
internal fun isTransientPlayerCorrection(instruction: String): Boolean {
    val normalized = normalize(instruction)
    val correctionCue = Regex(
        """\b(?:no\s+(?:era|es|estoy|estaba|siento|sentia|sonaba|suena|transmite|transmitia)|sino|mas\s+bien|en\s+realidad|corrijo|correccion|no\s+interpretes|no\s+lo\s+interpretes|me\s+refiero\s+a)\b"""
    )
    val sceneStateCue = Regex(
        """\b(?:voz|tono|emocion|sentimiento|rabia|furia|furioso|furiosa|ira|angustia|angustiado|angustiada|miedo|temor|calma|calmado|calmada|sereno|serena|enfado|enfadado|enfadada|irritacion|intencion|postura|gesto|expresion|reaccion|sensacion|deseo)\b"""
    )
    val durableChangeCue = Regex(
        """\b(?:derrot\w*|vencid\w*|matad\w*|muert\w*|murio|salvad\w*|rescatad\w*|capturad\w*|liberad\w*|encontrad\w*|descubiert\w*|revelad\w*|perdid\w*|destruid\w*|roto|quemad\w*|entregad\w*|robado|aceptad\w*|rechazad\w*|prometid\w*|aliad\w*|discutid\w*|reconciliad\w*|casad\w*|terminad\w*|llegad\w*|entrad\w*|salid\w*|viajad\w*|abandonad\w*|cambiado\s+de\s+bando|confesad\w*|traicionad\w*|perdonad\w*|sucedid\w*|acontecid\w*)\b"""
    )
    return correctionCue.containsMatchIn(normalized) &&
        sceneStateCue.containsMatchIn(normalized) &&
        !durableChangeCue.containsMatchIn(normalized)
}

/** True only when the parenthetical text adjusts tone or personality, not story facts. */
internal fun isPersonalityOnlyDirection(instruction: String): Boolean {
    if (isTransientPlayerCorrection(instruction)) return false
    val personalityTerms = Regex(
        """(?iu)personalidad|carácter|caracter|temperamento|bromist|sarcástic|sarcastic|desconfi|reservad|protector|cariños|solemn|cotidian|extrovert|introvert|frí[oa]|distante|afectuos|impacient|sentido del humor|forma de hablar|manera de hablar|confianz|tímid|impulsiv|paciente|amable|seri[oa]|voz|expresiv|direct[oa]|irónic|ironic|optimist|pesimist|educad|groser|hablador|callad|dulce|arisc|despreocupad|ansios|valiente|miedos[oa]|orgullos|humild|más\s+|menos\s+"""
    )
    if (!personalityTerms.containsMatchIn(instruction)) return false

    val continuityChanges = Regex(
        """(?iu)derrot|vencid|matad|muert|salvad|rescatad|capturad|liberad|encontrad|descubiert|revelad|perdid|destruid|roto|quemad|entregad|robado|aceptad|rechazad|prometid|aliad|discutid|reconciliad|casad|terminad|llegad|entrad|salid|viajad|abandonad|cambiado\s+de\s+bando|ahora\s+sabe|ahora\s+conoce|confesad|traicionad|perdonad|se\s+une|se\s+separa|se\s+convierte|recuerda\s+que|olvida\s+que|queda\s+establecido|sucedid|acontecid"""
    )
    return !continuityChanges.containsMatchIn(instruction)
}

/**
 * Removes personality-only meta directions from the recent dialogue excerpt.
 * The same directions remain available in the dedicated personality memory,
 * avoiding repeated prompt tokens and preventing meta text from sounding like dialogue.
 */
internal fun removePersonalityOnlyParentheticalInstructions(text: String): String {
    var removedPersonalityDirection = false
    val result = Regex("""\(([^()]*)\)""").replace(text) { match ->
        val instruction = match.value.substring(1, match.value.length - 1).trim()
        if (isPersonalityOnlyDirection(instruction)) {
            removedPersonalityDirection = true
            ""
        } else {
            match.value
        }
    }
    // Preserve the player's exact message, including intentional outer spaces,
    // whenever no personality-only direction was actually removed.
    if (!removedPersonalityDirection) return text

    // Normalize only whitespace made redundant by removing a meta-instruction.
    return result.replace(Regex("""[ \t]{2,}"""), " ").trim()
}

/**
 * A presentation-only segment. Text is marker-free canonical content; speaker
 * metadata can be projected into compact plain-text labels for model context.
 */
internal data class NarrativeSegment(
    val text: String,
    val kind: String = ChatSegmentKind.NARRATION.key,
    val speakerName: String = "",
    val speakerId: String = ""
)

/** Stable IDs are local to a story and deterministic across messages and app launches. */
internal object NarrativeSpeakerIdentity {
    fun stableId(story: Story, kind: String, speakerName: String): String {
        if (ChatSegmentKind.fromKey(kind) == ChatSegmentKind.CHARACTER_DIALOGUE) {
            if (speakerName.isBlank()) return stableId(story.id, kind, speakerName)
            StoryCharacterCatalog.resolveId(story, speakerName)?.let { return it }
            return StoryCharacterCatalog.unregisteredSpeakerId(story, speakerName)
        }
        return stableId(story.id, kind, speakerName)
    }

    fun stableId(storyId: String, kind: String, speakerName: String): String {
        val normalizedName = Normalizer.normalize(speakerName.trim(), Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
        val identityKey = when (ChatSegmentKind.fromKey(kind)) {
            ChatSegmentKind.PLAYER -> "player"
            ChatSegmentKind.CHARACTER_DIALOGUE -> "character:$normalizedName"
            ChatSegmentKind.NARRATOR_ASIDE -> "narrator-aside:$normalizedName"
            ChatSegmentKind.NARRATOR_CHARACTER -> "narrator-character"
            ChatSegmentKind.NARRATION -> return ""
        }
        if (identityKey.endsWith(":")) return ""
        return UUID.nameUUIDFromBytes(
            "$storyId|$identityKey".toByteArray(StandardCharsets.UTF_8)
        ).toString()
    }
}

/**
 * Enforces the output side of a private NPC interaction.
 * Only explicitly typed dialogue from an authorized recipient is retained.
 * Unmarked narration is preserved; unknown or unauthorized speaker blocks fail closed.
 */
internal fun filterPrivateInteractionSegments(
    segments: List<NarrativeSegment>,
    authorizedRecipients: List<String>
): List<NarrativeSegment> {
    val allowed = authorizedRecipients
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .toSet()
    return segments.filter { segment ->
        when (segment.kind) {
            ChatSegmentKind.NARRATION.key -> true
            ChatSegmentKind.CHARACTER_DIALOGUE.key ->
                segment.speakerName.trim().lowercase(Locale.ROOT) in allowed
            // Private turns accept only observable narration and explicitly
            // attributed speech from an authorized recipient. Meta/narrator
            // channels could otherwise disguise an unauthorized NPC disclosure.
            else -> false
        }
    }
}

/** Canonical event text excludes external narrator asides entirely. */
internal fun canonicalNarrativeText(segments: List<NarrativeSegment>): String =
    segments.filterNot { it.kind == ChatSegmentKind.NARRATOR_ASIDE.key }
        .joinToString("\n") { it.text }

/** Adds speaker attribution to Narrator context without reintroducing protocol tags. */
internal fun ChatMessage.toNarratorContextText(textOverride: String = text): String =
    when (ChatSegmentKind.fromKey(segmentKind)) {
        ChatSegmentKind.PLAYER, ChatSegmentKind.NARRATION -> textOverride
        ChatSegmentKind.CHARACTER_DIALOGUE -> "${speakerName.ifBlank { "PERSONAJE" }} dijo: $textOverride"
        ChatSegmentKind.NARRATOR_ASIDE -> "COMENTARIO EXTERNO DEL NARRADOR (${speakerName.ifBlank { "fuera del mundo" }}, no oído por personajes): $textOverride"
        ChatSegmentKind.NARRATOR_CHARACTER -> "${speakerName.ifBlank { "Narrador" }} dijo: $textOverride"
    }

/**
 * Splits a generation into typed chat bubbles. Explicit model markers identify
 * spoken dialogue and narrator asides; unmarked prose remains narration.
 *
 * The native separator is retained as a bubble boundary, but parsing happens
 * across the complete output so a boundary cannot corrupt an open speaker tag.
 */
internal fun splitNarrativeSegments(
    text: String,
    allowPlayerAside: Boolean = false,
    allowReaderAside: Boolean = false,
    allowNarratorCharacter: Boolean = false
): List<NarrativeSegment> {
    val result = mutableListOf<NarrativeSegment>()
    fun appendContent(raw: String, kind: String, speaker: String) {
        raw.split(NARRATIVE_SEGMENT_SEPARATOR).forEach { piece ->
            val clean = piece
                .replace(NARRATIVE_MARKER_SANITIZER, "")
                .replace(NARRATIVE_PARTIAL_MARKER_SANITIZER, "")
                .trim()
            if (clean.isNotBlank()) {
                result += NarrativeSegment(clean, kind, speaker.take(60))
            }
        }
    }

    var activeKind: String? = null
    var activeCode = ""
    var activeSpeaker = ""
    var bodyStart = 0
    var cursor = 0

    NARRATIVE_MARKER_PATTERN.findAll(text).forEach { match ->
        val opening = match.groupValues[1]
        val value = match.groupValues[2].trim()
        val closing = match.groupValues[3]

        if (opening.isNotBlank()) {
            // A new explicit speaker marker is a hard boundary even when the
            // previous NPC omitted its closing marker. This prevents one NPC's
            // malformed output from swallowing every following speaker.
            if (activeKind == null) {
                appendContent(text.substring(cursor, match.range.first), ChatSegmentKind.NARRATION.key, "")
            } else {
                appendContent(text.substring(bodyStart, match.range.first), activeKind!!, activeSpeaker)
            }
            activeKind = when (opening.uppercase(Locale.ROOT)) {
                "D" -> ChatSegmentKind.CHARACTER_DIALOGUE.key
                "A" -> when (value.uppercase()) {
                    "PLAYER" -> if (allowPlayerAside) ChatSegmentKind.NARRATOR_ASIDE.key else ChatSegmentKind.NARRATION.key
                    "READER" -> if (allowReaderAside) ChatSegmentKind.NARRATOR_ASIDE.key else ChatSegmentKind.NARRATION.key
                    else -> ChatSegmentKind.NARRATION.key
                }
                "N" -> if (allowNarratorCharacter) ChatSegmentKind.NARRATOR_CHARACTER.key else ChatSegmentKind.NARRATION.key
                else -> ChatSegmentKind.NARRATION.key
            }
            activeCode = opening.uppercase(Locale.ROOT)
            activeSpeaker = when (opening.uppercase(Locale.ROOT)) {
                "D" -> value.ifBlank { "Personaje" }.take(60)
                "A" -> when (value.uppercase()) {
                    "PLAYER" -> "Al jugador"
                    "READER" -> "Al lector"
                    else -> ""
                }
                "N" -> value.ifBlank { "Narrador" }.take(60)
                else -> ""
            }
            bodyStart = match.range.last + 1
            cursor = bodyStart
        } else if (activeKind != null && closing.equals(activeCode, ignoreCase = true)) {
            appendContent(text.substring(bodyStart, match.range.first), activeKind!!, activeSpeaker)
            activeKind = null
            activeCode = ""
            activeSpeaker = ""
            cursor = match.range.last + 1
        }
    }

    if (activeKind != null) {
        // A stopped generation may end inside a marked segment. Preserve its text
        // and type rather than dropping the partial response.
        appendContent(text.substring(bodyStart), activeKind!!, activeSpeaker)
    } else {
        appendContent(text.substring(cursor), ChatSegmentKind.NARRATION.key, "")
    }
    return result
}

/**
 * Repairs an explicitly attributed legacy dialogue prefix only when the story
 * has a matching canonical character. Unrecognized names remain ordinary prose.
 * Existing protocol-marked dialogue is protected: only prefixes outside an
 * active marked segment are normalized, so quoted content is not reattributed.
 */
private fun normalizeLegacySpeakerPrefixes(text: String, story: Story, allowBareSpeakerPrefix: Boolean = false): String {
    val names = story.characters.flatMap { character ->
        (listOf(character.name) + character.aliases).map { it to character.name }
    }.distinctBy { it.first.lowercase(Locale.ROOT) }
        .sortedByDescending { it.first.length }
    if (names.isEmpty()) {
        if (!allowBareSpeakerPrefix) return text
        val unknownPrefixPattern = Regex(
            """(?m)(^|(?<=[.!?…])\s+)([\p{Lu}][\p{L}'’\-]*(?:\s+[\p{L}][\p{L}'’\-]*){0,2})\s*:"""
        )
        val markers = NARRATIVE_MARKER_PATTERN.findAll(text).toList()
        val replacements = unknownPrefixPattern.findAll(text).mapNotNull { match ->
            val active = markers.filter { it.range.first < match.range.first }.fold("") { current, marker ->
                val opening = marker.groupValues[1]
                val closing = marker.groupValues[3]
                when {
                    opening.isNotBlank() -> opening.uppercase(Locale.ROOT)
                    current.isNotBlank() && closing.equals(current, ignoreCase = true) -> ""
                    else -> current
                }
            }
            if (active.isNotBlank()) null
            else match.range to (match.groupValues[1] + "[[D:__UNKNOWN_PRIVATE_SPEAKER__]]")
        }.toList()
        if (replacements.isEmpty()) return text
        return buildString {
            var cursor = 0
            replacements.forEach { (range, replacement) ->
                if (range.first >= cursor) {
                    append(text.substring(cursor, range.first))
                    append(replacement)
                    cursor = range.last + 1
                }
            }
            append(text.substring(cursor))
        }
    }

    val alternatives = names.joinToString("|") { Regex.escape(it.first) }
    val speakerSuffix = if (allowBareSpeakerPrefix) {
        """(?:\s+(?:dijo|respondió|respondio|contestó|contesto|preguntó|pregunto|añadió|anadio|exclamó|exclamo|murmuró|murmuro|gritó|grito|said|replied|asked))?\s*:"""
    } else {
        """\s+(?:dijo|respondió|respondio|contestó|contesto|preguntó|pregunto|añadió|anadio|exclamó|exclamo|murmuró|murmuro|gritó|grito|said|replied|asked)\s*:"""
    }
    val prefixPattern = Regex(
        """(?im)(^|(?<=[.!?…])\s+)($alternatives)$speakerSuffix""",
        RegexOption.IGNORE_CASE
    )
    val canonicalNames = names.associate { it.first.lowercase(Locale.ROOT) to it.second }
    val markers = NARRATIVE_MARKER_PATTERN.findAll(text).toList()
    var markerIndex = 0
    var activeMarkerCode = ""
    val replacements = prefixPattern.findAll(text).mapNotNull { match ->
        while (markerIndex < markers.size && markers[markerIndex].range.first < match.range.first) {
            val marker = markers[markerIndex++]
            val opening = marker.groupValues[1]
            val closing = marker.groupValues[3]
            if (opening.isNotBlank()) {
                activeMarkerCode = opening.uppercase(Locale.ROOT)
            } else if (activeMarkerCode.isNotBlank() && closing.equals(activeMarkerCode, ignoreCase = true)) {
                activeMarkerCode = ""
            }
        }
        if (activeMarkerCode.isNotBlank()) return@mapNotNull null
        val canonical = canonicalNames[match.groupValues[2].lowercase(Locale.ROOT)] ?: return@mapNotNull null
        match.range to (match.groupValues[1] + "[[D:$canonical]]")
    }.toMutableList()

    // In private mode, a line-start speaker label not present in the story
    // catalogue is still treated as dialogue. The output filter will reject it
    // instead of accidentally exposing an unknown bystander's words as narration.
    if (allowBareSpeakerPrefix) {
        val unknownPrefixPattern = Regex(
            """(?m)(^|(?<=[.!?…])\s+)([\p{Lu}][\p{L}'’\-]*(?:\s+[\p{L}][\p{L}'’\-]*){0,2})\s*:"""
        )
        unknownPrefixPattern.findAll(text).forEach { match ->
            if (replacements.any { (range, _) -> range.first <= match.range.first && range.last >= match.range.first }) {
                return@forEach
            }
            val precedingMarkers = markers.filter { it.range.first < match.range.first }
            val active = precedingMarkers.fold("") { current, marker ->
                val opening = marker.groupValues[1]
                val closing = marker.groupValues[3]
                when {
                    opening.isNotBlank() -> opening.uppercase(Locale.ROOT)
                    current.isNotBlank() && closing.equals(current, ignoreCase = true) -> ""
                    else -> current
                }
            }
            if (active.isNotBlank()) return@forEach
            replacements += match.range to (match.groupValues[1] + "[[D:__UNKNOWN_PRIVATE_SPEAKER__]]")
        }
    }
    if (replacements.isEmpty()) return text
    val orderedReplacements = replacements.sortedBy { it.first.first }

    return buildString {
        var cursor = 0
        orderedReplacements.forEach { (range, replacement) ->
            if (range.first < cursor) return@forEach
            append(text.substring(cursor, range.first))
            append(replacement)
            cursor = range.last + 1
        }
        append(text.substring(cursor))
    }
}

internal fun splitNarrativeSegments(text: String, story: Story, privateInteraction: Boolean = false): List<NarrativeSegment> {
    val normalizedText = normalizeLegacySpeakerPrefixes(text, story, allowBareSpeakerPrefix = privateInteraction)
    val presenceEnabled = NarratorPresenceMode.fromKey(story.narratorPresenceMode) != NarratorPresenceMode.INVISIBLE
    val wall = NarratorFourthWall.fromKey(story.narratorFourthWall)
    return splitNarrativeSegments(
        text = normalizedText,
        // In private mode, type every meta channel even when disabled by story
        // settings so the privacy filter can remove it instead of treating its
        // content as ordinary narration.
        allowPlayerAside = privateInteraction ||
            (presenceEnabled && wall in setOf(NarratorFourthWall.PLAYER, NarratorFourthWall.BOTH)),
        allowReaderAside = privateInteraction ||
            (presenceEnabled && wall in setOf(NarratorFourthWall.READER, NarratorFourthWall.BOTH)),
        allowNarratorCharacter = privateInteraction ||
            NarratorPresenceMode.fromKey(story.narratorPresenceMode) == NarratorPresenceMode.CHARACTER
    ).map { segment ->
        val canonicalSpeakerName = if (segment.kind == ChatSegmentKind.CHARACTER_DIALOGUE.key) {
            StoryCharacterCatalog.resolveCanonicalName(story, segment.speakerName) ?: segment.speakerName
        } else {
            segment.speakerName
        }
        segment.copy(
            speakerName = canonicalSpeakerName,
            speakerId = NarrativeSpeakerIdentity.stableId(story, segment.kind, canonicalSpeakerName)
        )
    }
}

/**
 * Parses and privacy-filters interrupted output before it can be persisted.
 * Partial generations must obey the same audience boundary as completed turns.
 */
internal fun splitPrivateInteractionSegments(
    text: String,
    story: Story,
    authorizedRecipients: List<String>?
): List<NarrativeSegment> {
    val recipients = authorizedRecipients.orEmpty()
    val parsed = splitNarrativeSegments(
        text = text,
        story = story,
        privateInteraction = recipients.isNotEmpty()
    )
    return if (recipients.isEmpty()) parsed
    else filterPrivateInteractionSegments(parsed, recipients)
}

/** Compact output contract. Optional meta voices are enabled only by story settings. */
internal fun narrativeSegmentFormatInstruction(
    allowPlayerAside: Boolean,
    allowReaderAside: Boolean,
    allowNarratorCharacter: Boolean,
    privateInteraction: Boolean = false
): String = buildString {
    append("FORMATO: prosa normal fuera de marcas. Diálogo literal: [[D:Nombre]]frase[[/D]]. ")
    append("Atribuye solo a quien habla inequívocamente; no inventes nombres.")
    if (allowPlayerAside) append(" Aparte externo al jugador: [[A:PLAYER]]texto[[/A]].")
    if (allowReaderAside) append(" Aparte externo al lector: [[A:READER]]texto[[/A]].")
    if (allowNarratorCharacter) append(" Si el Narrador habla como personaje del mundo: [[N:Nombre]]frase[[/N]].")
    append(" Emite las marcas; la app las retira antes de mostrar el texto.")
    if (privateInteraction) append(" INTERACCIÓN PRIVADA: solo pueden intervenir verbalmente los destinatarios autorizados. Marca toda intervención verbal de un NPC con [[D:Nombre]]...[[/D]]; nunca escondas palabras, pensamientos, revelaciones ni mensajes de un NPC dentro de la narración sin marcas. La narración sin marcas se limita a acciones y entorno observables y no debe revelar ni parafrasear el contenido privado. Si no puedes respetar esta separación, omite la intervención no autorizada.")
}
