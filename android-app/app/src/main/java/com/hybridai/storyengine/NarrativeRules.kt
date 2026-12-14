package com.hybridai.storyengine

import com.hybridai.storyengine.data.StoryMemory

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
    if (parenthetical.any { !isPersonalityOnlyDirection(it) }) return true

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

/** True only when the parenthetical text adjusts tone or personality, not story facts. */
internal fun isPersonalityOnlyDirection(instruction: String): Boolean {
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
internal fun removePersonalityOnlyParentheticalInstructions(text: String): String =
    Regex("""\\([^()]*\\)""").replace(text) { match ->
        val instruction = match.value.substring(1, match.value.length - 1).trim()
        if (isPersonalityOnlyDirection(instruction)) "" else match.value
    }

/**
 * Splits a single native generation into separate chat bubbles.
 * The separator is a non-printing control marker inserted by the native token loop,
 * never fed back into the model context.
 */
internal fun splitNarrativeSegments(text: String): List<String> =
    text.split("\u001eHYBRID_SEGMENT\u001e")
        .map { it.trim() }
        .filter { it.isNotBlank() }
