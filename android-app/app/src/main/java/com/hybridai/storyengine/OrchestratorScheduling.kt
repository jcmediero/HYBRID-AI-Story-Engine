package com.hybridai.storyengine

import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe turn identity for cancelling stale Orchestrator work without
 * reading Compose state from an inference worker thread.
 */
internal class TurnSequenceGate {
    private val sequence = AtomicLong(0L)

    fun beginTurn(): Long = sequence.incrementAndGet()

    fun isCurrent(turnId: Long): Boolean = sequence.get() == turnId
}

/**
 * A player turn may pre-empt background inference only while the Narrator
 * is idle. This prevents a stale Orchestrator flag from cancelling a new scene.
 */
/** A stale recovery coroutine cannot release a marker owned by a newer recovery run. */
internal fun mayReleaseRecoveryRun(activeRunToken: Long, completingRunToken: Long): Boolean =
    activeRunToken != 0L && activeRunToken == completingRunToken

internal fun shouldCancelBackgroundForPlayerTurn(
    narratorBusy: Boolean,
    orchestratorActive: Boolean
): Boolean = !narratorBusy && orchestratorActive

/**
 * Final main-thread gate immediately before launching background inference.
 * A turn may become stale while a snapshot or prompt is being prepared on IO.
 */
internal fun mayStartOrchestratorWork(
    turnIsCurrent: Boolean,
    storyIsActive: Boolean,
    narratorBusy: Boolean,
    historyMutationInProgress: Boolean,
    orchestratorBusy: Boolean
): Boolean = turnIsCurrent &&
    storyIsActive &&
    !narratorBusy &&
    !historyMutationInProgress &&
    !orchestratorBusy

/**
 * A manual continuation does not create a new memory event, but it must not
 * block recovery of an older durable backlog.
 */
internal fun shouldRunOrchestratorForTurn(
    orchestratorLoaded: Boolean,
    isOpening: Boolean,
    isContinuation: Boolean,
    pendingMemoryUpdate: Boolean,
    continuityTrigger: Boolean,
    backgroundClueTrigger: Boolean,
    scheduledMemoryReviewDue: Boolean
): Boolean = orchestratorLoaded && !isOpening && (
    pendingMemoryUpdate ||
        (!isContinuation && (continuityTrigger || backgroundClueTrigger || scheduledMemoryReviewDue))
)
