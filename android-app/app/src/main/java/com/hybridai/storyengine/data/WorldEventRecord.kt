package com.hybridai.storyengine.data

import org.json.JSONObject

/**
 * Structured evidence for a durable world event.
 *
 * sourceSequence is the message's monotonic story-history sequence, not a wall-clock
 * timestamp. Evidence must be an exact substring of that source message before the
 * event can enter canonical memory.
 */
data class WorldEventRecord(
    val sourceSequence: Long,
    val sourceRole: String,
    /** Character offset of the exact evidence within its source message. */
    val sourceOffset: Int = 0,
    val state: String,
    val origin: String = "",
    val destination: String = "",
    val storyTime: String = "",
    val scenePresence: String = "unknown",
    val evidence: String,
    /** Exact earlier event sequence this correction replaces; never infer from title alone. */
    val supersedesSourceSequence: Long? = null,
    /** Exact character offset of the superseded evidence within that source message. */
    val supersedesSourceOffset: Int? = null
) {
    fun toJson(): JSONObject = JSONObject()
        .put("source_sequence", sourceSequence)
        .put("source_role", sourceRole)
        .put("source_offset", sourceOffset)
        .put("event_state", state)
        .put("origin", origin)
        .put("destination", destination)
        .put("story_time", storyTime)
        .put("scene_presence", scenePresence)
        .put("evidence", evidence)
        .apply {
            supersedesSourceSequence?.let { put("supersedes_source_sequence", it) }
            supersedesSourceOffset?.let { put("supersedes_source_offset", it) }
        }

    /** Bind the model's cited event to the exact pending message that supports it. */
    internal fun bindTo(message: RecoveryMessage): WorldEventRecord? {
        if (message.sequence != sourceSequence || message.isIncomplete || evidence.isBlank()) return null
        val evidenceOffset = message.text.indexOf(evidence)
        if (evidenceOffset < 0) return null
        // Without an explicit occurrence offset from the model, repeated identical
        // quotations are ambiguous. Reject rather than attach the event to the wrong
        // point in the story's chronology.
        if (message.text.indexOf(evidence, evidenceOffset + evidence.length) >= 0) return null
        val source = when (ChatSegmentKind.fromKey(message.segmentKind)) {
            ChatSegmentKind.PLAYER -> "player"
            ChatSegmentKind.CHARACTER_DIALOGUE -> "npc"
            ChatSegmentKind.NARRATION -> "narrator"
            ChatSegmentKind.NARRATOR_CHARACTER -> "narrator_character"
            ChatSegmentKind.NARRATOR_ASIDE -> "aside"
        }
        if (source == "aside") return null
        return copy(sourceRole = source, sourceOffset = evidenceOffset)
    }

    fun isValidForCategory(category: String, confidence: String): Boolean {
        if (confidence !in CONFIDENCE_STATES) return false
        if (sourceSequence <= 0L || evidence.isBlank() || evidence.length > MAX_EVIDENCE_CHARS) return false
        if (origin.length > MAX_LOCATION_CHARS || destination.length > MAX_LOCATION_CHARS) return false
        if (storyTime.length > MAX_STORY_TIME_CHARS) return false
        if (scenePresence !in SCENE_PRESENCE_STATES) return false
        if (sourceRole.isNotBlank() && sourceRole !in SOURCE_ROLES) return false
        if ((supersedesSourceSequence == null) != (supersedesSourceOffset == null)) return false
        if (state == "corrected" &&
            (category.trim().lowercase() !in setOf("event", "chronology") ||
                supersedesSourceSequence == null || supersedesSourceOffset == null)
        ) return false
        if (supersedesSourceSequence != null && supersedesSourceOffset != null &&
            (category.trim().lowercase() !in setOf("event", "chronology") ||
                state != "corrected" || supersedesSourceSequence <= 0L ||
                supersedesSourceOffset < 0 || supersedesSourceSequence >= sourceSequence)
        ) return false
        if (state == "provisional" && confidence == "confirmed") return false
        if (state == "provisional" && scenePresence != "unknown") return false
        if (state != "provisional" && confidence in setOf("hypothesis", "unknown")) return false
        if (category.trim().equals("location", ignoreCase = true) &&
            UNVERIFIED_LOCATION_CLAIM_PATTERN.containsMatchIn(evidence) &&
            state != "provisional"
        ) return false
        if (sourceRole in UNVERIFIED_DIALOGUE_SOURCES &&
            (state != "provisional" || confidence == "confirmed")
        ) return false
        if (sourceRole == "player" &&
            state in setOf("travelling", "arrived") &&
            EXPLICIT_PLAYER_MOVEMENT_ORDER_PATTERN.containsMatchIn(evidence)
        ) return false
        if (category.trim().equals("location", ignoreCase = true)) {
            val affirmativeEvidence = evidence.replace(NEGATED_MOVEMENT_STATE_PATTERN, " ")
            val claimsOngoingMovement = ONGOING_MOVEMENT_PATTERN.containsMatchIn(affirmativeEvidence)
            val explicitlyConfirmsArrival = COMPLETED_ARRIVAL_PATTERN.containsMatchIn(affirmativeEvidence)
            if (state == "arrived" && claimsOngoingMovement && !explicitlyConfirmsArrival) return false
            if (state == "travelling" && explicitlyConfirmsArrival) return false
            if (state == "ordered" &&
                (sourceRole != "player" || !EXPLICIT_PLAYER_MOVEMENT_ORDER_PATTERN.containsMatchIn(evidence))
            ) return false
            if (state == "cancelled" && !CANCELLED_MOVEMENT_PATTERN.containsMatchIn(affirmativeEvidence)) return false
        }
        return when (category.trim().lowercase()) {
            "location" -> state in LOCATION_STATES &&
                !(state == "provisional" && scenePresence != "unknown")
            "event", "chronology" -> state in EVENT_STATES && scenePresence == "unknown"
            else -> false
        }
    }

    companion object {
        const val MAX_EVIDENCE_CHARS = 120
        const val MAX_LOCATION_CHARS = 48
        const val MAX_STORY_TIME_CHARS = 32

        val LOCATION_STATES = setOf("ordered", "travelling", "arrived", "cancelled", "provisional")
        val EVENT_STATES = setOf("confirmed", "provisional", "corrected", "cancelled")
        private val CONFIDENCE_STATES = setOf("confirmed", "hypothesis", "unknown")
        val SCENE_PRESENCE_STATES = setOf("present", "absent", "unknown")
        private val SOURCE_ROLES = setOf("player", "narrator", "npc", "narrator_character")
        private val UNVERIFIED_DIALOGUE_SOURCES = setOf("npc", "narrator_character")
        private val UNVERIFIED_LOCATION_CLAIM_PATTERN = Regex(
            """\b(?:dice|dijo|dicen|afirma|afirmo|afirmó|afirman|asegura|aseguro|aseguró|aseguran|cree|creyo|creyó|creen|sostiene|sostuvo|declara|declaro|declaró|declaran|cuenta|conto|contó|confiesa|confeso|confesó|confiesan|menciona|menciono|mencionó|informa|informo|informó|reporta|reporto|reportó|comenta|comento|comentó|explica|explico|explicó|segun|según)\b""",
            RegexOption.IGNORE_CASE
        )

        private val EXPLICIT_PLAYER_MOVEMENT_ORDER_PATTERN = Regex(
            """\b[\p{L}][\p{L}'-]{1,30}\s*[,!:]\s*(?:ve|vete|marcha|márchate|marchate|dirígete|dirigete|acude|ven|venid|lleva|trae|regresa|vuelve|retírate|retirate|sal|entra|acércate|acercate|guía|guia|conduce|acompaña|escolta|convoca|reúne|reune|muévete|muevete|desplázate|desplazate|go|come|leave|move|bring|take|return|head|escort)\b""",
            RegexOption.IGNORE_CASE
        )

        private val NEGATED_MOVEMENT_STATE_PATTERN = Regex(
            """\\b(?:no|aún no|aun no|todavía no|todavia no)\\s+(?:se dirige|se encamina|va hacia|marcha hacia|camina hacia|viaja hacia|parte hacia|se desplaza hacia|está en camino|va camino de|ha llegado|llegó|llega|alcanzó|ha alcanzado|entró|ha entrado|ya está en|se encuentra en|se cancela|cancelan|canceló|cancelado|cancelada|anula|anuló|suspendió|suspendido|desiste|desistió|no irá|no va a ir|no viajará)\\b""",
            RegexOption.IGNORE_CASE
        )
        private val ONGOING_MOVEMENT_PATTERN = Regex(
            """\\b(?:se dirige|se encamin[ao]|va hacia|marcha hacia|camina hacia|viaja hacia|parte hacia|se desplaza hacia|está en camino|va camino de|rumbo a)\\b""",
            RegexOption.IGNORE_CASE
        )
        private val COMPLETED_ARRIVAL_PATTERN = Regex(
            """\\b(?:ha llegado|llegó|llega|alcanzó|ha alcanzado|entró|entra en|ha entrado|está en|ya está en|se encuentra en)\\b""",
            RegexOption.IGNORE_CASE
        )
        private val CANCELLED_MOVEMENT_PATTERN = Regex(
            """\\b(?:se cancela|cancelan|cancel[óo]|cancelad[oa]s?|anula|anul[óo]|anulad[oa]s?|suspend[ióo]|suspendid[oa]s?|desiste|desisti[óo])\\b""",
            RegexOption.IGNORE_CASE
        )

        /** Parse the flat fields emitted by the Orchestrator. */
        fun fromOrchestratorFields(json: JSONObject): WorldEventRecord? = runCatching {
            val sequence = json.opt("source_sequence") as? Number
                ?: error("Falta source_sequence.")
            val sourceSequence = sequence.toLong()
            require(
                sequence.toDouble().isFinite() &&
                    sequence.toDouble() == sourceSequence.toDouble() &&
                    sourceSequence > 0L
            ) { "source_sequence debe ser un entero positivo." }
            val requiredStringFields = listOf("event_state", "scene_presence", "evidence")
            require(requiredStringFields.all { json.opt(it) is String }) {
                "Faltan campos temporales de texto."
            }
            val optionalStringFields = listOf("origin", "destination", "story_time")
            require(optionalStringFields.all { !json.has(it) || json.opt(it) is String }) {
                "Los campos temporales opcionales deben ser texto."
            }
            val evidence = json.optString("evidence").trim()
            val state = json.optString("event_state").trim().lowercase()
            val origin = json.optString("origin").trim()
            val destination = json.optString("destination").trim()
            val storyTime = json.optString("story_time").trim()
            val scenePresence = json.optString("scene_presence").trim().lowercase()
            require(!json.has("supersedes_source_sequence") || json.opt("supersedes_source_sequence") is Number)
            require(!json.has("supersedes_source_offset") || json.opt("supersedes_source_offset") is Number)
            val supersedes = json.opt("supersedes_source_sequence") as? Number
            val supersedesSourceSequence = supersedes?.toLong()?.also { value ->
                require(supersedes.toDouble().isFinite() && supersedes.toDouble() == value.toDouble() && value > 0L)
            }
            val supersedesOffset = json.opt("supersedes_source_offset") as? Number
            val supersedesSourceOffset = supersedesOffset?.toInt()?.also { value ->
                require(supersedesOffset.toDouble().isFinite() && supersedesOffset.toDouble() == value.toDouble() && value >= 0)
            }
            require((supersedesSourceSequence == null) == (supersedesSourceOffset == null))
            WorldEventRecord(
                sourceSequence = sourceSequence,
                sourceRole = "",
                sourceOffset = 0,
                state = state,
                origin = origin,
                destination = destination,
                storyTime = storyTime,
                scenePresence = scenePresence,
                evidence = evidence,
                supersedesSourceSequence = supersedesSourceSequence,
                supersedesSourceOffset = supersedesSourceOffset
            )
        }.getOrNull()

        /** Parse the nested representation used by the encrypted memory archive. */
        fun fromPersistedJson(json: JSONObject): WorldEventRecord? = runCatching {
            val sequenceNumber = json.opt("source_sequence") as? Number
                ?: error("El evento persistido no contiene una secuencia numérica.")
            val sourceSequence = sequenceNumber.toLong()
            require(sequenceNumber.toDouble().isFinite() && sequenceNumber.toDouble() == sourceSequence.toDouble() && sourceSequence > 0L)
            val offsetNumber = json.opt("source_offset") as? Number
                ?: error("El evento persistido no contiene un desplazamiento numérico.")
            val sourceOffset = offsetNumber.toInt()
            require(offsetNumber.toDouble().isFinite() && offsetNumber.toDouble() == sourceOffset.toDouble() && sourceOffset >= 0)
            val stringFields = listOf("source_role", "event_state", "origin", "destination", "story_time", "scene_presence", "evidence")
            require(stringFields.all { json.opt(it) is String }) { "El evento persistido contiene campos de texto no válidos." }
            val sourceRole = json.optString("source_role").trim()
            require(sourceRole in SOURCE_ROLES) { "El evento persistido no tiene una fuente válida." }
            val supersedes = json.opt("supersedes_source_sequence") as? Number
            val supersedesSourceSequence = supersedes?.toLong()?.also { value ->
                require(supersedes.toDouble().isFinite() && supersedes.toDouble() == value.toDouble() && value > 0L)
            }
            require(!json.has("supersedes_source_sequence") || supersedes != null) {
                "La secuencia del acontecimiento sustituido no es válida."
            }
            val supersedesOffset = json.opt("supersedes_source_offset") as? Number
            val supersedesSourceOffset = supersedesOffset?.toInt()?.also { value ->
                require(supersedesOffset.toDouble().isFinite() && supersedesOffset.toDouble() == value.toDouble() && value >= 0)
            }
            require((supersedesSourceSequence == null) == (supersedesSourceOffset == null))
            require(!json.has("supersedes_source_offset") || supersedesOffset != null)
            WorldEventRecord(
                sourceSequence = sourceSequence,
                sourceRole = sourceRole,
                sourceOffset = sourceOffset,
                state = json.optString("event_state").trim().lowercase(),
                origin = json.optString("origin").trim(),
                destination = json.optString("destination").trim(),
                storyTime = json.optString("story_time").trim(),
                scenePresence = json.optString("scene_presence").trim().lowercase(),
                evidence = json.optString("evidence").trim(),
                supersedesSourceSequence = supersedesSourceSequence,
                supersedesSourceOffset = supersedesSourceOffset
            )
        }.getOrNull()
    }
}
