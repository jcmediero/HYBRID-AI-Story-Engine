package com.hybridai.storyengine.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrchestratorRecoveryEligibilityTest {
    @Test
    fun resumesPendingWorkOnlyWhenTheOrchestratorIsAvailableAndIdle() {
        assertTrue(OrchestratorRecoveryEligibility.shouldResume(
            pending = true, orchestratorLoaded = true, narratorBusy = false,
            orchestratorBusy = false, historyMutationInProgress = false, alreadyRecovering = false
        ))
    }

    @Test
    fun neverStartsRecoveryWithoutPendingWorkOrWhileAnotherTaskOwnsTheEngine() {
        val safe = mapOf(
            "pending" to false,
            "orchestratorLoaded" to true,
            "narratorBusy" to false,
            "orchestratorBusy" to false,
            "historyMutationInProgress" to false,
            "alreadyRecovering" to false
        )
        assertFalse(OrchestratorRecoveryEligibility.shouldResume(
            pending = false, orchestratorLoaded = true, narratorBusy = false,
            orchestratorBusy = false, historyMutationInProgress = false, alreadyRecovering = false
        ))
        assertFalse(OrchestratorRecoveryEligibility.shouldResume(
            pending = true, orchestratorLoaded = false, narratorBusy = false,
            orchestratorBusy = false, historyMutationInProgress = false, alreadyRecovering = false
        ))
        assertFalse(OrchestratorRecoveryEligibility.shouldResume(
            pending = true, orchestratorLoaded = true, narratorBusy = true,
            orchestratorBusy = false, historyMutationInProgress = false, alreadyRecovering = false
        ))
        assertFalse(OrchestratorRecoveryEligibility.shouldResume(
            pending = true, orchestratorLoaded = true, narratorBusy = false,
            orchestratorBusy = true, historyMutationInProgress = false, alreadyRecovering = false
        ))
        assertFalse(OrchestratorRecoveryEligibility.shouldResume(
            pending = true, orchestratorLoaded = true, narratorBusy = false,
            orchestratorBusy = false, historyMutationInProgress = true, alreadyRecovering = false
        ))
        assertFalse(OrchestratorRecoveryEligibility.shouldResume(
            pending = true, orchestratorLoaded = true, narratorBusy = false,
            orchestratorBusy = false, historyMutationInProgress = false, alreadyRecovering = true
        ))
    }
}
