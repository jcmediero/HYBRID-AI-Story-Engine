package com.hybridai.storyengine.data

/** Small gate for safe, automatic replay of durable Orchestrator work on story resume. */
internal object OrchestratorRecoveryEligibility {
    fun shouldResume(
        pending: Boolean,
        orchestratorLoaded: Boolean,
        narratorBusy: Boolean,
        orchestratorBusy: Boolean,
        historyMutationInProgress: Boolean,
        alreadyRecovering: Boolean
    ): Boolean = pending &&
        orchestratorLoaded &&
        !narratorBusy &&
        !orchestratorBusy &&
        !historyMutationInProgress &&
        !alreadyRecovering
}
