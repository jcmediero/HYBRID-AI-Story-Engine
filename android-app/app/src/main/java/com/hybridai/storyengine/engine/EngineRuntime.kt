package com.hybridai.storyengine.engine

import android.content.Context

/**
 * Keeps native model handles alive for the lifetime of the application process,
 * rather than tying them to a Compose screen or Activity instance.
 *
 * Android may still terminate the process under memory pressure. In that case
 * native memory is reclaimed by the OS and a fresh process starts with no models
 * loaded; callers must always inspect isModelLoaded before using a role.
 */
object EngineRuntime {
    @Volatile
    private var instance: NativeLlamaEngine? = null

    fun get(context: Context): NativeLlamaEngine {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: NativeLlamaEngine(context.applicationContext).also { instance = it }
        }
    }

    /** Stop an in-flight JNI generation without unloading process-scoped model handles. */
    fun cancelActiveGeneration() {
        instance?.cancelGeneration()
    }
}
