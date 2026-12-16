package com.hybridai.storyengine.data

/**
 * Durable identity for one Orchestrator memory-update attempt.
 * A newer ticket supersedes every older ticket for the same story.
 */
data class MemoryUpdateTicket(
    val storyId: String,
    val generation: Long
)

data class MemoryUpdateState(
    val generation: Long = 0L,
    val pending: Boolean = false
)

/**
 * Pure latest-wins state transitions. Persistence is owned by VaultStore.
 */
internal object MemoryUpdateLedger {
    fun begin(state: MemoryUpdateState): Pair<MemoryUpdateState, Long> {
        check(state.generation < Long.MAX_VALUE) { "Se agotó el contador de actualizaciones de memoria." }
        val nextGeneration = state.generation + 1L
        return MemoryUpdateState(nextGeneration, pending = true) to nextGeneration
    }

    fun markPending(state: MemoryUpdateState, ticket: MemoryUpdateTicket): MemoryUpdateState =
        if (state.generation == ticket.generation) state.copy(pending = true) else state

    fun complete(
        state: MemoryUpdateState,
        ticket: MemoryUpdateTicket,
        pendingAfterCommit: Boolean = false
    ): MemoryUpdateState =
        if (state.generation == ticket.generation) state.copy(pending = pendingAfterCommit) else state

    fun isCurrent(state: MemoryUpdateState, ticket: MemoryUpdateTicket): Boolean =
        state.generation == ticket.generation
}

/** Outcome of a guarded memory write. PENDING_RETRY means in-memory state changed, disk retry remains queued. */
enum class MemoryUpdateWriteResult {
    COMMITTED,
    PENDING_RETRY,
    STALE
}

/**
 * A follow-up inference batch is safe only after its preceding memory transaction
 * was confirmed durable. PENDING_RETRY and STALE must leave the backlog untouched.
 */
internal fun shouldContinueAfterMemoryCommit(
    result: MemoryUpdateWriteResult,
    hasMorePending: Boolean
): Boolean = result == MemoryUpdateWriteResult.COMMITTED && hasMorePending
