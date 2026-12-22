package com.hybridai.storyengine

import com.hybridai.storyengine.data.ChatMessage
import com.hybridai.storyengine.data.StoryCharacter
import com.hybridai.storyengine.data.StoryMemoryBlock
import com.hybridai.storyengine.data.WorldEventRecord
import java.text.Normalizer
import java.util.Locale

/** Reusable, immutable scene state for all deterministic decisions in one Narrator turn. */
internal data class SceneTurnProjection(
    val preparedCharacters: List<NarratorTurnControlContextBuilder.PreparedCharacter>,
    val allNames: List<NarratorTurnControlContextBuilder.NamePattern>,
    val presenceProjection: NarratorTurnControlContextBuilder.PresenceProjection
)


/**
 * Adds a small deterministic control layer to the Narrator turn.
 *
 * Player-authored entrances/exits are projected deterministically. Narrator-created
 * transitions are accepted only through the evidence-validated event ledger; raw
 * assistant prose is never treated as canonical presence on its own.
 */
internal object NarratorTurnControlContextBuilder {

    internal data class NamePattern(
        val normalized: String,
        val boundary: Regex,
        val directPunctuation: Regex,
        val directVerb: Regex,
        val explicitReference: Regex
    )

    internal data class PreparedCharacter(
        val character: StoryCharacter,
        val names: List<NamePattern>
    )

    private data class PresenceVerb(val pattern: Regex, val present: Boolean)
    private data class SceneAnchor(val sequence: Long, val location: String)

    private val DEPARTURE_VERBS = listOf(
        "se va", "se van", "se fue", "se fueron", "se marcha", "se marcho", "se marchan",
        "se marcharon", "parte", "partio", "desaparece", "desaparecio", "sale", "salio",
        "abandona", "abandono", "se retira", "se retiran", "se retiro",
        "se marcha por", "ve a la", "ve al", "ve hacia", "ve hasta", "vete a", "id a", "marcha",
        "marchad", "marchen", "marchaos", "retirate", "retiren", "retiraos", "dirigete a", "te marches", "te retires", "marchate", "vete", "sal de", "abandona la sala", "abandona el lugar",
        "acude a", "guiad a", "guia a", "guiara a", "guiaras a",
        "esta fuera", "esta fuera de escena", "esta ausente", "permanece fuera", "se encuentra fuera", "sigue fuera"
    ).map { PresenceVerb(Regex("(?<![\\p{L}\\p{N}])${Regex.escape(it)}(?![\\p{L}\\p{N}])"), false) }

    private val ARRIVAL_VERBS = listOf(
        "aparece", "aparecio", "entro", "entra", "llego", "llega",
        "regresa", "regreso", "volvio", "vuelve", "se acerco",
        "se unio", "acudio", "acompaname", "acompanadme", "ven", "venid", "unete",
        "lo trae", "la trae", "los trae", "las trae", "lo trajo", "la trajo", "los trajo", "las trajo",
        "esta aqui", "esta presente", "permanece aqui", "permanece presente",
        "se encuentra aqui", "se encuentra presente", "sigue aqui", "continua aqui"
    ).map { PresenceVerb(Regex("(?<![\\p{L}\\p{N}])${Regex.escape(it)}(?![\\p{L}\\p{N}])"), true) }

    private val SUMMON_VERB_PATTERN = Regex(
        "\\b(?:trae|traeme|traed|traedme|traigan|traiganme|traigas|traigais|convoca|convocad|convoquen|convoques|llama|llamad|llamen|llames|haz venir|haced venir)\\b"
    )
    private val SUMMON_IMPERATIVE_PATTERN = Regex(
        "^\\s*(?:trae|traeme|traed|traedme|traigan|traiganme|convoca|convocad|convoquen|llama|llamad|llamen|haz venir|haced venir)\\b"
    )
    private val PRESENCE_VERBS = DEPARTURE_VERBS + ARRIVAL_VERBS
    // A vocative imperative is an order, not proof that the NPC has moved.
    private val DIRECT_PRESENCE_ORDER_PATTERN = Regex(
        """^\s*[:,]\s*(?:tu\s+)?(?:ve(?:\s+(?:a\s+la|al|hacia|hasta))?|vete(?:\s+a)?|id(?:\s+a)?|marcha|marchad|marchen|marchaos|retirate|retiren|retiraos|dirigete|te\s+marches|te\s+retires|marchate|sal|salid|sale|parte|partid|abandona|abandonad|acude|acudid|guia|guiad|guiara|guiaras|entra|entrad|entren|llega|llegad|lleguen|pasa|pasad|pasen|presentate|presentaos|incorporate|incorporaos|unete|unios|acercate|acercaos|vuelve|regresa|destruye|destruid|destruyan|ataca|atacad|ataquen|defiende|defended|defiendan|vigila|vigilad|vigilen|protege|proteged|protejan|refuerza|reforzad|refuercen|investiga|investigad|investiguen|comunica|comunicad|comuniquen|convoca|convocad|convoquen|envia|enviad|envien|asigna|asignad|asignen|prepara|preparad|preparen|despliega|desplegad|desplieguen|construye|construid|construyan|recluta|reclutad|recluten|reune|reunid|reunan|negocia|negociad|negocien|escolta|escoltad|escolten|captura|capturad|capturen|abre|abrid|abran|cierra|cerrad|cierren|evacua|evacuad|evacuen|reparte|repartid|repartan|divide|dividid|dividan|reagrupa|reagrupad|reagrupen|espera|esperad|esperen|manten|mantened|mantengan|reten|retened|retengan|custodia|custodiad|custodien)\b"""
    )
    private val UNAMBIGUOUS_MOVEMENT_ORDER_PATTERN = Regex(
        """^\s*(?:[, :]\s*)?(?:vete(?:\s+a)?|dirigete(?:\s+a)?|te\s+marches|te\s+retires|marchate|marchad|marchen|marchaos|retirate|retiren|retiraos|unete|unios|acercate|acercaos|guiad|id(?:\s+a)?)\b"""
    )
    private val DIRECT_SUMMON_AFTER_NAME_PATTERN = Regex(
        """^\s*[:,]\s*(?:(?:ven|venid)(?:\s+(?:conmigo|con\s+(?:nosotros|nosotras)|a(?:\s+(?:la|el))?|al|hacia|hasta|aqui|aca))?|(?:acompaname|acompanadme|unete(?:\s+a\s+(?:nosotros|nosotras))?|unios(?:\s+a\s+(?:nosotros|nosotras))?|acercate|acercaos|acude|acudid|presentate|presentaos|incorporate|incorporaos|vuelve|volved|vuelvan|regresa|regresad|regresen)|(?:entra|entrad|entren)(?:\s+(?:en|a|al))?)\b"""
    )
    private val VOCATIVE_SUMMON_WITH_PUNCTUATION_PATTERN = Regex(
        """^\s*[:,]\s*(?:acude|acudid|vuelve|regresa|entra|entrad|entren|llega|llegad|lleguen|pasa|pasad|pasen)\s+(?:a|al|en|hacia|hasta)\b"""
    )
    private val SUMMON_BEFORE_NAME_PATTERN = Regex(
        """\b(?:ven|venid)\s+(?:a(?:\s+(?:la|el))?|al|hacia|hasta|aqui|aca)[^.!?]{0,40}[, :]\s*$"""
    )
    private val EXCLUSIVE_PAIR_PATTERN = Regex(
        "\\bsolo nosotros\\b|\\bsolo tu y yo\\b|\\bsolo ella y yo\\b|\\bsolo el y yo\\b"
    )
    private val MARKED_REPORT_PATTERN = Regex(
        "\\b(?:dijo que|informa que|afirma que|explica que|cuenta que|pregunta si|vio como|escucho que|ve a|mira a|observa a|encuentra a|llama a|ordena a|manda a|pide a|habla con)\\b"
    )
    private val GROUP_DEBATE_CUE_PATTERN = Regex(
        """\b(?:debat\w*|discut\w*|deliber\w*|entre\s+todos|consejo(?:\s+de\s+guerra)?)\b"""
    )
    private val ORDER_CUE_PATTERN = Regex(
        "\\b(?:quiero que|necesito que|te ordeno que|os ordeno que|ordeno que|ordeno|ordenad|marchad|marchen|ven|venid|acude|acudid|entra|entrad|entren|llega|llegad|lleguen|pasa|pasad|pasen|presentate|presentaos|incorporate|incorporaos|vuelve|regresa|acercate|acercaos|unete|unios|destruye|destruid|destruyan|ataca|atacad|ataquen|defiende|defended|defiendan|vigila|vigilad|vigilen|guia|guiad|guiara|guiaras|ve a la|ve al|ve hacia|ve hasta|vete a|id a|trae|traed|traigan|lleva|llevad|retira|retirad|protege|proteged|refuerza|reforzad|investiga|investigad|comunica|comunicad|convoca|convocad|envia|enviad|asigna|asignad|acompaname|acompanadme|prepara|preparad|preparen|despliega|desplegad|desplieguen|construye|construid|construyan|recluta|reclutad|recluten|reune|reunid|reunan|negocia|negociad|negocien|escolta|escoltad|escolten|captura|capturad|capturen|abre|abrid|abran|cierra|cerrad|cierren|evacua|evacuad|evacuen|reparte|repartid|repartan|divide|dividid|dividan|reagrupa|reagrupad|reagrupen|espera|esperad|esperen|manten|mantened|mantengan|reten|retened|retengan|custodia|custodiad|custodien)\\b"
    )
    private val COORDINATION_WORDS_PATTERN = Regex("\\b(?:y|e|a|al|oye|escucha|digo)\\b")
    private val COORDINATED_ADDRESS_CUE_PATTERN = Regex(
        "\\b(?:ahora\\s+(?:tu|vosotros|vosotras|ustedes)|informadme|informame|informenme|reportadme|reportame|habladme|hablame|decidme|contadme|responde|responded|respondan|dime|dame|ataca|atacad|destruye|destruid|destruyan|defiende|defended|defiendan|protege|proteged|refuerza|reforzad|investiga|investigad|comunica|comunicad|convoca|convocad|envia|enviad|asigna|asignad|marcha|marchad|marchen|retira|retirad|guia|guiad|vigila|vigilad|cuentame|explicame|contesta|contestad)\\b"
    )
    private val NON_WORD_PATTERN = Regex("[^\\p{L}\\p{N}]+")
    // Only player-authored, explicit first-person scene statements establish the
    // active location. NPC whereabouts and narrator claims cannot move this anchor.
    private val EXPLICIT_SCENE_ANCHOR_PATTERN = Regex(
        """(?:^|[.!?]\s+)(?:ahora\s+)?(?:estoy|estamos|me\s+encuentro|nos\s+encontramos|me\s+hallo|nos\s+hallamos)\s+(?:en|dentro\s+de|dentro\s+del|dentro\s+de\s+la)\s+([^.!?;]+)"""
    )
    private val LEADING_LOCATION_ARTICLE_PATTERN = Regex("^(?:el|la|los|las|un|una|unos|unas)\\s+")
    private val DIACRITICS_PATTERN = Regex("\\p{Mn}+")
    private val WHITESPACE_PATTERN = Regex("\\s+")

    private val PRIVATE_INTERACTION_PATTERN = Regex(
        "\\b(?:al oido|en privado|en secreto|a solas|en voz baja|susurra|susurrando|confidencial|confidencialmente|que nadie mas escuche|que nadie oiga|que nadie escuche|que nadie(?: mas)? lo (?:oiga|escuche)|para que nadie(?: mas)? lo (?:oiga|escuche)|sin que nadie(?: mas)? lo (?:oiga|escuche)|sin que los demas lo (?:oigan|escuchen)|que los demas no se enteren|para que los demas no se enteren|sin que los demas se enteren|sin que los demas escuchen|sin que nadie escuche|sin que nadie se entere|no quiero que los demas oigan)\\b"
    )
    private val PRIVATE_REFERENCE_PATTERN = Regex(
        "\\b(?:haz lo mism[ol]|hazlo igual|haz lo mismo que|lo mismo que antes|igual que antes|de la misma forma|del mismo modo|tambien tu|tu tambien|como antes|repitelo|repite lo mismo|haz lo que hizo)\\b"
    )
    private val SHORT_VOCATIVE_PREFIX_PATTERN = Regex(
        "(?:^|[,;]\\s*)([\\p{L}]{3,})(?=\\s*(?:[,!:]|\\s+(?:haz|haced|hagan|ven|venid|venga|acercate|acercaos|escucha|escuchad|responde|responded|informame|informadme|cuentame|contadme|dime|decidme|explicame|explicadme|hablame|habladme)\\b))"
    )

    // Supports a Spanish vocative placed after the question: "¿Qué insinúas, Liana?"
    // Require a question plus a second-person/interrogative cue to avoid treating
    // ordinary mentions such as "¿Qué sabes de Liana?" as direct address.
    private val POSTPOSED_VOCATIVE_QUESTION_CUE_PATTERN = Regex(
        "\\b(?:que|como|por que|quien|cual|donde|cuando)\\b.{0,80}\\b(?:insinuas|quieres|dices|respondes|explicas|cuentas|propones|sugieres|piensas|crees|opinas|pretendes|buscas|sabes|entiendes|recuerdas|admites|niegas|consideras|recomiendas|ordenas|aconsejas|harias|puedes|necesitas|prefieres|esperas|tienes|eres|estas|vas|ves|has)\\b$"
    )
    private val NON_VOCATIVE_TRAILING_WORD_PATTERN = Regex(
        "\\b(?:a|al|de|del|con|sobre|para|por|en|entre|hacia|contra|el|la|los|las|un|una|unos|unas)\\s*$"
    )

    fun createSceneProjection(
        characters: List<StoryCharacter>,
        history: List<ChatMessage>,
        currentAction: String,
        rawCurrentInput: String = "",
        worldEventBlocks: List<StoryMemoryBlock> = emptyList()
    ): SceneTurnProjection {
        val prepared = characters.map { character ->
            PreparedCharacter(
                character = character,
                names = character.names().mapNotNull(::prepareName).distinctBy { it.normalized }
            )
        }
        val allNames = prepared.flatMap { it.names }
        val projection = projectPresence(
            prepared = prepared,
            allNames = allNames,
            history = history,
            currentText = rawCurrentInput.ifBlank { currentAction },
            worldEventBlocks = worldEventBlocks
        )
        return SceneTurnProjection(prepared, allNames, projection)
    }

    fun build(
        characters: List<StoryCharacter>,
        history: List<ChatMessage>,
        currentAction: String,
        rawCurrentInput: String = "",
        isContinuation: Boolean = false,
        privateInteractionRecipients: List<String> = emptyList(),
        worldEventBlocks: List<StoryMemoryBlock> = emptyList(),
        sceneProjection: SceneTurnProjection? = null
    ): String {
        if (characters.isEmpty()) return ""

        val resolvedProjection = sceneProjection ?: createSceneProjection(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = rawCurrentInput,
            worldEventBlocks = worldEventBlocks
        )
        val preparedCharacters = resolvedProjection.preparedCharacters
        val allNames = resolvedProjection.allNames
        val projection = resolvedProjection.presenceProjection
        val presence = projection.presence
        val pendingSummons = projection.pendingSummons

        // Resolve names against the complete raw turn: latestPlayerAction is capped for prompt size.
        // Parenthetical directions are meta-instructions, not direct spoken address.
        val addressingText = rawCurrentInput.takeIf { it.isNotBlank() }?.let {
            Regex("""\([^()]*\)""").replace(it, " ")
                .replace(WHITESPACE_PATTERN, " ").trim()
        } ?: currentAction
        val addressed = directlyAddressedCharacters(addressingText, preparedCharacters, allNames)
            .filter { presence[it.character.id] != false }
        val privateIntentInCurrentAction = hasExplicitPrivateIntent(addressingText)
        val privateRecipients = when {
            privateIntentInCurrentAction && addressed.isNotEmpty() -> addressed.map { it.character.name }
            privateInteractionRecipients.isNotEmpty() -> privateInteractionRecipients.distinct()
            else -> emptyList()
        }
        val lines = mutableListOf<String>()
        // Permanent sovereignty and NPC-autonomy contracts already live in
        // NarratorCoreRules. Do not duplicate them in every turn: keep this
        // context focused on dynamic facts (addressed NPCs and scene presence).
        if (ORDER_CUE_PATTERN.containsMatchIn(normalize(addressingText))) {
            lines += "FIDELIDAD A LAS ÓRDENES: conserva exactamente destinatarios, objetivo, cantidades, reparto de tropas o recursos, destino y plazo indicados por el jugador. Nunca cambies cifras ni reasignes recursos. Una orden no equivale a una misión cumplida: narra su aceptación, preparación o inicio, pero no declares victoria, destrucción, rendición ni otros resultados futuros como hechos consumados sin que la historia los haya mostrado."
        }
        if (addressed.isNotEmpty()) {
            val names = addressed.joinToString(", ") { it.character.name }
            lines += "INTERLOCUTORES DIRECTOS: $names."
            val requiredSpeakerBlocks = addressed.joinToString(" ") { npc ->
                "[[D:${npc.character.name}]]respuesta propia de ${npc.character.name}[[/D]]"
            }
            lines += "FORMATO DE RESPUESTA OBLIGATORIO: emite un bloque independiente por cada interlocutor, en este orden y con estos nombres canónicos exactos: $requiredSpeakerBlocks. No omitas ni combines voces. Cada NPC responde directamente en voz propia y aporta información, criterio o acción que le corresponda según su ficha y conocimiento. No sustituyas sus respuestas por una paráfrasis del Narrador ni por una descripción de Alexander. No repitas la pregunta. Si un interlocutor está ausente o carece de información, expresa ese impedimento dentro de su propio bloque sin hacerlo aparecer ni inventar datos."
        }

        if (privateRecipients.isNotEmpty()) {
            val privateRecipientNames = privateRecipients.joinToString(", ")
            lines += "INTERACCIÓN PRIVADA: Destinatarios exclusivos: $privateRecipientNames. Las palabras solo llegan a $privateRecipientNames y su respuesta solo es oída por esos destinatarios. Los demás personajes, aunque estén presentes, no pueden oír, responder, reaccionar ni conocer el contenido salvo que la escena establezca explícitamente que lo han escuchado. No generes respuestas públicas ni reveles el contenido del susurro a otros NPC. Las conversaciones privadas previas con otros personajes siguen siendo secretas: no transfieras su contenido a este destinatario salvo que el jugador se lo comunique explícitamente en esta intervención."
        }

        val absent = preparedCharacters.filter { presence[it.character.id] == false }
        val present = preparedCharacters.filter { presence[it.character.id] == true }
        val awaitingArrival = preparedCharacters.filter { it.character.id in pendingSummons && presence[it.character.id] == false }
        if (absent.isNotEmpty()) {
            lines += "FUERA DE ESCENA SEGÚN EL ESTADO CANÓNICO: ${absent.joinToString(", ") { it.character.name }}. No los hagas aparecer, hablar ni actuar en esta escena hasta que una entrada posterior del jugador o un acontecimiento narrado con evidencia confirme su regreso."
        }
        if (awaitingArrival.isNotEmpty()) {
            lines += "CONVOCATORIA PENDIENTE DEL JUGADOR: ${awaitingArrival.joinToString(", ") { it.character.name }}. La orden solicita traerlos a esta escena; narra que la convocatoria se pone en marcha o un impedimento coherente, pero no finjas que ya han llegado ni les atribuyas diálogo antes de que el jugador o un acontecimiento confirmado establezca su entrada."
        }
        if (present.isNotEmpty()) {
            val currentInput = normalize(rawCurrentInput.ifBlank { currentAction })
            if (isExclusivePair(currentInput)) {
                lines += "ÚNICOS PERSONAJES DEL REPARTO PRESENTES EN ESTA ESCENA: ${present.joinToString(", ") { it.character.name }}. Respeta esta exclusividad."
            } else {
                lines += "PRESENCIA CONFIRMADA EN EL ESTADO CANÓNICO: ${present.joinToString(", ") { it.character.name }}. Están en la escena actual; su presencia no obliga a que hablen."
            }
            if (
                addressed.isEmpty() &&
                privateRecipients.isEmpty() &&
                present.size >= 2 &&
                GROUP_DEBATE_CUE_PATTERN.containsMatchIn(currentInput)
            ) {
                val available = present.joinToString(", ") { it.character.name }
                lines += "DEBATE GRUPAL SOLICITADO. Voces disponibles y presentes: $available. Elige solo 2 o 3 personajes pertinentes al asunto; no hagas hablar a todos ni a ausentes. Emite una intervención por personaje con [[D:Nombre]]...[[/D]], sin repetir personaje ni respuesta. Cada intervención debe reaccionar a un argumento anterior, aportar una postura propia y, cuando proceda, discrepar con razones. Propón medidas concretas con objetivo, coste o riesgo; evita monólogos independientes, máximas y metáforas. Cierra con una síntesis operativa, sin decidir por Alexander."
            }
        }

        if (isContinuation) {
            lines += "CONTINUACIÓN SIN NUEVA ACCIÓN DEL JUGADOR: no reinicies la escena ni repitas la respuesta anterior; añade únicamente un avance nuevo y coherente con el estado actual."
        }
        return lines.joinToString("\n")
    }

    /**
     * Returns NPCs whose identities should be available for the current scene.
     * This is deliberately separate from dialogue routing: being present does
     * not force an NPC to speak. Player presence statements and evidence-validated
     * world events establish scene membership; raw narrator prose and NPC claims
     * cannot validate their own potentially mistaken entrances.
     */
    /** Resolve canonical NPC names directly addressed by the current player turn. */
    fun directlyAddressedCharacterNames(
        characters: List<StoryCharacter>,
        currentAction: String,
        rawCurrentInput: String = ""
    ): List<String> {
        if (characters.isEmpty()) return emptyList()
        val preparedCharacters = characters.map { character ->
            PreparedCharacter(
                character = character,
                names = character.names().mapNotNull(::prepareName).distinctBy { it.normalized }
            )
        }
        val allNames = preparedCharacters.flatMap { it.names }
        val addressingText = rawCurrentInput.takeIf { it.isNotBlank() }?.let {
            Regex("""\([^()]*\)""").replace(it, " ")
                .replace(WHITESPACE_PATTERN, " ").trim()
        } ?: currentAction
        return directlyAddressedCharacters(addressingText, preparedCharacters, allNames)
            .map { it.character.name }
    }

    fun sceneCharacterNames(
        characters: List<StoryCharacter>,
        history: List<ChatMessage>,
        currentAction: String,
        rawCurrentInput: String = "",
        worldEventBlocks: List<StoryMemoryBlock> = emptyList(),
        sceneProjection: SceneTurnProjection? = null
    ): List<String> {
        if (characters.isEmpty()) return emptyList()
        val resolvedProjection = sceneProjection ?: createSceneProjection(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = rawCurrentInput,
            worldEventBlocks = worldEventBlocks
        )
        val prepared = resolvedProjection.preparedCharacters
        val allNames = resolvedProjection.allNames
        val presence = resolvedProjection.presenceProjection.presence

        val addressingText = rawCurrentInput.takeIf { it.isNotBlank() }?.let {
            Regex("""\([^()]*\)""").replace(it, " ")
                .replace(WHITESPACE_PATTERN, " ").trim()
        } ?: currentAction
        val directlyAddressed = directlyAddressedCharacters(addressingText, prepared, allNames)
            .filter { presence[it.character.id] != false }
        return (directlyAddressed.map { it.character.name } +
            prepared.filter { presence[it.character.id] == true }.map { it.character.name })
            .distinct()
    }

    /**
     * Returns the only NPCs allowed to own dialogue in an explicitly routed turn.
     * Null leaves ordinary open-scene dialogue unrestricted. An empty list means
     * the requested NPC is canonically absent and no NPC may answer in their place.
     */
    fun expectedDialogueSpeakerNames(
        characters: List<StoryCharacter>,
        history: List<ChatMessage>,
        currentAction: String,
        rawCurrentInput: String = "",
        worldEventBlocks: List<StoryMemoryBlock> = emptyList()
    ): List<String>? {
        if (characters.isEmpty()) return null
        val addressed = directlyAddressedCharacterNames(
            characters = characters,
            currentAction = currentAction,
            rawCurrentInput = rawCurrentInput
        )
        val present = sceneCharacterNames(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = rawCurrentInput,
            worldEventBlocks = worldEventBlocks
        )
        if (addressed.isNotEmpty()) {
            val presentKeys = present.map(::normalize).toSet()
            return addressed.filter { normalize(it) in presentKeys }
        }
        val effectiveText = normalize(rawCurrentInput.ifBlank { currentAction })
        return if (GROUP_DEBATE_CUE_PATTERN.containsMatchIn(effectiveText) && present.isNotEmpty()) {
            present
        } else {
            null
        }
    }

    /**
     * A bring/summon order or a vocative "come here" command keeps an absent target
     * off-scene until a later confirmed arrival. It never erases an already-confirmed
     * presence merely because the player issued a movement order.
     * Plain narration such as "Belfish trae a Azazel" is not treated as an order.
     */
    private fun explicitlySummonedCharacterIds(
        text: String,
        characters: List<PreparedCharacter>
    ): Set<String> {
        val result = linkedSetOf<String>()
        val sentenceStarts = Regex("[.!?;]").findAll(text).map { it.range.last + 1 }.toList()
        characters.forEach { target ->
            target.names.forEach { targetName ->
                targetName.boundary.findAll(text).forEach targetLoop@{ targetMatch ->
                    val sentenceStart = sentenceStarts.lastOrNull { it <= targetMatch.range.first } ?: 0
                    val prefix = text.substring(sentenceStart, targetMatch.range.first)
                    val summon = SUMMON_VERB_PATTERN.findAll(prefix).lastOrNull() ?: return@targetLoop
                    val commandClause = prefix.substring(summon.range.first)
                    val beforeVerb = prefix.substring(0, summon.range.first)
                    val imperative = SUMMON_IMPERATIVE_PATTERN.containsMatchIn(
                        text.substring(sentenceStart, targetMatch.range.last + 1)
                    )
                    val addressedCommander = characters.any { commander ->
                        commander.character.id != target.character.id &&
                            commander.names.any { it.directPunctuation.containsMatchIn(beforeVerb) }
                    }
                    val requested = ORDER_CUE_PATTERN.containsMatchIn(beforeVerb)
                    if ((imperative || addressedCommander || requested) &&
                        !commandClause.contains(Regex("[.!?;]"))
                    ) {
                        result += target.character.id
                    }
                }
            }
        }
        return result
    }

    private fun explicitlyVocativeSummonCharacterIds(
        text: String,
        characters: List<PreparedCharacter>
    ): Set<String> {
        val result = linkedSetOf<String>()
        characters.forEach { target ->
            target.names.forEach { targetName ->
                targetName.boundary.findAll(text).forEach { targetMatch ->
                    val after = text.substring(
                        targetMatch.range.last + 1,
                        minOf(text.length, targetMatch.range.last + 81)
                    )
                    val before = text.substring(maxOf(0, targetMatch.range.first - 81), targetMatch.range.first)
                    if (DIRECT_SUMMON_AFTER_NAME_PATTERN.containsMatchIn(after) ||
                        VOCATIVE_SUMMON_WITH_PUNCTUATION_PATTERN.containsMatchIn(after) ||
                        SUMMON_BEFORE_NAME_PATTERN.containsMatchIn(before)
                    ) {
                        result += target.character.id
                    }
                }
            }
        }
        return result
    }

    private fun directlyAddressedCharacters(
        action: String,
        characters: List<PreparedCharacter>,
        allNames: List<NamePattern>
    ): List<PreparedCharacter> {
        if (action.isBlank()) return emptyList()
        val text = normalize(action)
        val matched = linkedSetOf<String>()

        characters.forEach { prepared ->
            prepared.names.forEach { name ->
                if (name.directPunctuation.containsMatchIn(text) ||
                    name.directVerb.containsMatchIn(text) ||
                    name.explicitReference.containsMatchIn(text)
                ) {
                    matched += prepared.character.id
                }
                name.boundary.findAll(text).forEach { nameMatch ->
                    val trailing = text.substring(nameMatch.range.last + 1)
                    val prefix = text.substring(0, nameMatch.range.first)
                        .trim().trimEnd(',', ':', ';').trim()
                    val isQuestion = '?' in text
                    if (isQuestion &&
                        trailing.matches(Regex("[\\\\s?!.,;:¡¿]*")) &&
                        !NON_VOCATIVE_TRAILING_WORD_PATTERN.containsMatchIn(prefix) &&
                        POSTPOSED_VOCATIVE_QUESTION_CUE_PATTERN.containsMatchIn(prefix)
                    ) {
                        matched += prepared.character.id
                    }
                }
            }
        }

        // A coordinated vocative such as "Murray y Belfish, informadme" must
        // select both characters, not just the name immediately before the comma.
        val boundaries = Regex("[.!?;:\\n]").findAll(text).map { it.range.last + 1 }.toList()
        Regex(",").findAll(text).forEach { comma ->
            val start = boundaries.lastOrNull { it <= comma.range.first } ?: 0
            val prefix = text.substring(start, comma.range.first).trim()
            if (prefix.isBlank()) return@forEach
            val namesInPrefix = characters.filter { prepared ->
                prepared.names.any { it.boundary.containsMatchIn(prefix) }
            }
            if (namesInPrefix.isEmpty()) return@forEach
            var residue = prefix
            allNames.forEach { name -> residue = name.boundary.replace(residue, " ") }
            residue = COORDINATION_WORDS_PATTERN.replace(residue, " ")
                .let { NON_WORD_PATTERN.replace(it, " ") }
                .trim()
            if (residue.isEmpty()) namesInPrefix.forEach { matched += it.character.id }
        }

        COORDINATED_ADDRESS_CUE_PATTERN.findAll(text).forEach { cue ->
            val start = boundaries.lastOrNull { it <= cue.range.first } ?: 0
            val prefix = text.substring(start, cue.range.first).trim()
            val namesInPrefix = characters.filter { prepared ->
                prepared.names.any { it.boundary.containsMatchIn(prefix) }
            }
            if (namesInPrefix.isEmpty()) return@forEach
            var residue = prefix
            allNames.forEach { name -> residue = name.boundary.replace(residue, " ") }
            residue = COORDINATION_WORDS_PATTERN.replace(residue, " ")
                .let { NON_WORD_PATTERN.replace(it, " ") }
                .trim()
            if (residue.isEmpty()) namesInPrefix.forEach { matched += it.character.id }
        }

        // Resolve a short, unambiguous vocative ("Bel, haz lo mismo") only
        // at a clear address boundary. Never guess when multiple NPCs share it.
        SHORT_VOCATIVE_PREFIX_PATTERN.findAll(text).forEach { match ->
            val prefix = match.groupValues[1]
            val candidates = characters.filter { prepared ->
                prepared.names.any { name ->
                    name.normalized.startsWith(prefix) && name.normalized.length > prefix.length
                }
            }
            if (candidates.size == 1) matched += candidates.single().character.id
        }

        fun firstMentionPosition(prepared: PreparedCharacter): Int {
            val exactPosition = prepared.names.mapNotNull { it.boundary.find(text)?.range?.first }.minOrNull()
                ?: Int.MAX_VALUE
            val shortPrefixPosition = SHORT_VOCATIVE_PREFIX_PATTERN.findAll(text)
                .filter { match ->
                    val prefix = match.groupValues[1]
                    val candidates = characters.filter { candidate ->
                        candidate.names.any { name ->
                            name.normalized.startsWith(prefix) && name.normalized.length > prefix.length
                        }
                    }
                    candidates.size == 1 && candidates.single().character.id == prepared.character.id
                }
                .map { it.range.first }
                .minOrNull() ?: Int.MAX_VALUE
            return minOf(exactPosition, shortPrefixPosition)
        }

        return characters.filter { it.character.id in matched }
            .sortedBy(::firstMentionPosition)
    }


    fun hasExplicitPrivateIntent(text: String): Boolean {
        val addressingText = Regex("""\([^()]*\)""").replace(text, " ")
            .replace(WHITESPACE_PATTERN, " ").trim()
        return PRIVATE_INTERACTION_PATTERN.containsMatchIn(normalize(addressingText))
    }

    /**
     * Resolves explicitly whispered-to characters without assuming that a name
     * mentioned in the sentence is a recipient. Unlike the scene projection,
     * this does not assert that the character is physically present.
     */
    fun explicitPrivateInteractionTargetNames(
        characters: List<StoryCharacter>,
        currentAction: String
    ): List<String> {
        val addressingText = Regex("""\([^()]*\)""").replace(currentAction, " ")
            .replace(WHITESPACE_PATTERN, " ").trim()
        if (!PRIVATE_INTERACTION_PATTERN.containsMatchIn(normalize(addressingText))) return emptyList()
        val prepared = characters.map { character ->
            PreparedCharacter(
                character = character,
                names = character.names().mapNotNull(::prepareName).distinctBy { it.normalized }
            )
        }
        val allNames = prepared.flatMap { it.names }
        return directlyAddressedCharacters(addressingText, prepared, allNames)
            .map { it.character.name }
            .distinct()
    }

    fun privateInteractionTargetNames(
        characters: List<StoryCharacter>,
        history: List<ChatMessage>,
        currentAction: String,
        rawCurrentInput: String = "",
        worldEventBlocks: List<StoryMemoryBlock> = emptyList(),
        sceneProjection: SceneTurnProjection? = null
    ): List<String> {
        val text = rawCurrentInput.takeIf { it.isNotBlank() } ?: currentAction
        val addressingText = Regex("""\([^()]*\)""").replace(text, " ")
            .replace(WHITESPACE_PATTERN, " ").trim()
        val normalizedCurrentText = normalize(addressingText)
        val explicitPrivateIntent = hasExplicitPrivateIntent(addressingText)
        val resolvedProjection = sceneProjection ?: createSceneProjection(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = rawCurrentInput,
            worldEventBlocks = worldEventBlocks
        )
        val prepared = resolvedProjection.preparedCharacters
        val allNames = resolvedProjection.allNames
        val addressed = directlyAddressedCharacters(addressingText, prepared, allNames)
        if (addressed.isEmpty()) return emptyList()

        val inheritsPreviousPrivateMode = if (
            !explicitPrivateIntent && PRIVATE_REFERENCE_PATTERN.containsMatchIn(normalizedCurrentText)
        ) {
            val currentUserIndex = history.indexOfLast {
                it.role == "user" && normalize(Regex("""\([^()]*\)""").replace(it.text, " ")) == normalizedCurrentText
            }
            val previousHistory = if (currentUserIndex >= 0) history.take(currentUserIndex) else history
            val previousPlayerAction = previousHistory.lastOrNull { it.role == "user" }?.text.orEmpty()
            val previousAddressingText = Regex("""\([^()]*\)""").replace(previousPlayerAction, " ")
                .replace(WHITESPACE_PATTERN, " ").trim()
            PRIVATE_INTERACTION_PATTERN.containsMatchIn(normalize(previousAddressingText)) &&
                directlyAddressedCharacters(previousAddressingText, prepared, allNames).isNotEmpty()
        } else {
            false
        }
        if (!explicitPrivateIntent && !inheritsPreviousPrivateMode) return emptyList()

        val presentOrAddressable = sceneCharacterNames(
            characters = characters,
            history = history,
            currentAction = currentAction,
            rawCurrentInput = rawCurrentInput,
            worldEventBlocks = worldEventBlocks,
            sceneProjection = sceneProjection
        ).toSet()
        return addressed.map { it.character.name }.filter { it in presentOrAddressable }.distinct()
    }

    private data class PlayerInput(val text: String, val sequence: Long)

    internal data class PresenceProjection(
        val presence: LinkedHashMap<String, Boolean>,
        val pendingSummons: LinkedHashSet<String>
    )

    /**
     * Merge explicit player statements with validated narrator events in story order.
     * Raw assistant messages are never parsed here; only event records with a source
     * sequence and exact evidence can update scene membership.
     */
    private fun projectPresence(
        prepared: List<PreparedCharacter>,
        allNames: List<NamePattern>,
        history: List<ChatMessage>,
        currentText: String,
        worldEventBlocks: List<StoryMemoryBlock>
    ): PresenceProjection {
        val playerInputs = history.filter { it.role == "user" }.mapIndexed { index, message ->
            PlayerInput(message.text, message.sequence.takeIf { it > 0L } ?: (index + 1L))
        }.toMutableList()
        if (currentText.isNotBlank() && playerInputs.lastOrNull()?.text != currentText) {
            val nextSequence = maxOf(
                history.maxOfOrNull { it.sequence } ?: 0L,
                playerInputs.maxOfOrNull { it.sequence } ?: 0L
            ) + 1L
            playerInputs += PlayerInput(currentText, nextSequence)
        }

        val orderedPlayerInputs = playerInputs.sortedBy { it.sequence }
        val activeSceneAnchor = latestExplicitSceneAnchor(orderedPlayerInputs)
        val presence = linkedMapOf<String, Boolean>()
        val presenceSequence = linkedMapOf<String, Long>()
        val pendingSummons = linkedSetOf<String>()
        var previousSceneLocation: String? = null
        orderedPlayerInputs.forEach { input ->
            val sceneLocation = explicitSceneLocation(input.text)
            if (sceneLocation != null) {
                val previousLocation = previousSceneLocation
                if (previousLocation != null && !sameLocation(previousLocation, sceneLocation)) {
                    // A confirmed player scene transition invalidates old NPC presence.
                    // Characters can re-enter only through a new explicit statement or
                    // a validated arrival into the new active scene.
                    prepared.forEach { item ->
                        presence[item.character.id] = false
                        presenceSequence[item.character.id] = input.sequence
                    }
                    pendingSummons.clear()
                }
                previousSceneLocation = sceneLocation
            }
            val normalized = normalize(input.text)
            val summonedIds = explicitlySummonedCharacterIds(normalized, prepared) +
                explicitlyVocativeSummonCharacterIds(normalized, prepared)
            summonedIds.forEach { characterId ->
                if (presence[characterId] != true) {
                    presence[characterId] = false
                    presenceSequence[characterId] = input.sequence
                    pendingSummons += characterId
                }
            }
            if (isExclusivePair(normalized)) {
                prepared.forEach { item ->
                    val isPresent = item.names.any { it.boundary.containsMatchIn(normalized) }
                    presence[item.character.id] = isPresent
                    presenceSequence[item.character.id] = input.sequence
                    if (isPresent) pendingSummons.remove(item.character.id)
                }
            } else {
                prepared.forEach { item ->
                    // A direct summons is a pending instruction, not a completed arrival.
                    if (item.character.id in summonedIds) return@forEach
                    val event = latestPresenceEvent(normalized, item.names, allNames)
                    if (event != null) {
                        presence[item.character.id] = event
                        presenceSequence[item.character.id] = input.sequence
                        if (event) pendingSummons.remove(item.character.id)
                    }
                }
            }
        }

        worldEventBlocks.asSequence()
            .filter { it.category.equals("location", ignoreCase = true) }
            .mapNotNull { block -> block.worldEvent?.let { block to it } }
            .filter { (block, event) ->
                event.isValidForCategory(block.category, block.confidence) &&
                    block.confidence == "confirmed" &&
                    event.sourceRole in setOf("player", "narrator")
            }
            .sortedWith(
                compareBy<Pair<StoryMemoryBlock, WorldEventRecord>> { it.second.sourceSequence }
                    .thenBy { it.second.sourceOffset }
            )
            .forEach { (block, event) ->
                val owner = normalize(block.owner)
                val target = prepared.firstOrNull { item -> item.names.any { it.normalized == owner } }
                    ?: return@forEach
                if (event.sourceSequence < (presenceSequence[target.character.id] ?: 0L)) return@forEach
                // Ignore location events from before the latest player-authored
                // scene transition. A destination cannot redefine the active scene.
                if (activeSceneAnchor != null && event.sourceSequence < activeSceneAnchor.sequence) return@forEach
                val present = when (event.state) {
                    // Narration may explicitly establish that the NPC receives an order
                    // in this scene. A player order alone cannot summon an unknown NPC.
                    "ordered" -> when {
                        event.sourceRole == "narrator" && event.scenePresence == "present" -> true
                        event.sourceRole == "player" && event.scenePresence == "present" &&
                            presence[target.character.id] == true -> true
                        else -> null
                    }
                    "cancelled" -> when (event.scenePresence) {
                        "present" -> true
                        "absent" -> false
                        else -> null
                    }
                    // Physical arrival is not enough: its destination must match
                    // the latest independently established player-authored scene.
                    "arrived" -> event.scenePresence == "present" &&
                        activeSceneAnchor != null &&
                        sameLocation(event.destination, activeSceneAnchor.location)
                    "travelling" -> when {
                        event.scenePresence == "absent" -> false
                        event.scenePresence != "present" -> null
                        activeSceneAnchor == null -> null
                        sameLocation(event.origin, activeSceneAnchor.location) -> true
                        else -> false
                    }
                    else -> null // A provisional plan alone never changes scene presence.
                }
                if (present != null) {
                    presenceSequence[target.character.id] = event.sourceSequence
                    presence[target.character.id] = present
                }
                if (present == true || event.state == "cancelled") {
                    pendingSummons.remove(target.character.id)
                }
            }

        return PresenceProjection(presence, pendingSummons)
    }

    /** Returns true for an entrance and false for a departure, if either is explicit. */
    private fun latestPresenceEvent(
        text: String,
        names: List<NamePattern>,
        allNames: List<NamePattern>
    ): Boolean? {
        data class Event(val position: Int, val present: Boolean)
        val events = mutableListOf<Event>()
        names.forEach { name ->
            name.boundary.findAll(text).forEach { nameMatch ->
                PRESENCE_VERBS.forEach { verb ->
                    val after = text.substring(nameMatch.range.last + 1, minOf(text.length, nameMatch.range.last + 101))
                    val before = text.substring(maxOf(0, nameMatch.range.first - 100), nameMatch.range.first)
                    val afterMatch = verb.pattern.find(after)
                    if (afterMatch != null) {
                        val between = after.substring(0, afterMatch.range.first)
                        val anotherCharacter = allNames.any { other ->
                            other.normalized != name.normalized && other.boundary.containsMatchIn(between)
                        }
                        val coordinatedGroup = anotherCharacter && containsOnlyCoordinatedNames(between, allNames)
                        val bringsAnotherCharacter = anotherCharacter &&
                            Regex("\\b(?:va a por|fue a por|vuelve con|regresa con)\\b").containsMatchIn(between) &&
                            verb.pattern.pattern.contains("trae")
                        val reportedAction = MARKED_REPORT_PATTERN.containsMatchIn(between)
                        val directOrderPrefix = DIRECT_PRESENCE_ORDER_PATTERN.find(after)
                            ?: UNAMBIGUOUS_MOVEMENT_ORDER_PATTERN.find(after)
                        val coordinatedCommandPrefix = ORDER_CUE_PATTERN.find(after)
                        val coordinatedCommandLead = coordinatedCommandPrefix?.let {
                            after.substring(0, it.range.first)
                        }.orEmpty()
                        val namesInCommandLead = allNames.filter { it.boundary.containsMatchIn(coordinatedCommandLead) }
                        var commandLeadResidue = coordinatedCommandLead
                        allNames.forEach { commandLeadResidue = it.boundary.replace(commandLeadResidue, " ") }
                        commandLeadResidue = COORDINATION_WORDS_PATTERN.replace(commandLeadResidue, " ")
                            .let { NON_WORD_PATTERN.replace(it, " ") }
                            .trim()
                        val clearlyAddressedCommand = coordinatedCommandPrefix != null &&
                            coordinatedCommandPrefix.range.first < afterMatch.range.first &&
                            (coordinatedCommandLead.trimStart().startsWith(",") ||
                                coordinatedCommandLead.trimStart().startsWith(":") ||
                                (namesInCommandLead.isNotEmpty() && commandLeadResidue.isEmpty()))
                        val directMovementOrder =
                            (directOrderPrefix != null && afterMatch.range.first <= directOrderPrefix.range.last) ||
                                clearlyAddressedCommand
                        val precedingClause = before.substringAfterLast('.', before)
                            .substringAfterLast(';').substringAfterLast(':')
                        val reportedByAnother = allNames.any { other ->
                            other.normalized != name.normalized && other.boundary.containsMatchIn(precedingClause)
                        } && MARKED_REPORT_PATTERN.containsMatchIn(precedingClause)
                        if ((!anotherCharacter || coordinatedGroup || bringsAnotherCharacter) &&
                            !reportedAction &&
                            !reportedByAnother &&
                            !directMovementOrder &&
                            !isAmbiguousVisualMovement(verb, between)
                        ) {
                            val negated = endsWithNegation(between)
                            events += Event(nameMatch.range.first + afterMatch.range.first, if (negated) !verb.present else verb.present)
                        }
                    }
                    val beforeMatch = verb.pattern.findAll(before).lastOrNull()
                    if (beforeMatch != null) {
                        val between = before.substring(beforeMatch.range.last + 1)
                        val anotherCharacter = allNames.any { other ->
                            other.normalized != name.normalized && other.boundary.containsMatchIn(between)
                        }
                        val coordinatedGroup = anotherCharacter && containsOnlyCoordinatedNames(between, allNames)
                        val trailingVocative = Regex("""^\s*[, :]\s*$""").matches(between)
                        if ((!anotherCharacter || coordinatedGroup) && !trailingVocative) {
                            val negationPrefix = before.substring(0, beforeMatch.range.first)
                            val negated = endsWithNegation(negationPrefix)
                            events += Event(
                                nameMatch.range.first - (before.length - beforeMatch.range.first),
                                if (negated) !verb.present else verb.present
                            )
                        }
                    }
                }
            }
        }
        return events.maxByOrNull { it.position }?.present
    }

    private fun isAmbiguousVisualMovement(verb: PresenceVerb, textBetween: String): Boolean {
        val visualMovementPhrases = listOf("ve a la", "ve al", "ve hacia", "ve hasta")
        val isVisualPhrase = visualMovementPhrases.any { phrase ->
            verb.pattern.pattern.contains(phrase)
        }
        if (!isVisualPhrase) return false
        // "Murray, ve a la puerta" is a direct vocative/order.
        // "Murray ve a la puerta" can mean that Murray sees the door.
        val prefix = textBetween.trimEnd()
        return !prefix.endsWith(",") && !prefix.endsWith(":")
    }

    private fun endsWithNegation(text: String): Boolean =
        Regex("""(?:^|\s)(?:no|nunca|jamas)(?:\s+[\p{L}]+){0,2}$""").containsMatchIn(text.trim())

    private fun containsOnlyCoordinatedNames(text: String, allNames: List<NamePattern>): Boolean {
        var residue = text
        allNames.forEach { name -> residue = name.boundary.replace(residue, " ") }
        residue = COORDINATION_WORDS_PATTERN.replace(residue, " ")
            .let { NON_WORD_PATTERN.replace(it, " ") }
            .trim()
        if (residue.isEmpty()) return true
        // Do not infer a coordinated departure across an unrelated clause.
        return false
    }

    private fun isExclusivePair(text: String): Boolean =
        EXCLUSIVE_PAIR_PATTERN.containsMatchIn(text)

    private fun StoryCharacter.names(): List<String> =
        (listOf(name) + aliases).filter { it.isNotBlank() }.distinct()

    private fun prepareName(rawName: String): NamePattern? {
        val normalized = normalize(rawName)
        if (normalized.isBlank()) return null
        val escaped = Regex.escape(normalized)
        val boundary = Regex("(?<![\\p{L}\\p{N}])$escaped(?![\\p{L}\\p{N}])")
        return NamePattern(
            normalized = normalized,
            boundary = boundary,
            directPunctuation = Regex(
                "(?<![\\p{L}\\p{N}])$escaped(?![\\p{L}\\p{N}])\\s*[,!:]"
            ),
            directVerb = Regex(
                "(?<![\\p{L}\\p{N}])$escaped(?![\\p{L}\\p{N}])\\s+(?:responde|responded|respondeis|dime|dame|decid|di|informa|informe|reporta|reporte|habla|hablad|necesito|quiero|acompaname|acompanadme|ven|venid|guia|guiad|vigila|vigilad|explica|explicame|cuentame|contesta|contestad|informadme|informame|informenme|reportadme|reportame|hablame|habladme|decidme|contadme|(?:tu\\s+)?que\\s+(?:opinas|piensas|crees|dices|propones|sugieres|recomiendas|consideras|harias|prefieres|necesitas)|ataca|atacad|destruye|destruid|destruyan|defiende|defended|defiendan|protege|proteged|refuerza|reforzad|investiga|investigad|comunica|comunicad|convoca|convocad|envia|enviad|asigna|asignad|marcha|marchad|marchen|retira|retirad|al oido|en privado|a solas|ahora\\s+(?:tu|vosotros|vosotras|ustedes))\\b"
            ),
            explicitReference = Regex(
                "\\b(?:me dirijo a|pregunto a|preguntarle a|le pregunto a|hablo con|hablar con|quiero hablar con|necesito hablar con|converso con|conversar con|le digo a|decirle a|digo a|ordeno a|pido a|pedirle a|le pido a|solicito a|le solicito a|me acerco a|me aproximo a|susurro a|susurrar a|susurrarle a|le susurro a|llamo a|hablo en privado con|hablar en privado con|hablo al oido con|hablar al oido con)\\s+$escaped(?![\\p{L}\\p{N}])"
            )
        )
    }

    private fun explicitSceneLocation(text: String): String? =
        EXPLICIT_SCENE_ANCHOR_PATTERN.findAll(normalize(text))
            .lastOrNull()
            ?.groupValues
            ?.getOrNull(1)
            ?.let(::normalizeLocation)
            ?.takeIf { it.isNotBlank() && it.length <= 100 }

    private fun latestExplicitSceneAnchor(inputs: List<PlayerInput>): SceneAnchor? =
        inputs.mapNotNull { input ->
            explicitSceneLocation(input.text)?.let { SceneAnchor(input.sequence, it) }
        }.lastOrNull()

    private fun normalizeLocation(value: String): String =
        LEADING_LOCATION_ARTICLE_PATTERN.replaceFirst(
            NON_WORD_PATTERN.replace(normalize(value), " "),
            ""
        ).replace(WHITESPACE_PATTERN, " ").trim()

    private fun sameLocation(left: String, right: String): Boolean {
        val normalizedLeft = normalizeLocation(left)
        val normalizedRight = normalizeLocation(right)
        return normalizedLeft.isNotBlank() && normalizedLeft == normalizedRight
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(DIACRITICS_PATTERN, "")
            .replace(WHITESPACE_PATTERN, " ")
            .trim()
}
