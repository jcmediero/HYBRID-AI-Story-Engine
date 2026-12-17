package com.hybridai.storyengine.engine

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Serializes native model operations and defers teardown without blocking the caller. */
internal class EngineLifecycleGate {
    private val lock = ReentrantLock()
    private val closed = AtomicBoolean(false)
    @Volatile private var pendingClose: (() -> Unit)? = null

    fun <T> withOpenSession(block: () -> T): T = lock.withLock {
        check(!closed.get()) { "El motor local ya está cerrado." }
        try {
            block()
        } finally {
            releaseIfClosing()
        }
    }

    /** Marks the engine closed immediately; cleanup runs now or after active JNI work exits. */
    fun closeOnce(block: () -> Unit) {
        if (!closed.compareAndSet(false, true)) return
        pendingClose = block
        if (!lock.isHeldByCurrentThread && lock.tryLock()) {
            try {
                releaseIfClosing()
            } finally {
                lock.unlock()
            }
        }
    }

    private fun releaseIfClosing() {
        if (!closed.get()) return
        val cleanup = pendingClose ?: return
        pendingClose = null
        cleanup()
    }
}