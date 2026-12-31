package com.hybridai.storyengine.engine

/** Receives native inference progress and the text generated so far. */
interface NativeGenerationCallback {
    fun onProgress(stage: String, text: String)
}

/** Thin JNI boundary. The native library is built with the Android app. */
class NativeBridge {
    external fun nativeLoadModel(
        modelPath: String,
        contextSize: Int,
        threadCount: Int,
        gpuLayers: Int,
        backendDirectory: String
    ): Long

    external fun nativeModelInfo(handle: Long): String
    external fun nativeWarmup(handle: Long): String
    external fun nativeCountPromptTokens(handle: Long, prompt: String): Int

    external fun nativeGenerate(handle: Long, requestEpoch: Long, prompt: String, maxTokens: Int, temperature: Float, repetitionPenalty: Float, repetitionWindow: Int, callback: NativeGenerationCallback?): String
    external fun nativeSetThreads(handle: Long, generationThreads: Int, batchThreads: Int)
    external fun nativeLastMetrics(): String
    external fun nativeCaptureCancellationEpoch(): Long
    external fun nativeCancelGeneration()
    external fun nativeCancelGenerationForRequest(requestEpoch: Long): Boolean
    external fun nativeUnloadModel(handle: Long)
    external fun nativeLastError(): String

    companion object {
        init {
            System.loadLibrary("hybrid_inference")
        }
    }
}
