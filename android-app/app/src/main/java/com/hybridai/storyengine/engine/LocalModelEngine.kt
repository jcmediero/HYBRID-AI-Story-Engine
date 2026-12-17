package com.hybridai.storyengine.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class GenerationCancelledException(val partialText: String) : Exception("Generación detenida.")

interface LocalModelEngine {
    val isReady: Boolean
    suspend fun generate(prompt: String, role: EngineRole): String
}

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
    private val modelsDir = File(context.filesDir, "models").canonicalFile.apply { mkdirs() }
    @Volatile var lastMetrics: String = ""
        private set
    private val handles = mutableMapOf<EngineRole, Long>()
    private val lifecycleGate = EngineLifecycleGate()
    @Volatile private var loadedRoles: Set<EngineRole> = emptySet()

    override val isReady: Boolean
        get() = EngineRole.ORCHESTRATOR in loadedRoles && EngineRole.NARRATOR in loadedRoles

    suspend fun loadModel(role: EngineRole, fileName: String): Result<Unit> = withContext(Dispatchers.IO) {
        lifecycleGate.withExclusiveSession { runCatching {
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
            loadedRoles = handles.keys.toSet()
        } }
    }

    override suspend fun generate(prompt: String, role: EngineRole): String = withContext(Dispatchers.IO) {
        require(prompt.isNotBlank()) { "El prompt está vacío." }
        lifecycleGate.withOpenSession {
            val handle = handles[role] ?: error("No hay un modelo cargado para el rol $role.")
            val temperature = if (role == EngineRole.ORCHESTRATOR) 0.2f else 0.85f
            bridge.nativeResetCancellation(handle)
            val result = bridge.nativeGenerate(handle, prompt, config.maxTokens.coerceIn(1, 4096), temperature)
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

    /** Requests cooperative cancellation for each currently loaded model session. */
    fun cancelGeneration() {
        runCatching {
            lifecycleGate.withOpenSession {
                handles.values.toList().forEach(bridge::nativeCancelGeneration)
            }
        }
    }

    suspend fun unloadModel(role: EngineRole) = withContext(Dispatchers.IO) {
        lifecycleGate.withExclusiveSession { unloadModelInternal(role) }
    }

    private fun unloadModelInternal(role: EngineRole) {
        handles.remove(role)?.let(bridge::nativeUnloadModel)
        loadedRoles = handles.keys.toSet()
    }

    override fun close() {
        // Stop advertising readiness immediately. The gate defers JNI handle release
        // until any active native operation has returned, without blocking the caller.
        loadedRoles = emptySet()
        lifecycleGate.closeOnce {
            handles.values.toList().forEach(bridge::nativeUnloadModel)
            handles.clear()
            loadedRoles = emptySet()
        }
    }
}
