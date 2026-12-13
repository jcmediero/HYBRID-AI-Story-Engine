package com.hybridai.storyengine.engine

/** Receives inference stages and progressive text from the native worker thread. */
interface NativeGenerationCallback {
    fun onProgress(stage: String, text: String)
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
