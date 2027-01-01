package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorRecoveryPlannerTest {
    private fun messages(count: Int) = (1..count).map {
        RecoveryMessage(it.toLong(), if (it % 2 == 0) "assistant" else "user", "message-$it")
    }

    @Test
    fun detectsUnprocessedMessagesEvenIfThePendingFlagWasNotWritten() {
        val history = listOf(
            RecoveryMessage(1L, "user", "Inicio"),
            RecoveryMessage(2L, "assistant", "Respuesta"),
            RecoveryMessage(3L, "assistant", "Parcial", isIncomplete = true)
        )
        assertTrue(OrchestratorRecoveryPlanner.hasPendingRecovery(history, 1L, false))
        assertFalse(OrchestratorRecoveryPlanner.hasPendingRecovery(history, 2L, false))
        assertTrue(OrchestratorRecoveryPlanner.hasPendingRecovery(history, 2L, true))
    }

    @Test
    fun selectsOldestUnprocessedMessagesFirst() {
        val batch = OrchestratorRecoveryPlanner.plan(messages(8), lastProcessedSequence = 2, maxBatchSize = 3)
        assertEquals(listOf(3L, 4L, 5L), batch.pendingMessages.map { it.sequence })
        assertEquals(5L, batch.nextCursor)
        assertTrue(batch.hasMorePending)
    }

    @Test
    fun recentContextIncludesLatestTurnEvenWhenBacklogIsOlder() {
        val batch = OrchestratorRecoveryPlanner.plan(
            messages(20), lastProcessedSequence = 0, maxBatchSize = 4, recentContextSize = 5
        )
        assertEquals(listOf(1L, 2L, 3L, 4L), batch.pendingMessages.map { it.sequence })
        assertEquals(listOf(16L, 17L, 18L, 19L, 20L), batch.recentContext.map { it.sequence })
        assertTrue(batch.recentContext.any { it.sequence == 20L })
    }

    @Test
    fun cursorDoesNotAdvanceWhenThereIsNoPendingMessage() {
        val batch = OrchestratorRecoveryPlanner.plan(messages(4), lastProcessedSequence = 4)
        assertTrue(batch.pendingMessages.isEmpty())
        assertEquals(4L, batch.nextCursor)
        assertFalse(batch.hasMorePending)
    }

    @Test
    fun finalShortBatchReportsNoRemainingBacklog() {
        val batch = OrchestratorRecoveryPlanner.plan(messages(5), lastProcessedSequence = 3, maxBatchSize = 6)
        assertEquals(listOf(4L, 5L), batch.pendingMessages.map { it.sequence })
        assertFalse(batch.hasMorePending)
    }

    @Test
    fun deletedSequenceGapsDoNotBreakRecoveryOrder() {
        val history = listOf(1L, 2L, 5L, 9L).map {
            RecoveryMessage(it, "user", "message-$it")
        }
        val batch = OrchestratorRecoveryPlanner.plan(history, lastProcessedSequence = 2, maxBatchSize = 2)
        assertEquals(listOf(5L, 9L), batch.pendingMessages.map { it.sequence })
        assertEquals(9L, batch.nextCursor)
    }

    @Test
    fun duplicateSequencesAreRejectedRatherThanSilentlySkippingEvents() {
        val history = listOf(
            RecoveryMessage(1L, "user", "first"),
            RecoveryMessage(1L, "assistant", "second")
        )
        try {
            OrchestratorRecoveryPlanner.plan(history, 0L)
            throw AssertionError("Expected duplicate sequence rejection")
        } catch (_: IllegalArgumentException) {
            // Expected: cursor identity must be unambiguous.
        }
    }

    @Test
    fun unsequencedLegacyMessagesAreRejectedUntilMigrationAssignsIdentity() {
        val history = listOf(RecoveryMessage(0L, "user", "legacy"))
        try {
            OrchestratorRecoveryPlanner.plan(history, 0L)
            throw AssertionError("Expected legacy sequence rejection")
        } catch (_: IllegalArgumentException) {
            // Expected: migration must happen before the planner is integrated.
        }
    }


    @Test
    fun limitsPendingBatchByCharactersWithoutSplittingMessages() {
        val history = listOf(
            RecoveryMessage(1L, "user", "a".repeat(900)),
            RecoveryMessage(2L, "assistant", "b".repeat(900)),
            RecoveryMessage(3L, "user", "c".repeat(100))
        )
        val batch = OrchestratorRecoveryPlanner.plan(
            history, lastProcessedSequence = 0L, maxBatchSize = 3, maxBatchChars = 1000
        )
        assertEquals(listOf(1L), batch.pendingMessages.map { it.sequence })
        assertEquals(1L, batch.nextCursor)
        assertTrue(batch.hasMorePending)
    }

    @Test
    fun retainsAnOversizedFirstMessageIntactForSafeDeferral() {
        val history = listOf(RecoveryMessage(1L, "user", "x".repeat(1200)))
        val batch = OrchestratorRecoveryPlanner.plan(
            history, lastProcessedSequence = 0L, maxBatchChars = 500
        )
        assertEquals("x".repeat(1200), batch.pendingMessages.single().text)
        assertEquals(1L, batch.nextCursor)
    }

    @Test
    fun orchestratorTranscriptLabelsPrivateAudienceWithoutChangingMessageText() {
        val privateMessage = RecoveryMessage(
            sequence = 7L,
            role = "assistant",
            text = "El pacto seguirá oculto.",
            privateReaders = listOf("Alexander", "Azazel")
        )
        assertEquals(
            "[MENSAJE #7] NARRADOR: El pacto seguirá oculto. [LECTORES AUTORIZADOS PARA ESTE CONTENIDO PRIVADO: Alexander, Azazel]",
            privateMessage.toOrchestratorTranscript()
        )
    }

    @Test
    fun pendingBatchNeverMixesPublicAndPrivateOrDifferentPrivateAudiences() {
        val history = listOf(
            RecoveryMessage(1L, "user", "public-1"),
            RecoveryMessage(2L, "assistant", "public-2"),
            RecoveryMessage(3L, "user", "azazel-secret", privateReaders = listOf("Alexander", "Azazel")),
            RecoveryMessage(4L, "assistant", "azazel-reply", privateReaders = listOf("Alexander", "Azazel")),
            RecoveryMessage(5L, "user", "belfish-secret", privateReaders = listOf("Alexander", "Belfish"))
        )
        val publicBatch = OrchestratorRecoveryPlanner.plan(
            history, lastProcessedSequence = 0L, maxBatchSize = 5
        )
        assertEquals(listOf(1L, 2L), publicBatch.pendingMessages.map { it.sequence })
        assertTrue(publicBatch.hasMorePending)

        val azazelBatch = OrchestratorRecoveryPlanner.plan(
            history, lastProcessedSequence = 2L, maxBatchSize = 5
        )
        assertEquals(listOf(3L, 4L), azazelBatch.pendingMessages.map { it.sequence })
        assertTrue(azazelBatch.hasMorePending)
    }

    @Test
    fun recentContextForPublicBatchExcludesAllPrivateHistory() {
        val history = listOf(
            RecoveryMessage(1L, "user", "public"),
            RecoveryMessage(2L, "user", "azazel", privateReaders = listOf("Alexander", "Azazel")),
            RecoveryMessage(3L, "assistant", "belfish", privateReaders = listOf("Alexander", "Belfish"))
        )
        val plan = OrchestratorRecoveryPlanner.plan(history, lastProcessedSequence = 0L)
        assertEquals(listOf(1L), plan.recentContext.map { it.sequence })
    }

    @Test
    fun recentContextForPrivateBatchIncludesOnlyPublicAndSameAudience() {
        val azazelScope = listOf("Alexander", "Azazel")
        val history = listOf(
            RecoveryMessage(1L, "user", "public"),
            RecoveryMessage(2L, "user", "azazel-old", privateReaders = azazelScope),
            RecoveryMessage(3L, "user", "belfish-secret", privateReaders = listOf("Alexander", "Belfish")),
            RecoveryMessage(4L, "user", "azazel-new", privateReaders = azazelScope)
        )
        val plan = OrchestratorRecoveryPlanner.plan(
            history, lastProcessedSequence = 3L, recentContextSize = 6
        )
        assertEquals(listOf(1L, 2L, 4L), plan.recentContext.map { it.sequence })
    }

    @Test
    fun invalidBatchLimitsAreRejected() {
        try {
            OrchestratorRecoveryPlanner.plan(messages(2), 0L, maxBatchSize = 0)
            throw AssertionError("Expected invalid batch size rejection")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun emptyHistoryProducesAnEmptyBatchWithoutChangingCursor() {
        val batch = OrchestratorRecoveryPlanner.plan(emptyList(), lastProcessedSequence = 12L)
        assertTrue(batch.pendingMessages.isEmpty())
        assertTrue(batch.recentContext.isEmpty())
        assertEquals(12L, batch.nextCursor)
        assertFalse(batch.hasMorePending)
    }

    @Test
    fun incompleteNarratorOutputIsExcludedFromBacklogAndRecentContext() {
        val history = listOf(
            RecoveryMessage(1L, "user", "prompt"),
            RecoveryMessage(2L, "assistant", "partial", isIncomplete = true),
            RecoveryMessage(3L, "user", "next turn")
        )
        val batch = OrchestratorRecoveryPlanner.plan(history, lastProcessedSequence = 0L)
        assertEquals(listOf(1L, 3L), batch.pendingMessages.map { it.sequence })
        assertEquals(listOf(1L, 3L), batch.recentContext.map { it.sequence })
        assertEquals(3L, batch.nextCursor)
        assertFalse(batch.hasMorePending)
    }

    @Test
    fun incompleteTailDoesNotAdvanceCursorUntilACompleteMessageArrives() {
        val history = listOf(
            RecoveryMessage(1L, "user", "prompt"),
            RecoveryMessage(2L, "assistant", "partial", isIncomplete = true)
        )
        val batch = OrchestratorRecoveryPlanner.plan(history, lastProcessedSequence = 1L)
        assertTrue(batch.pendingMessages.isEmpty())
        assertEquals(1L, batch.nextCursor)
        assertFalse(batch.hasMorePending)
    }

    @Test
    fun orchestratorTranscriptPreservesSpeakerAndOmitsMetaCommentary() {
        val dialogue = RecoveryMessage(
            sequence = 1L,
            role = "assistant",
            text = "No pienso marcharme.",
            segmentKind = ChatSegmentKind.CHARACTER_DIALOGUE.key,
            speakerName = "Aria"
        )
        val aside = RecoveryMessage(
            sequence = 2L,
            role = "assistant",
            text = "Eso ha sido una mala idea.",
            segmentKind = ChatSegmentKind.NARRATOR_ASIDE.key,
            speakerName = "Al jugador"
        )
        assertEquals("[MENSAJE #1] DIÁLOGO DE Aria: No pienso marcharme.", dialogue.toOrchestratorTranscript())
        assertTrue(aside.toOrchestratorTranscript().isBlank())
        assertFalse(aside.toOrchestratorTranscript().contains("[["))
    }

    @Test
    fun omittedMetaAsideDoesNotConsumeOrchestratorCharacterBudget() {
        val history = listOf(
            RecoveryMessage(
                sequence = 1L,
                role = "assistant",
                text = "comentario ".repeat(200),
                segmentKind = ChatSegmentKind.NARRATOR_ASIDE.key,
                speakerName = "Al lector"
            ),
            RecoveryMessage(2L, "user", "Hola")
        )
        val batch = OrchestratorRecoveryPlanner.plan(
            history, lastProcessedSequence = 0L, maxBatchSize = 3, maxBatchChars = 32
        )
        assertEquals(listOf(1L, 2L), batch.pendingMessages.map { it.sequence })
        assertEquals(2L, batch.nextCursor)
    }

    @Test
    fun defaultBatchSizeMatchesCompactTwoEventOutputBudget() {
        val batch = OrchestratorRecoveryPlanner.plan(messages(5), lastProcessedSequence = 0L)
        assertEquals(listOf(1L, 2L), batch.pendingMessages.map { it.sequence })
        assertEquals(2L, batch.nextCursor)
        assertTrue(batch.hasMorePending)
    }
}
