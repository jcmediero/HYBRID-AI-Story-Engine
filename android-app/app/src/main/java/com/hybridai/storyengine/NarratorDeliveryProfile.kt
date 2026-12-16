package com.hybridai.storyengine

/** Independent, compact emotional direction layered on top of a story's voice preset. */
internal enum class NarratorTone(
    val key: String,
    val label: String,
    val description: String,
    val promptInstruction: String
) {
    NEUTRAL("neutral", "Neutral", "Se adapta a la escena.", ""),
    WARM("warm", "Amable", "Cálido y humano sin perder profundidad.", "TONO: cálido y humano; muestra cercanía sin quitar peso a los momentos serios."),
    IRONIC("ironic", "Irónico", "Ironía sutil cuando la situación lo permita.", "TONO: irónico y agudo cuando encaje; nunca fuerces bromas ni ridiculices el sufrimiento."),
    CRUEL("cruel", "Cruel", "Frío y despiadado con las circunstancias.", "TONO: áspero y despiadado; presenta las consecuencias sin suavizarlas ni recrearte gratuitamente en ellas."),
    UNSETTLING("unsettling", "Inquietante", "Incomodidad y amenaza latente.", "TONO: inquietante; deja una sensación de amenaza latente y evita explicar demasiado pronto lo extraño."),
    MELANCHOLIC("melancholic", "Melancólico", "Nostalgia, pérdida y belleza frágil.", "TONO: melancólico; transmite nostalgia y belleza frágil sin volver triste cada escena.");

    companion object {
        fun fromKey(key: String?): NarratorTone = values().firstOrNull { it.key == key } ?: NEUTRAL
    }
}

internal enum class NarratorIntensity(
    val key: String,
    val label: String,
    val description: String,
    val level: Int,
    val promptInstruction: String
) {
    BALANCED("balanced", "Equilibrada", "Ritmo natural, sin tensión añadida.", 0, ""),
    RELAXED("relaxed", "Relajada", "Ritmo pausado y atmósfera tranquila.", 1, "INTENSIDAD: ritmo pausado y atmósfera tranquila; deja respirar los momentos."),
    ADVENTUROUS("adventurous", "Aventurera", "Movimiento, descubrimiento y energía.", 2, "INTENSIDAD: energía aventurera; favorece descubrimiento, movimiento y sensación de avance."),
    TENSE("tense", "Tensa", "Presión creciente y suspense.", 3, "INTENSIDAD: tensión creciente; administra la información y el ritmo para sostener el suspense."),
    ANGUISHED("anguished", "Angustiosa", "Presión emocional y sensación de peligro.", 4, "INTENSIDAD: presión emocional y sensación de peligro; reserva los picos para momentos que los merezcan.");

    companion object {
        fun fromKey(key: String?): NarratorIntensity = values().firstOrNull { it.key == key } ?: BALANCED
        fun fromLevel(level: Int): NarratorIntensity = values().firstOrNull { it.level == level } ?: BALANCED
    }
}

internal object NarratorDeliveryProfile {
    fun promptFor(toneKey: String?, intensityKey: String?): String =
        listOf(NarratorTone.fromKey(toneKey).promptInstruction, NarratorIntensity.fromKey(intensityKey).promptInstruction)
            .filter { it.isNotBlank() }
            .joinToString("\n")
}
