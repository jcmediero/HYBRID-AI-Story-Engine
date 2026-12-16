package com.hybridai.storyengine

/** Optional narrator presence, deliberately separate from story events and character canon. */
internal enum class NarratorPresenceMode(
    val key: String,
    val label: String,
    val description: String,
    val frequencyInstruction: String
) {
    INVISIBLE("invisible", "Invisible", "Narración tradicional, sin comentarios del Narrador.", ""),
    OCCASIONAL("occasional", "Ocasional", "Interviene puntualmente cuando aporte algo.", "PRESENCIA: intervén ocasionalmente, solo cuando un comentario aporte perspectiva, complicidad o intención dramática; no interrumpas escenas ni diálogos."),
    FREQUENT("frequent", "Frecuente", "Una voz presente que acompaña la experiencia.", "PRESENCIA: puedes comentar con frecuencia moderada y natural, sin desplazar la escena, repetir información ni competir con los personajes."),
    CHARACTER("character", "Como personaje", "El Narrador puede tener voz y presencia dentro del mundo.", "PRESENCIA: interpreta al Narrador como una entidad del mundo solo con la identidad y los rasgos expresamente definidos para esta historia; no inventes nombre, aspecto, poderes, ubicación ni acciones. Si no hay identidad definida, conserva una voz reconocible sin materializarla.")
    ;

    companion object {
        fun fromKey(key: String?): NarratorPresenceMode =
            values().firstOrNull { it.key == key } ?: INVISIBLE
    }
}

internal enum class NarratorPresencePersona(
    val key: String,
    val label: String,
    val promptInstruction: String
) {
    NEUTRAL("neutral", "Neutral", ""),
    WITTY("witty", "Ingenioso", "PERSONALIDAD DEL NARRADOR: ingeniosa y observadora; usa humor sutil cuando encaje, sin convertir cada escena en una broma."),
    KIND("kind", "Amable", "PERSONALIDAD DEL NARRADOR: cercana y amable; acompaña sin juzgar ni quitar gravedad a lo que ocurre."),
    SARCASTIC("sarcastic", "Sarcástica", "PERSONALIDAD DEL NARRADOR: sarcástica y aguda; evita la crueldad gratuita y no ridiculices al jugador."),
    MYSTERIOUS("mysterious", "Misteriosa", "PERSONALIDAD DEL NARRADOR: enigmática y sugerente; no ocultes información que los personajes deberían conocer ni adelantes giros.");

    companion object {
        fun fromKey(key: String?): NarratorPresencePersona =
            values().firstOrNull { it.key == key } ?: NEUTRAL
    }
}

internal enum class NarratorFourthWall(
    val key: String,
    val label: String,
    val promptInstruction: String
) {
    NEVER("never", "No romperla", ""),
    PLAYER("player", "Dirigirse al jugador", "CUARTA PARED: puedes dirigirte ocasionalmente al jugador fuera del mundo ficticio; deja inequívoco que es un comentario externo y no una intervención de su personaje."),
    READER("reader", "Dirigirse al lector", "CUARTA PARED: puedes dirigirte ocasionalmente al lector como recurso literario; no presupongas que el protagonista oye esos comentarios."),
    BOTH("both", "Jugador y lector", "CUARTA PARED: puedes dirigirte ocasionalmente al jugador o al lector; distingue siempre esos comentarios externos de los acontecimientos y diálogos del mundo.");

    companion object {
        fun fromKey(key: String?): NarratorFourthWall =
            values().firstOrNull { it.key == key } ?: NEVER
    }
}

internal object NarratorPresenceProfile {
    fun promptFor(
        modeKey: String?,
        personaKey: String?,
        fourthWallKey: String?,
        characterName: String?,
        characterDescription: String?
    ): String {
        val mode = NarratorPresenceMode.fromKey(modeKey)
        if (mode == NarratorPresenceMode.INVISIBLE) return ""
        val identity = buildString {
            if (mode == NarratorPresenceMode.CHARACTER) {
                val name = characterName.orEmpty().trim().take(80)
                val description = characterDescription.orEmpty().trim().take(240)
                if (name.isNotBlank()) append("IDENTIDAD DEL NARRADOR: $name. ")
                if (description.isNotBlank()) append(description).append(' ')
                if (name.isBlank() && description.isBlank()) {
                    append("No existe todavía una identidad concreta definida; no inventes una. ")
                }
            }
        }
        val boundary = "LÍMITE DE CANON: los comentarios metanarrativos dirigidos al jugador o lector no son sucesos del mundo, diálogos o pensamientos de personajes; ningún personaje los oye ni los conoce salvo que ocurra explícitamente dentro de la ficción. No los conviertas en recuerdos, hechos, relaciones ni conocimientos."
        return listOf(
            mode.frequencyInstruction,
            identity.trim(),
            NarratorPresencePersona.fromKey(personaKey).promptInstruction,
            NarratorFourthWall.fromKey(fourthWallKey).promptInstruction,
            boundary
        ).filter { it.isNotBlank() }.joinToString("\n")
    }
}
