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
}
