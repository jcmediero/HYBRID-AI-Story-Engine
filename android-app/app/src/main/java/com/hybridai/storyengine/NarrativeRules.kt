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
 * The Orchestrator is deliberately not called for ordinary dialogue or small talk.
 * It runs for explicit meta-instructions or messages likely to change canonical story state.
 */
internal fun shouldUpdateContinuity(userText: String, memory: StoryMemory): Boolean {
    if (userText.isBlank()) return false
    if (extractParentheticalInstructions(userText).isNotEmpty()) return true

    val normalized = userText.lowercase()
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


/**
 * Splits a single native generation into separate chat bubbles.
 * The separator is a non-printing control marker inserted by the native token loop,
 * never fed back into the model context.
 */
internal fun splitNarrativeSegments(text: String): List<String> =
    text.split("\u001eHYBRID_SEGMENT\u001e")
        .map { it.trim() }
        .filter { it.isNotBlank() }
