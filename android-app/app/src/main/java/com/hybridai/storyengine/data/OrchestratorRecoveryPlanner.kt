package com.hybridai.storyengine.data

/**
 * Bounded, deterministic planning for replaying messages not yet archived by the
 * Orchestrator. This is deliberately a pure helper: it performs no I/O or inference.
 */
internal data class RecoveryMessage(
    val sequence: Long,
    val role: String,
    val text: String
)

internal data class OrchestratorRecoveryBatch(
    /** Oldest unprocessed messages, capped to keep background work bounded. */
    val pendingMessages: List<RecoveryMessage>,
    /** Independent recent context so the current scene is never hidden by old backlog. */
    val recentContext: List<RecoveryMessage>,
    /** Persist this value only after the corresponding memory write succeeds. */
    val nextCursor: Long,
    val hasMorePending: Boolean
)

internal object OrchestratorRecoveryPlanner {
    fun plan(
        messages: List<RecoveryMessage>,
        lastProcessedSequence: Long,
        maxBatchSize: Int = 6,
        recentContextSize: Int = 8
    ): OrchestratorRecoveryBatch {
        require(lastProcessedSequence >= 0L) { "El cursor no puede ser negativo." }
        require(maxBatchSize > 0) { "El tamaño del lote debe ser positivo." }
        require(recentContextSize > 0) { "El contexto reciente debe ser positivo." }

        val ordered = messages.sortedBy { it.sequence }
        require(ordered.all { it.sequence > 0L }) { "Todos los mensajes deben tener una secuencia persistida." }
        require(ordered.zipWithNext().all { (a, b) -> a.sequence < b.sequence }) {
            "Las secuencias de mensajes deben ser únicas."
        }

        val pending = ordered.filter { it.sequence > lastProcessedSequence }
        val batch = pending.take(maxBatchSize)
        return OrchestratorRecoveryBatch(
            pendingMessages = batch,
            recentContext = ordered.takeLast(recentContextSize),
            nextCursor = batch.lastOrNull()?.sequence ?: lastProcessedSequence,
            hasMorePending = pending.size > batch.size
        )
    }
}
