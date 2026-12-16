package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryUpdateLedgerTest {
    @Test
    fun beginningANewUpdateSupersedesThePreviousTicket() {
        val first = MemoryUpdateLedger.begin(MemoryUpdateState())
        val firstTicket = MemoryUpdateTicket("story", first.second)
        val second = MemoryUpdateLedger.begin(first.first)
        val secondTicket = MemoryUpdateTicket("story", second.second)

        assertFalse(MemoryUpdateLedger.isCurrent(second.first, firstTicket))
        assertTrue(MemoryUpdateLedger.isCurrent(second.first, secondTicket))
        assertTrue(second.first.pending)
    }

    @Test
    fun retryingAnExistingPendingUpdateAdvancesGenerationWithoutDroppingPending() {
        val existing = MemoryUpdateState(generation = 4L, pending = true)

        val retry = MemoryUpdateLedger.begin(existing)

        assertEquals(5L, retry.first.generation)
        assertTrue(retry.first.pending)
    }

    @Test
    fun staleCompletionCannotClearANewerPendingUpdate() {
        val first = MemoryUpdateLedger.begin(MemoryUpdateState())
        val oldTicket = MemoryUpdateTicket("story", first.second)
        val second = MemoryUpdateLedger.begin(first.first)
        val newTicket = MemoryUpdateTicket("story", second.second)

        val afterOldCompletion = MemoryUpdateLedger.complete(second.first, oldTicket)

        assertEquals(second.first, afterOldCompletion)
        assertTrue(afterOldCompletion.pending)
        assertTrue(MemoryUpdateLedger.isCurrent(afterOldCompletion, newTicket))
    }

    @Test
    fun staleFailureCannotReopenAnAlreadyCompletedNewerUpdate() {
        val first = MemoryUpdateLedger.begin(MemoryUpdateState())
        val oldTicket = MemoryUpdateTicket("story", first.second)
        val second = MemoryUpdateLedger.begin(first.first)
        val newTicket = MemoryUpdateTicket("story", second.second)
        val completed = MemoryUpdateLedger.complete(second.first, newTicket)

        val afterOldFailure = MemoryUpdateLedger.markPending(completed, oldTicket)

        assertFalse(afterOldFailure.pending)
        assertEquals(completed, afterOldFailure)
    }

    @Test
    fun currentFailureKeepsUpdatePending() {
        val begun = MemoryUpdateLedger.begin(MemoryUpdateState())
        val ticket = MemoryUpdateTicket("story", begun.second)

        val afterFailure = MemoryUpdateLedger.markPending(begun.first, ticket)

        assertTrue(afterFailure.pending)
        assertEquals(ticket.generation, afterFailure.generation)
    }

    @Test
    fun currentCompletionClearsPendingState() {
        val begun = MemoryUpdateLedger.begin(MemoryUpdateState())
        val ticket = MemoryUpdateTicket("story", begun.second)

        val completed = MemoryUpdateLedger.complete(begun.first, ticket)

        assertFalse(completed.pending)
        assertEquals(ticket.generation, completed.generation)
    }

    @Test
    fun successfulBatchKeepsPendingWhenMoreRecoveryMessagesRemain() {
        val begun = MemoryUpdateLedger.begin(MemoryUpdateState())
        val ticket = MemoryUpdateTicket("story", begun.second)

        val afterBatch = MemoryUpdateLedger.complete(begun.first, ticket, pendingAfterCommit = true)

        assertTrue(afterBatch.pending)
        assertEquals(ticket.generation, afterBatch.generation)
    }

    @Test
    fun finalSuccessfulBatchClearsPending() {
        val begun = MemoryUpdateLedger.begin(MemoryUpdateState())
        val ticket = MemoryUpdateTicket("story", begun.second)

        val afterBatch = MemoryUpdateLedger.complete(begun.first, ticket, pendingAfterCommit = false)

        assertFalse(afterBatch.pending)
        assertEquals(ticket.generation, afterBatch.generation)
    }

    @Test
    fun legacyPendingFlagCanBeMigratedWithoutLosingThePendingWork() {
        val legacyState = MemoryUpdateState(generation = 0L, pending = true)
        val begun = MemoryUpdateLedger.begin(legacyState)

        assertEquals(1L, begun.first.generation)
        assertTrue(begun.first.pending)
    }

    @Test
    fun deletionTombstoneGenerationInvalidatesEveryPreviousTicket() {
        val begun = MemoryUpdateLedger.begin(MemoryUpdateState())
        val oldTicket = MemoryUpdateTicket("story", begun.second)

        // deleteStory retains the incremented generation but clears pending.
        val tombstone = MemoryUpdateLedger.begin(begun.first).first.copy(pending = false)

        assertEquals(2L, tombstone.generation)
        assertFalse(tombstone.pending)
        assertFalse(MemoryUpdateLedger.isCurrent(tombstone, oldTicket))

        val recreated = MemoryUpdateLedger.begin(tombstone)
        val newTicket = MemoryUpdateTicket("story", recreated.second)
        assertTrue(MemoryUpdateLedger.isCurrent(recreated.first, newTicket))
        assertFalse(MemoryUpdateLedger.isCurrent(recreated.first, oldTicket))
    }

    @Test
    fun onlyConfirmedCommitCanScheduleAnotherRecoveryBatch() {
        assertTrue(shouldContinueAfterMemoryCommit(MemoryUpdateWriteResult.COMMITTED, hasMorePending = true))
        assertFalse(shouldContinueAfterMemoryCommit(MemoryUpdateWriteResult.COMMITTED, hasMorePending = false))
        assertFalse(shouldContinueAfterMemoryCommit(MemoryUpdateWriteResult.PENDING_RETRY, hasMorePending = true))
        assertFalse(shouldContinueAfterMemoryCommit(MemoryUpdateWriteResult.STALE, hasMorePending = true))
    }

    @Test(expected = IllegalStateException::class)
    fun generationCounterNeverWrapsAndBreaksMonotonicIdentity() {
        MemoryUpdateLedger.begin(MemoryUpdateState(generation = Long.MAX_VALUE, pending = true))
    }
}
