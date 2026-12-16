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
        // One allocation-free pass on the valid-history path. readMessages can
        // run while preparing a turn, so avoid building temporary sequence lists/sets.
        var invalidSequenceOrder = schemaVersion < 1
        var previousSequence = 0L
        for (message in messages) {
            val sequence = message.sequence
            if (sequence <= 0L || sequence <= previousSequence) {
                invalidSequenceOrder = true
            }
            previousSequence = sequence
        }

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
