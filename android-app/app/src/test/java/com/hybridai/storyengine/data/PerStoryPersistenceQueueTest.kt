package com.hybridai.storyengine.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class PerStoryPersistenceQueueTest {
    @Test
    fun operationsForOneStoryAreSerializedInSubmissionOrder() = runBlocking {
        val queue = PerStoryPersistenceQueue()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()

        val first = async(Dispatchers.Default) {
            queue.execute("story-a") {
                events += "first-start"
                firstEntered.complete(Unit)
                releaseFirst.await()
                events += "first-end"
            }
        }
        firstEntered.await()

        val second = async(Dispatchers.Default) {
            queue.execute("story-a") {
                events += "second"
            }
        }
        yield()
        assertEquals(listOf("first-start"), events)

        releaseFirst.complete(Unit)
        withTimeout(2_000) {
            first.await()
            second.await()
        }
        assertEquals(listOf("first-start", "first-end", "second"), events)
    }

    @Test
    fun queuedWritersForOneStoryAcquireTheLockInFifoOrder() = runBlocking {
        val queue = PerStoryPersistenceQueue()
        val events = Collections.synchronizedList(mutableListOf<Int>())
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()

        val first = async(start = CoroutineStart.UNDISPATCHED) {
            queue.execute("story-a") {
                events += 1
                firstEntered.complete(Unit)
                releaseFirst.await()
            }
        }
        firstEntered.await()

        // UNDISTPATCHED starts each caller immediately, so each reaches the
        // contended Mutex in the exact order in which it is submitted here.
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            queue.execute("story-a") { events += 2 }
        }
        val third = async(start = CoroutineStart.UNDISPATCHED) {
            queue.execute("story-a") { events += 3 }
        }
        val fourth = async(start = CoroutineStart.UNDISPATCHED) {
            queue.execute("story-a") { events += 4 }
        }

        assertEquals(listOf(1), events)
        releaseFirst.complete(Unit)
        withTimeout(2_000) {
            first.await()
            second.await()
            third.await()
            fourth.await()
        }
        assertEquals(listOf(1, 2, 3, 4), events)
    }

    @Test
    fun differentStoriesCanPersistConcurrently() = runBlocking {
        val queue = PerStoryPersistenceQueue()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondEntered = CompletableDeferred<Unit>()

        val first = async(Dispatchers.Default) {
            queue.execute("story-a") {
                firstEntered.complete(Unit)
                releaseFirst.await()
            }
        }
        firstEntered.await()

        val second = async(Dispatchers.Default) {
            queue.execute("story-b") {
                secondEntered.complete(Unit)
            }
        }
        withTimeout(2_000) { secondEntered.await() }

        releaseFirst.complete(Unit)
        withTimeout(2_000) {
            first.await()
            second.await()
        }
        assertTrue(first.isCompleted && second.isCompleted)
    }

    @Test
    fun failedOperationReleasesStoryLockForNextWrite() = runBlocking {
        val queue = PerStoryPersistenceQueue()
        val failure = runCatching {
            queue.execute("story-a") {
                error("simulated disk failure")
            }
        }.exceptionOrNull()

        assertNotNull(failure)
        assertEquals("simulated disk failure", failure?.message)
        val recovered = queue.execute("story-a") { "saved" }
        assertEquals("saved", recovered)
    }

    @Test
    fun blankStoryIdIsRejectedBeforeRunningOperation() = runBlocking {
        var invoked = false
        val failure = runCatching {
            PerStoryPersistenceQueue().execute(" ") {
                invoked = true
            }
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(false, invoked)
    }

    @Test
    fun deletingStoryClosesQueueAgainstLaterWrites() = runBlocking {
        val queue = PerStoryPersistenceQueue()
        val deleted = queue.executeAndClose("story-a") { "deleted" }
        assertEquals("deleted", deleted)

        var lateWriteRan = false
        val failure = runCatching {
            queue.execute("story-a") { lateWriteRan = true }
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(false, lateWriteRan)
    }

    @Test
    fun failedDeleteDoesNotCloseStoryQueue() = runBlocking {
        val queue = PerStoryPersistenceQueue()
        val failure = runCatching {
            queue.executeAndClose("story-a") {
                error("simulated delete failure")
            }
        }.exceptionOrNull()

        assertEquals("simulated delete failure", failure?.message)
        assertEquals("saved", queue.execute("story-a") { "saved" })
    }


    @Test
    fun deleteWaitsForEarlierWritesThenRejectsEveryLaterWrite() = runBlocking {
        val queue = PerStoryPersistenceQueue()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()

        val firstWrite = async(start = CoroutineStart.UNDISPATCHED) {
            queue.execute("story-a") {
                events += "write-start"
                firstEntered.complete(Unit)
                releaseFirst.await()
                events += "write-finished"
            }
        }
        firstEntered.await()

        val queuedWrite = async(start = CoroutineStart.UNDISPATCHED) {
            queue.execute("story-a") { events += "queued-write" }
        }
        val deletion = async(start = CoroutineStart.UNDISPATCHED) {
            queue.executeAndClose("story-a") {
                events += "delete"
                "deleted"
            }
        }
        var lateWriteRan = false
        val lateWrite = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                queue.execute("story-a") { lateWriteRan = true }
            }.exceptionOrNull()
        }

        assertEquals(listOf("write-start"), events)
        releaseFirst.complete(Unit)

        withTimeout(2_000) {
            firstWrite.await()
            queuedWrite.await()
            assertEquals("deleted", deletion.await())
            assertTrue(lateWrite.await() is IllegalStateException)
        }

        assertEquals(listOf("write-start", "write-finished", "queued-write", "delete"), events)
        assertEquals(false, lateWriteRan)
    }

}
