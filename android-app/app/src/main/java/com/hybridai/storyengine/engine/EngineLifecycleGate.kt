package com.hybridai.storyengine.engine

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Serializes native model operations with synchronous owner teardown. */
internal class EngineLifecycleGate {
    private val lock = ReentrantLock()
    private var closed = false

    fun <T> withOpenSession(block: () -> T): T = lock.withLock {
        check(!closed) { "El motor local ya está cerrado." }
        block()
    }

    fun closeOnce(block: () -> Unit) = lock.withLock {
        if (!closed) {
            closed = true
            block()
        }
    }
}