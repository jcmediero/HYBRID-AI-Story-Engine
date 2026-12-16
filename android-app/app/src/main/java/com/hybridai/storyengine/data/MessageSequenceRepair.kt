package com.hybridai.storyengine.data

/**
 * Repairs persisted message chronology before it is consumed by Orchestrator recovery.
 *
 * The stored list order is the authoritative chronology when sequence metadata is
 * malformed. A repair therefore re-numbers the whole list instead of guessing the
 * intended order of duplicate or decreasing sequence values.
 */
internal data class MessageSequenceRepairResult(
    val messages: List<ChatMessage>,
    val identityChanged: Boolean,
    val nextCounter: Long
)

internal object MessageSequenceRepair {
    fun repair(
        messages: List<ChatMessage>,
        schemaVersion: Int,
        storedCounter: Long,
        repairedMissingIds: Boolean = false
    ): MessageSequenceRepairResult {
        val sequences = messages.map { it.sequence }
        val invalidSequenceOrder = schemaVersion < 1 ||
            sequences.any { it <= 0L } ||
            sequences.distinct().size != sequences.size ||
            sequences.zipWithNext().any { (previous, next) -> previous >= next }

        val repairedMessages = if (invalidSequenceOrder) {
            messages.mapIndexed { index, message ->
                message.copy(sequence = index.toLong() + 1L)
            }
        } else {
            messages
        }

        val nextCounter = maxOf(
            storedCounter.coerceAtLeast(0L),
            repairedMessages.maxOfOrNull { it.sequence } ?: 0L
        )
        return MessageSequenceRepairResult(
            messages = repairedMessages,
            identityChanged = invalidSequenceOrder || repairedMissingIds,
            nextCounter = nextCounter
        )
    }
}
