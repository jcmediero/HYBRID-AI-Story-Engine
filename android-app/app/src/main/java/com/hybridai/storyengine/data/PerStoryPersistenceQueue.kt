package com.hybridai.storyengine.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Serializes blocking persistence work independently for each story.
 *
 * The operation runs on [ioDispatcher] while its story lock is held, so a later
 * write for the same story cannot overtake it. Mutex provides fair FIFO lock
 * acquisition for waiting callers. Different stories remain
 * independent. Exceptions are propagated and always release the lock.
 *
 * Keep this queue at the owner lifetime of the persistence workflow. Story IDs
 * are bounded by the user's stored stories; locks are retained to avoid unsafe
 * lock eviction while another coroutine may already be waiting on one.
 */
class PerStoryPersistenceQueue(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val closedStories = ConcurrentHashMap.newKeySet<String>()

    suspend fun <T> execute(
        storyId: String,
        operation: suspend () -> T
    ): T {
        require(storyId.isNotBlank()) { "Story ID must not be blank." }
        val lock = locks.computeIfAbsent(storyId) { Mutex() }
        return lock.withLock {
            withContext(ioDispatcher) {
                check(storyId !in closedStories) {
                    "Persistence is closed for deleted story '$storyId'."
                }
                operation()
            }
        }
    }

    /**
     * Runs the terminal delete after all earlier writes for this story, then
     * rejects every later write. A failed delete leaves the story writable.
     */
    suspend fun <T> executeAndClose(
        storyId: String,
        operation: suspend () -> T
    ): T {
        require(storyId.isNotBlank()) { "Story ID must not be blank." }
        val lock = locks.computeIfAbsent(storyId) { Mutex() }
        return lock.withLock {
            withContext(ioDispatcher) {
                check(storyId !in closedStories) {
                    "Persistence is already closed for deleted story '$storyId'."
                }
                val result = operation()
                closedStories.add(storyId)
                result
            }
        }
    }
}
