package com.hybridai.storyengine.engine

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/** Allows independent model sessions to infer concurrently and defers teardown safely. */
internal class EngineLifecycleGate {
    private val lock = ReentrantReadWriteLock()
    private val closed = AtomicBoolean(false)
    @Volatile private var pendingClose: (() -> Unit)? = null

    fun <T> withOpenSession(block: () -> T): T = lock.read {
        check(!closed.get()) { "El motor local ya está cerrado." }
        try { block() } finally { tryFinalizeClose() }
    }

    /** Model-map mutations require exclusive access; inference uses the shared read lock. */
    fun <T> withExclusiveSession(block: () -> T): T = lock.write {
        check(!closed.get()) { "El motor local ya está cerrado." }
        try { block() } finally { tryFinalizeClose() }
    }

    /** Marks the engine closed immediately; cleanup waits until all active leases exit. */
    fun closeOnce(block: () -> Unit) {
        if (!closed.compareAndSet(false, true)) return
        pendingClose = block
        if (lock.readHoldCount == 0 && !lock.isWriteLockedByCurrentThread) tryFinalizeClose()
    }

    private fun tryFinalizeClose() {
        if (!closed.get() || pendingClose == null) return
        val writeLock = lock.writeLock()
        if (!writeLock.tryLock()) return
        try {
            val cleanup = pendingClose ?: return
            pendingClose = null
            cleanup()
        } finally {
            writeLock.unlock()
        }
    }
}