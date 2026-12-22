package com.hybridai.storyengine.data

/**
 * Bounded, deterministic planning for replaying messages not yet archived by the
 * Orchestrator. This is deliberately a pure helper: it performs no I/O or inference.
 */
internal data class RecoveryMessage(
    val sequence: Long,
    val role: String,
    val text: String,
    val isIncomplete: Boolean = false,
    val segmentKind: String = if (role == "user") ChatSegmentKind.PLAYER.key else ChatSegmentKind.NARRATION.key,
    val speakerName: String = "",
    /** Canonical characters allowed to know this private turn; empty means public. */
    val privateReaders: List<String> = emptyList()
)

internal fun RecoveryMessage.toOrchestratorTranscript(textOverride: String = text): String {
    val attributed = when (ChatSegmentKind.fromKey(segmentKind)) {
        ChatSegmentKind.PLAYER -> "JUGADOR: $textOverride"
        ChatSegmentKind.CHARACTER_DIALOGUE -> "DIÁLOGO DE ${speakerName.ifBlank { "PERSONAJE" }}: $textOverride"
        ChatSegmentKind.NARRATOR_ASIDE -> return ""
        ChatSegmentKind.NARRATOR_CHARACTER -> "NARRADOR-PERSONAJE ${speakerName.ifBlank { "Narrador" }}: $textOverride"
        ChatSegmentKind.NARRATION -> "NARRADOR: $textOverride"
    }
    val privacyScope = privateReaders.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        .takeIf { it.isNotEmpty() }
        ?.joinToString(", ")
        ?.let { "[LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO: $it]" }
        .orEmpty()
    return "[MENSAJE #$sequence] $attributed$privacyScope"
}

internal data class OrchestratorRecoveryBatch(
    /** Oldest complete, unprocessed messages, capped to keep background work bounded. */
    val pendingMessages: List<RecoveryMessage>,
    /** Independent recent complete context so partial Narrator output is never canon. */
    val recentContext: List<RecoveryMessage>,
    /** Persist this value only after the corresponding memory write succeeds. */
    val nextCursor: Long,
    val hasMorePending: Boolean
)

internal object OrchestratorRecoveryPlanner {
    fun hasPendingRecovery(
        messages: List<RecoveryMessage>,
        lastProcessedSequence: Long,
        pendingFlag: Boolean
    ): Boolean {
        require(lastProcessedSequence >= 0L) { "El cursor no puede ser negativo." }
        return pendingFlag || messages.any { !it.isIncomplete && it.sequence > lastProcessedSequence }
    }

    /**
     * Plans from an already bounded cursor page plus an independent recent page.
     * The two inputs must remain separate: a recent page can contain newer messages
     * than an old pending cursor and must never displace the oldest unprocessed work.
     */
    fun planBounded(
        pendingPage: List<RecoveryMessage>,
        recentContextPage: List<RecoveryMessage>,
        lastProcessedSequence: Long,
        pageHasMore: Boolean,
        maxBatchSize: Int = 2,
        maxBatchChars: Int = 1600,
        recentContextSize: Int = 6
    ): OrchestratorRecoveryBatch {
        require(lastProcessedSequence >= 0L) { "El cursor no puede ser negativo." }
        require(maxBatchSize > 0) { "El tamaño del lote debe ser positivo." }
        require(maxBatchChars > 0) { "El presupuesto de caracteres debe ser positivo." }
        require(recentContextSize > 0) { "El contexto reciente debe ser positivo." }

        val orderedPending = pendingPage.sortedBy { it.sequence }
        require(orderedPending.all { it.sequence > lastProcessedSequence }) {
            "La página pendiente contiene mensajes anteriores o iguales al cursor."
        }
        require(orderedPending.zipWithNext().all { (a, b) -> a.sequence < b.sequence }) {
            "Las secuencias pendientes deben ser únicas."
        }
        val completePending = orderedPending.filterNot { it.isIncomplete }
        val batch = mutableListOf<RecoveryMessage>()
        var batchChars = 0
        for (message in completePending) {
            if (batch.size >= maxBatchSize) break
            if (batch.isNotEmpty() && privacyKey(message) != privacyKey(batch.first())) break
            val messageChars = message.toOrchestratorTranscript().length
            if (batch.isNotEmpty() && batchChars + messageChars > maxBatchChars) break
            batch += message
            batchChars += messageChars
            if (batchChars >= maxBatchChars) break
        }

        val batchScope = batch.firstOrNull()?.let(::privacyKey).orEmpty()
        val safeRecent = recentContextPage
            .filterNot { it.isIncomplete }
            .sortedBy { it.sequence }
            .takeLast(recentContextSize)
            .filter { message ->
                val scope = privacyKey(message)
                scope.isEmpty() || (batchScope.isNotEmpty() && scope == batchScope)
            }
        return OrchestratorRecoveryBatch(
            pendingMessages = batch,
            recentContext = safeRecent,
            // Incomplete Narrator fragments are deliberately non-canonical. If a
            // bounded page contains only such fragments, advance over them so they
            // cannot pin the durable cursor in place forever.
            nextCursor = batch.lastOrNull()?.sequence
                ?: orderedPending.lastOrNull()?.sequence
                ?: lastProcessedSequence,
            hasMorePending = pageHasMore || completePending.size > batch.size
        )
    }

    private fun privacyKey(message: RecoveryMessage): Set<String> =
        message.privateReaders.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()

    fun plan(
        messages: List<RecoveryMessage>,
        lastProcessedSequence: Long,
        maxBatchSize: Int = 2,
        maxBatchChars: Int = 1600,
        recentContextSize: Int = 6
    ): OrchestratorRecoveryBatch {
        require(lastProcessedSequence >= 0L) { "El cursor no puede ser negativo." }
        require(maxBatchSize > 0) { "El tamaño del lote debe ser positivo." }
        require(maxBatchChars > 0) { "El presupuesto de caracteres debe ser positivo." }
        require(recentContextSize > 0) { "El contexto reciente debe ser positivo." }

        val ordered = messages.sortedBy { it.sequence }
        require(ordered.all { it.sequence > 0L }) { "Todos los mensajes deben tener una secuencia persistida." }
        require(ordered.zipWithNext().all { (a, b) -> a.sequence < b.sequence }) {
            "Las secuencias de mensajes deben ser únicas."
        }

        // Incomplete Narrator output is visible chat state, not canonical memory input.
        // It is skipped without preventing later complete messages from being recovered.
        val complete = ordered.filterNot { it.isIncomplete }
        val pending = complete.filter { it.sequence > lastProcessedSequence }
        val batch = mutableListOf<RecoveryMessage>()
        var batchChars = 0
        for (message in pending) {
            if (batch.size >= maxBatchSize) break
            // Never mix private and public turns in one model update. The first
            // message fixes the batch's privacy scope; a scope change starts a new batch.
            if (batch.isNotEmpty() && message.privateReaders.map { it.trim().lowercase() }.toSet() !=
                batch.first().privateReaders.map { it.trim().lowercase() }.toSet()
            ) break
            val messageChars = message.toOrchestratorTranscript().length
            // Never split or silently skip a message: an oversized first message is
            // retained intact so the caller can defer it rather than advance the cursor.
            if (batch.isNotEmpty() && batchChars + messageChars > maxBatchChars) break
            batch += message
            batchChars += messageChars
            if (batchChars >= maxBatchChars) break
        }
        val batchPrivacyScope = batch.firstOrNull()
            ?.privateReaders
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            .orEmpty()
        val safeRecentContext = complete.takeLast(recentContextSize).filter { message ->
            val messageScope = message.privateReaders.map { it.trim().lowercase() }
                .filter { it.isNotBlank() }.toSet()
            // Public batches may see only public history. Private batches may see
            // public history plus private history for the exact same reader set.
            messageScope.isEmpty() || (batchPrivacyScope.isNotEmpty() && messageScope == batchPrivacyScope)
        }
        return OrchestratorRecoveryBatch(
            pendingMessages = batch,
            recentContext = safeRecentContext,
            nextCursor = batch.lastOrNull()?.sequence ?: lastProcessedSequence,
            hasMorePending = pending.size > batch.size
        )
    }
}
