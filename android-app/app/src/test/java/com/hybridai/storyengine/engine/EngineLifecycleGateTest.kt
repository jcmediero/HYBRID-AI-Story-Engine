package com.hybridai.storyengine.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class EngineLifecycleGateTest {
    @Test
    fun independentModelSessionsCanRunConcurrently() {
        val gate = EngineLifecycleGate()
        val entered = CountDownLatch(2)
        val release = CountDownLatch(1)
        val active = AtomicInteger(0)
        val maximumActive = AtomicInteger(0)
        val workers = (1..2).map {
            Thread {
                gate.withOpenSession {
                    val now = active.incrementAndGet()
                    maximumActive.updateAndGet { previous -> maxOf(previous, now) }
                    entered.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                    active.decrementAndGet()
                }
            }.also { it.start() }
        }
        assertTrue("both model sessions should enter concurrently", entered.await(5, TimeUnit.SECONDS))
        release.countDown()
        workers.forEach { it.join(5000) }
        assertTrue(maximumActive.get() == 2)
    }

    @Test
    fun closeDefersHandleReleaseUntilActiveOperationsExit() {
        val gate = EngineLifecycleGate()
        val entered = CountDownLatch(2)
        val finish = CountDownLatch(1)
        val released = AtomicBoolean(false)
        val workers = (1..2).map {
            Thread { gate.withOpenSession { entered.countDown(); check(finish.await(5, TimeUnit.SECONDS)) } }
                .also { it.start() }
        }
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        gate.closeOnce { released.set(true) }
        assertFalse("handles remain alive while inference is active", released.get())
        finish.countDown()
        workers.forEach { it.join(5000) }
        assertTrue(released.get())
    }

    @Test
    fun closeIsIdempotentAndRejectsNewOperations() {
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