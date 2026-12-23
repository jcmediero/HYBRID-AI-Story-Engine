package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityLogLedgerTest {
    @Test
    fun appendKeepsExistingEventsAndAddsTheNewEvent() {
        val existing = listOf(
            ActivityLogEntry(timestamp = 10L, event = "Narrador iniciado"),
            ActivityLogEntry(timestamp = 20L, event = "Narrador completado")
        )
        val updated = ActivityLogLedger.append(
            existing,
            ActivityLogEntry(timestamp = 30L, event = "Orquestador iniciado")
        )

        assertEquals(3, updated.size)
        assertEquals("Narrador iniciado", updated[0].event)
        assertEquals("Orquestador iniciado", updated[2].event)
        assertEquals(2, existing.size)
        assertNotSame(existing, updated)
    }

    @Test
    fun appendOrdersEventsByTimestampWhenBackgroundWritesFinishOutOfOrder() {
        val existing = listOf(ActivityLogEntry(timestamp = 20L, event = "segundo"))
        val updated = ActivityLogLedger.append(
            existing,
            ActivityLogEntry(timestamp = 10L, event = "primero")
        )

        assertEquals(listOf("primero", "segundo"), updated.map { it.event })
    }

    @Test
    fun failedDurableCommitIsReportedInsteadOfBeingSilentlyAccepted() {
        var commitAttempts = 0

        val error = runCatching {
            ActivityLogLedger.requireDurableCommit {
                commitAttempts += 1
                false
            }
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertEquals(1, commitAttempts)
    }

    @Test
    fun successfulDurableCommitIsAcceptedExactlyOnce() {
        var commitAttempts = 0

        ActivityLogLedger.requireDurableCommit {
            commitAttempts += 1
            true
        }

        assertEquals(1, commitAttempts)
    }

    @Test
    fun appendRetainsOnlyTheNewestBoundedEntries() {
        val existing = (1L..ActivityLogLedger.MAX_ENTRIES.toLong()).map {
            ActivityLogEntry(timestamp = it, event = "evento-$it")
        }
        val updated = ActivityLogLedger.append(
            existing,
            ActivityLogEntry(timestamp = 121L, event = "evento-121")
        )

        assertEquals(ActivityLogLedger.MAX_ENTRIES, updated.size)
        assertEquals("evento-2", updated.first().event)
        assertEquals("evento-121", updated.last().event)
        assertTrue(updated.zipWithNext().all { (left, right) -> left.timestamp <= right.timestamp })
    }
}
