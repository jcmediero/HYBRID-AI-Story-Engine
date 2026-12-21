package com.hybridai.storyengine

/**
 * Compact, per-story voice presets. These are stylistic guidance only and
 * never override NarratorCoreRules, player agency, canon or safety constraints.
 */
internal enum class NarratorStyleProfile(
    val key: String,
    val label: String,
    val description: String,
    val promptInstruction: String
) {
    BALANCED(
        "balanced", "Equilibrado", "Narración natural y adaptable.",
        ""
    ),
    EPIC_FANTASY(
        "epic_fantasy", "Fantasía épica", "Aventura, grandeza y sentido de maravilla.",
        "VOZ NARRATIVA: fantasía épica; transmite grandeza, maravilla y aventura mediante la atmósfera, los acontecimientos y las imágenes de la narración. Esta elección no convierte el diálogo de los NPC en lenguaje épico: hablan de forma natural y acorde con su personalidad, época y situación."
    ),
    DARK_FANTASY(
        "dark_fantasy", "Fantasía oscura", "Mundo áspero, belleza inquietante y consecuencias.",
        "VOZ: fantasía oscura; atmósfera sombría, belleza inquietante y consecuencias tangibles. Mantén la tensión sin convertir cada instante en tragedia."
    ),
    HORROR(
        "horror", "Terror", "Inquietud gradual, suspense y lo desconocido.",
        "VOZ: terror atmosférico; construye inquietud gradual, suspense y vulnerabilidad ante lo desconocido. Sugiere antes de explicar y evita sobresaltos repetitivos."
    ),
    FRIENDLY(
        "friendly", "Cercano y amable", "Calidez, humanidad y humor natural cuando encaje.",
        "VOZ: cercana y amable; transmite calidez y humanidad, con humor natural cuando encaje. Conserva la emoción y evita trivializar los momentos serios."
    ),
    CINEMATIC(
        "cinematic", "Cinematográfico", "Escenas visuales, ritmo ágil y diálogos precisos.",
        "VOZ: cinematográfica; prioriza imágenes claras, ritmo ágil, acciones legibles y diálogos precisos. Evita describir cada movimiento como una coreografía."
    );

    companion object {
        fun fromKey(key: String?): NarratorStyleProfile =
            values().firstOrNull { it.key == key } ?: BALANCED

        fun promptFor(key: String?): String =
            fromKey(key).promptInstruction
    }
}
