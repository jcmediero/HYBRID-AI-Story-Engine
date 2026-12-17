package com.hybridai.storyengine.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class EngineLifecycleGateTest {
    @Test
    fun closeDefersHandleReleaseUntilActiveNativeOperationExits() {
        val gate = EngineLifecycleGate()
        val operationStarted = CountDownLatch(1)
        val finishOperation = CountDownLatch(1)
        val closeReturned = CountDownLatch(1)
        val handleReleased = AtomicBoolean(false)

        val operation = Thread {
            gate.withOpenSession {
                operationStarted.countDown()
                check(finishOperation.await(5, TimeUnit.SECONDS))
            }
        }
        operation.start()
        assertTrue(operationStarted.await(5, TimeUnit.SECONDS))

        gate.closeOnce { handleReleased.set(true) }
        closeReturned.countDown()
        assertTrue(closeReturned.await(100, TimeUnit.MILLISECONDS))
        assertFalse("native handle must remain alive during JNI use", handleReleased.get())

        finishOperation.countDown()
        operation.join(5000)
        assertFalse(operation.isAlive)
        assertTrue("deferred cleanup must run after JNI returns", handleReleased.get())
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