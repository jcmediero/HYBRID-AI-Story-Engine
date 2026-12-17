package com.hybridai.storyengine.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class EngineLifecycleGateTest {
    @Test
    fun closeWaitsForActiveNativeOperationBeforeReleasingHandle() {
        val gate = EngineLifecycleGate()
        val operationStarted = CountDownLatch(1)
        val finishOperation = CountDownLatch(1)
        val closeFinished = CountDownLatch(1)
        val handleReleased = AtomicBoolean(false)

        val operation = Thread {
            gate.withOpenSession {
                operationStarted.countDown()
                check(finishOperation.await(5, TimeUnit.SECONDS))
            }
        }
        operation.start()
        assertTrue(operationStarted.await(5, TimeUnit.SECONDS))

        val closer = Thread {
            gate.closeOnce { handleReleased.set(true) }
            closeFinished.countDown()
        }
        closer.start()

        assertFalse(closeFinished.await(100, TimeUnit.MILLISECONDS))
        assertFalse(handleReleased.get())
        finishOperation.countDown()
        assertTrue(closeFinished.await(5, TimeUnit.SECONDS))
        operation.join(5000)
        closer.join(5000)
        assertTrue(handleReleased.get())
    }

    @Test
    fun closedEngineRejectsNewOperationsAndCloseIsIdempotent() {
        val gate = EngineLifecycleGate()
        var releaseCount = 0
        gate.closeOnce { releaseCount++ }
        gate.closeOnce { releaseCount++ }
        assertTrue(releaseCount == 1)

        try {
            gate.withOpenSession { throw AssertionError("closed engine must reject work") }
            throw AssertionError("Expected closed engine to reject work")
        } catch (_: IllegalStateException) {
            // Expected.
        }
    }
}