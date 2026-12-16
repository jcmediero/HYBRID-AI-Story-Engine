package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageSequenceRepairTest {
    private fun message(sequence: Long, text: String = "message-$sequence") =
        ChatMessage(role = "user", text = text, sequence = sequence)

    @Test
    fun duplicateSequencesAreRebuiltInStoredChronologicalOrder() {
        val result = MessageSequenceRepair.repair(
            messages = listOf(message(1L), message(2L), message(2L, "third"), message(4L)),
            schemaVersion = 1,
            storedCounter = 4L
        )

        assertEquals(listOf(1L, 2L, 3L, 4L), result.messages.map { it.sequence })
        assertTrue(result.identityChanged)
        assertEquals(4L, result.nextCounter)
    }

    @Test
    fun decreasingSequencesAreRebuiltInsteadOfReorderedByRecoveryPlanner() {
        val result = MessageSequenceRepair.repair(
            messages = listOf(message(1L), message(3L), message(2L)),
            schemaVersion = 1,
            storedCounter = 3L
        )

        assertEquals(listOf("message-1", "message-3", "message-2"), result.messages.map { it.text })
        assertEquals(listOf(1L, 2L, 3L), result.messages.map { it.sequence })
        assertTrue(result.identityChanged)
    }

    @Test
    fun missingOrNonPositiveSequencesAreRepairedAsOneChronologicalHistory() {
        val result = MessageSequenceRepair.repair(
            messages = listOf(message(5L), message(0L), message(-1L)),
            schemaVersion = 1,
            storedCounter = 5L
        )

        assertEquals(listOf(1L, 2L, 3L), result.messages.map { it.sequence })
        assertTrue(result.identityChanged)
        assertEquals(5L, result.nextCounter)
    }

    @Test
    fun validSparseMonotonicSequencesArePreserved() {
        val history = listOf(message(2L), message(7L), message(12L))
        val result = MessageSequenceRepair.repair(history, schemaVersion = 1, storedCounter = 12L)

        assertEquals(history, result.messages)
        assertFalse(result.identityChanged)
        assertEquals(12L, result.nextCounter)
    }

    @Test
    fun legacySchemaReceivesFreshChronologicalSequences() {
        val result = MessageSequenceRepair.repair(
            messages = listOf(message(90L), message(20L), message(70L)),
            schemaVersion = 0,
            storedCounter = 100L
        )

        assertEquals(listOf(1L, 2L, 3L), result.messages.map { it.sequence })
        assertTrue(result.identityChanged)
        assertEquals(100L, result.nextCounter)
    }

    @Test
    fun missingMessageIdsInvalidateRecoveryWithoutChangingValidSequences() {
        val history = listOf(message(3L), message(8L))
        val result = MessageSequenceRepair.repair(
            history,
            schemaVersion = 1,
            storedCounter = 8L,
            repairedMissingIds = true
        )

        assertEquals(history, result.messages)
        assertTrue(result.identityChanged)
    }

    @Test
    fun negativeStoredCounterIsNormalizedWithoutInvalidatingValidHistory() {
        val history = listOf(message(2L), message(5L))
        val result = MessageSequenceRepair.repair(history, schemaVersion = 1, storedCounter = -1L)

        assertEquals(history, result.messages)
        assertFalse(result.identityChanged)
        assertEquals(5L, result.nextCounter)
    }

    @Test
    fun emptyHistoryDoesNotInventSequenceNumbers() {
        val result = MessageSequenceRepair.repair(emptyList(), schemaVersion = 1, storedCounter = 9L)

        assertTrue(result.messages.isEmpty())
        assertFalse(result.identityChanged)
        assertEquals(9L, result.nextCounter)
    }
}
