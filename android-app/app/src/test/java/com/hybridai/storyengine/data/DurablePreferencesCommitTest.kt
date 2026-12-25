package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DurablePreferencesCommitTest {
    @Test
    fun successfulCommitRunsExactlyOnce() {
        var attempts = 0

        DurablePreferencesCommit.requireCommitted(
            commit = { attempts++; true },
            failureMessage = "must not be thrown"
        )

        assertEquals(1, attempts)
    }

    @Test
    fun failedCommitThrowsWithoutRetryingAsynchronously() {
        var attempts = 0

        val failure = runCatching {
            DurablePreferencesCommit.requireCommitted(
                commit = { attempts++; false },
                failureMessage = "durable write failed"
            )
        }.exceptionOrNull()

        assertEquals("durable write failed", failure?.message)
        assertEquals(1, attempts)
    }
}
