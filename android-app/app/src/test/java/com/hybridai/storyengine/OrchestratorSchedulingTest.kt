package com.hybridai.storyengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorSchedulingTest {
    @Test
    fun newTurnInvalidatesPreviousBackgroundTurnBeforeCancellation() {
        val gate = TurnSequenceGate()
        val previousTurn = gate.beginTurn()

        val newTurn = gate.beginTurn()

        assertFalse(gate.isCurrent(previousTurn))
        assertTrue(gate.isCurrent(newTurn))
    }

    @Test
    fun currentTurnRemainsValidUntilAnotherTurnBegins() {
        val gate = TurnSequenceGate()
        val turn = gate.beginTurn()

        assertTrue(gate.isCurrent(turn))
    }

    @Test
    fun busyNarratorIsNeverCancelledByBackgroundPreemption() {
        assertFalse(shouldCancelBackgroundForPlayerTurn(
            narratorBusy = true,
            orchestratorActive = true
        ))
    }

    @Test
    fun idleNarratorPreemptsActiveOrchestrator() {
        assertTrue(shouldCancelBackgroundForPlayerTurn(
            narratorBusy = false,
            orchestratorActive = true
        ))
    }

    @Test
    fun idleNarratorDoesNotCancelWhenOrchestratorIsInactive() {
        assertFalse(shouldCancelBackgroundForPlayerTurn(
            narratorBusy = false,
            orchestratorActive = false
        ))
    }
    @Test
    fun staleBackgroundTurnCannotStartOrchestratorAfterPromptPreparation() {
        assertFalse(mayStartOrchestratorWork(
            turnIsCurrent = false,
            storyIsActive = true,
            narratorBusy = false,
            historyMutationInProgress = false,
            orchestratorBusy = false
        ))
    }

    @Test
    fun backgroundOrchestratorCannotStartWhileNarratorIsBusy() {
        assertFalse(mayStartOrchestratorWork(
            turnIsCurrent = true,
            storyIsActive = true,
            narratorBusy = true,
            historyMutationInProgress = false,
            orchestratorBusy = false
        ))
    }

    @Test
    fun backgroundOrchestratorCannotStartDuringHistoryMutation() {
        assertFalse(mayStartOrchestratorWork(
            turnIsCurrent = true,
            storyIsActive = true,
            narratorBusy = false,
            historyMutationInProgress = true,
            orchestratorBusy = false
        ))
    }

    @Test
    fun duplicateBackgroundOrchestratorStartIsRejected() {
        assertFalse(mayStartOrchestratorWork(
            turnIsCurrent = true,
            storyIsActive = true,
            narratorBusy = false,
            historyMutationInProgress = false,
            orchestratorBusy = true
        ))
    }

    @Test
    fun recoveryCannotStartAfterItsStoryIsClosed() {
        assertFalse(mayStartOrchestratorWork(
            turnIsCurrent = true,
            storyIsActive = false,
            narratorBusy = false,
            historyMutationInProgress = false,
            orchestratorBusy = false
        ))
    }

    @Test
    fun currentIdleTurnMayStartOrchestrator() {
        assertTrue(mayStartOrchestratorWork(
            turnIsCurrent = true,
            storyIsActive = true,
            narratorBusy = false,
            historyMutationInProgress = false,
            orchestratorBusy = false
        ))
    }

    @Test
    fun olderRecoveryCannotReleaseNewerRecoveryMarker() {
        assertFalse(mayReleaseRecoveryRun(activeRunToken = 12L, completingRunToken = 11L))
    }

    @Test
    fun currentRecoveryCanReleaseItsOwnMarker() {
        assertTrue(mayReleaseRecoveryRun(activeRunToken = 12L, completingRunToken = 12L))
        assertFalse(mayReleaseRecoveryRun(activeRunToken = 0L, completingRunToken = 0L))
    }

    @Test
    fun manualContinuationResumesAnOlderDurableMemoryBacklog() {
        assertTrue(
            shouldRunOrchestratorForTurn(
                orchestratorLoaded = true,
                isOpening = false,
                isContinuation = true,
                pendingMemoryUpdate = true,
                continuityTrigger = false,
                backgroundClueTrigger = false,
                scheduledMemoryReviewDue = false
            )
        )
    }

    @Test
    fun manualContinuationDoesNotCreateANewOrchestratorTaskWithoutPendingWork() {
        assertFalse(
            shouldRunOrchestratorForTurn(
                orchestratorLoaded = true,
                isOpening = false,
                isContinuation = true,
                pendingMemoryUpdate = false,
                continuityTrigger = true,
                backgroundClueTrigger = true,
                scheduledMemoryReviewDue = true
            )
        )
    }

    @Test
    fun ordinaryPlayerTurnStillRunsForContinuityTriggers() {
        assertTrue(
            shouldRunOrchestratorForTurn(
                orchestratorLoaded = true,
                isOpening = false,
                isContinuation = false,
                pendingMemoryUpdate = false,
                continuityTrigger = true,
                backgroundClueTrigger = false,
                scheduledMemoryReviewDue = false
            )
        )
    }

    @Test
    fun unavailableOrchestratorAndOpeningNeverStartBackgroundRecovery() {
        assertFalse(
            shouldRunOrchestratorForTurn(
                orchestratorLoaded = false,
                isOpening = false,
                isContinuation = true,
                pendingMemoryUpdate = true,
                continuityTrigger = false,
                backgroundClueTrigger = false,
                scheduledMemoryReviewDue = false
            )
        )
        assertFalse(
            shouldRunOrchestratorForTurn(
                orchestratorLoaded = true,
                isOpening = true,
                isContinuation = false,
                pendingMemoryUpdate = true,
                continuityTrigger = false,
                backgroundClueTrigger = false,
                scheduledMemoryReviewDue = false
            )
        )
    }
}
