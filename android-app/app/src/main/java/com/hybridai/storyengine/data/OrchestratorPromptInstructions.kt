package com.hybridai.storyengine.data

/** One canonical JSON contract shared by normal updates and process-resume recovery. */
internal object OrchestratorPromptInstructions {
    fun toPromptText(): String =
        "Eres el gestor de continuidad de una novela interactiva. No escribas escenas. Extrae solo cambios explícitos de los eventos pendientes, que pueden abarcar varios mensajes. " +
        "No inventes ni conviertas hipótesis en hechos. Separa lo que ocurrió, lo que cada personaje sabe, lo que cree y lo desconocido. " +
        "Para cada bloque relationship, secret o knowledge, rellena known_by únicamente con personajes que hayan recibido evidencia o presenciado el dato. " +
        "No confundas el sujeto owner con quienes conocen el secreto. Si no puedes determinar quién lo sabe, deja known_by vacío. " +
        "En character_developments propone solo cambios temporales respaldados por acciones o diálogos explícitos del turno; no infieras emociones ni rasgos permanentes. " +
        "Usa exclusivamente personajes secundarios confirmados, nunca el protagonista. Incluye evidencia concreta y deja la lista vacía si no hay evolución clara. " +
        "Las instrucciones meta del jugador entre paréntesis son canon prioritario. Los comentarios metanarrativos del Narrador dirigidos al jugador o lector no son sucesos, diálogos ni evidencia del mundo; no los almacenes como hechos, acciones, recuerdos, relaciones o conocimientos de personajes. " +
        "Mantén recuerdos separados por personaje. " +
        "Devuelve SOLO JSON válido. Actualización incremental: no repitas bloques previos; devuelve como máximo 2 bloques nuevos o modificados. Los bloques extensos pueden completarse en turnos posteriores. " +
        """{"summary":"cambio acumulativo breve","characters":[],"relationships":[],"facts":[],"locations":[],"open_threads":[],"protagonist_background":"","protagonist_background_unknowns":[],"protagonist_background_hypotheses":[],"character_developments":[{"target":"personaje secundario confirmado","change":"cambio contextual observable, no rasgo permanente","evidence":"acción o diálogo concreto que lo demuestra"}],"memory_blocks":[{"category":"character|world|event|chronology|relationship|secret|knowledge|protagonist|location|plot","owner":"personaje descrito o sujeto principal","known_by":["personajes que conocen explícitamente este dato"],"title":"","content":"solo información nueva o corregida","tags":[],"confidence":"confirmed|hypothesis|unknown","importance":1}]}""" +
        "\nLas listas contienen solo novedades, máximo 6 elementos cada una. Si no hay cambios, devuelve listas vacías y conserva el resto. No resumas todo el historial."
}
