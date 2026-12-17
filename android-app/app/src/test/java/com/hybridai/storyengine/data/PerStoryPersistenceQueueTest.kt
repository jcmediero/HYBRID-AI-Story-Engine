package com.hybridai.storyengine.data

import kotlinx.coroutines.CompletableDeferred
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
}
