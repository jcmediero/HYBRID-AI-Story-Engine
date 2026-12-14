package com.hybridai.storyengine.engine

import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

interface LocalModelEngine {
    val isReady: Boolean
    suspend fun generate(prompt: String, role: EngineRole, onProgress: ((String, String) -> Unit)? = null): String
}

class GenerationCancelledException(val partialText: String) : Exception("Generación detenida.")

enum class EngineRole { ORCHESTRATOR, NARRATOR }

data class ModelConfig(
    val contextSize: Int = 2048,
    val threadCount: Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
    val gpuLayers: Int = 0,
    val maxTokens: Int = 192
)

/**
 * Owns two independent local model slots. GGUF files must be copied into
 * filesDir/models by an explicit future import flow; arbitrary paths are rejected.
 */
class NativeLlamaEngine(
    context: Context,
    private val config: ModelConfig = ModelConfig(),
    private val bridge: NativeBridge = NativeBridge()
) : LocalModelEngine, AutoCloseable {
    private val appContext = context.applicationContext
    private val modelsDir = File(appContext.filesDir, "models").canonicalFile.apply { mkdirs() }
    @Volatile var lastMetrics: String = ""
        private set
    private val handles = mutableMapOf<EngineRole, Long>()
    private val mutex = Mutex()

    override val isReady: Boolean
        get() = handles[EngineRole.ORCHESTRATOR] != null && handles[EngineRole.NARRATOR] != null

    suspend fun loadModel(role: EngineRole, fileName: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock { runCatching {
            require(fileName.matches(Regex("[A-Za-z0-9._-]+\\.gguf", RegexOption.IGNORE_CASE))) {
                "Nombre de modelo no válido. Usa un archivo .gguf local."
            }
            val file = File(modelsDir, fileName).canonicalFile
            require(file.parentFile == modelsDir && file.isFile && file.length() > 0) {
                "No se encuentra el GGUF en la carpeta privada de modelos: ${file.name}"
            }
            unloadModelInternal(role)
            val handle = bridge.nativeLoadModel(
                file.absolutePath,
                config.contextSize.coerceIn(512, 32768),
                config.threadCount.coerceIn(1, 16),
                config.gpuLayers.coerceIn(0, 999)
            )
            check(handle != 0L) { bridge.nativeLastError().ifBlank { "No se pudo cargar el modelo nativo." } }
            handles[role] = handle
        } }
    }

    override suspend fun generate(prompt: String, role: EngineRole, onProgress: ((String, String) -> Unit)?): String = withContext(Dispatchers.IO) {
        require(prompt.isNotBlank()) { "El prompt está vacío." }
        mutex.withLock {
            val handle = handles[role] ?: error("No hay un modelo cargado para el rol $role.")
            val temperature = if (role == EngineRole.ORCHESTRATOR) 0.2f else 0.85f
            val (generationThreads, batchThreads) = recommendedThreadCounts()
            bridge.nativeSetThreads(handle, generationThreads, batchThreads)
            bridge.nativeResetCancellation()
            val callback = onProgress?.let { listener ->
                object : NativeGenerationCallback {
                    override fun onProgress(stage: String, text: String) = listener(stage, text)
                }
            }
            val result = bridge.nativeGenerate(handle, prompt, config.maxTokens.coerceIn(1, 4096), temperature, callback)
            lastMetrics = bridge.nativeLastMetrics()
            if (result.startsWith("HYBRID_CANCELLED:")) {
                throw GenerationCancelledException(result.removePrefix("HYBRID_CANCELLED:"))
            }
            check(!result.startsWith("HYBRID_NATIVE_ERROR:")) {
                result.removePrefix("HYBRID_NATIVE_ERROR:").trim()
            }
            result
        }
    }

    private fun recommendedThreadCounts(): Pair<Int, Int> {
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            powerManager?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        } else {
            PowerManager.THERMAL_STATUS_NONE
        }
        return when {
            thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> 2 to 3
            thermalStatus >= PowerManager.THERMAL_STATUS_LIGHT -> 3 to 4
            else -> config.threadCount.coerceIn(2, 4) to config.threadCount.coerceIn(2, 4)
        }
    }

    fun cancelGeneration() {
        bridge.nativeCancelGeneration()
    }

    suspend fun unloadModel(role: EngineRole) = withContext(Dispatchers.IO) { mutex.withLock { unloadModelInternal(role) } }

    private fun unloadModelInternal(role: EngineRole) {
        handles.remove(role)?.let(bridge::nativeUnloadModel)
    }

    override fun close() {
        // close() is called during owner teardown; all active operations must be cancelled first.
        handles.values.toList().forEach(bridge::nativeUnloadModel)
        handles.clear()
    }
}
