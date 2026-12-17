package com.hybridai.storyengine.engine

/** Thin JNI boundary. The native library is built with the Android app. */
class NativeBridge {
    external fun nativeLoadModel(
        modelPath: String,
        contextSize: Int,
        threadCount: Int,
        gpuLayers: Int
    ): Long

    external fun nativeGenerate(handle: Long, prompt: String, maxTokens: Int, temperature: Float): String
    external fun nativeResetCancellation(handle: Long)
    external fun nativeCancelGeneration(handle: Long)
    external fun nativeLastMetrics(): String
    external fun nativeUnloadModel(handle: Long)
    external fun nativeLastError(): String

    companion object {
        init {
            System.loadLibrary("hybrid_inference")
        }
    }
}
