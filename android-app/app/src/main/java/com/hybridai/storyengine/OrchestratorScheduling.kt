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
internal fun shouldCancelBackgroundForPlayerTurn(
    narratorBusy: Boolean,
    orchestratorActive: Boolean
): Boolean = !narratorBusy && orchestratorActive
