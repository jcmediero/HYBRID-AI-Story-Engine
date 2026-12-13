package com.hybridai.storyengine.engine

/** Receives progressive text snapshots from the native inference thread. */
interface NativeGenerationCallback {
    fun onText(text: String)
}

/** Thin JNI boundary. The native library is built with the Android app. */
class NativeBridge {
    external fun nativeLoadModel(
        modelPath: String,
        contextSize: Int,
        threadCount: Int,
        gpuLayers: Int
    ): Long

    external fun nativeGenerate(
        handle: Long,
        prompt: String,
        maxTokens: Int,
        temperature: Float,
        callback: NativeGenerationCallback?
    ): String

    external fun nativeUnloadModel(handle: Long)
    external fun nativeLastError(): String

    companion object {
        init {
            System.loadLibrary("hybrid_inference")
        }
    }
}
