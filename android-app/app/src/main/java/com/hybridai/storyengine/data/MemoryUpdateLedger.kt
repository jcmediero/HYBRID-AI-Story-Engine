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
        val nextGeneration = if (state.generation == Long.MAX_VALUE) 1L else state.generation + 1L
        return MemoryUpdateState(nextGeneration, pending = true) to nextGeneration
    }

    fun markPending(state: MemoryUpdateState, ticket: MemoryUpdateTicket): MemoryUpdateState =
        if (state.generation == ticket.generation) state.copy(pending = true) else state

    fun complete(state: MemoryUpdateState, ticket: MemoryUpdateTicket): MemoryUpdateState =
        if (state.generation == ticket.generation) state.copy(pending = false) else state

    fun isCurrent(state: MemoryUpdateState, ticket: MemoryUpdateTicket): Boolean =
        state.generation == ticket.generation
}
