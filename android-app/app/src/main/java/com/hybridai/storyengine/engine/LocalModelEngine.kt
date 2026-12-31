package com.hybridai.storyengine.engine

import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class EngineGenerationResult(val text: String, val diagnostics: String)

interface LocalModelEngine {
    val isReady: Boolean
    suspend fun generate(prompt: String, role: EngineRole, onProgress: ((String, String) -> Unit)? = null, shouldContinue: (() -> Boolean)? = null): String

    /** Exact prompt token count after the model's real GGUF chat template, when supported. */
    suspend fun countPromptTokens(prompt: String, role: EngineRole): Int? = null
    fun contextWindow(role: EngineRole): Int? = null
    fun maxGenerationTokens(role: EngineRole): Int? = null

    suspend fun generateWithMetrics(
        prompt: String,
        role: EngineRole,
        onProgress: ((String, String) -> Unit)? = null,
        shouldContinue: (() -> Boolean)? = null
    ): EngineGenerationResult = EngineGenerationResult(
        generate(prompt, role, onProgress, shouldContinue),
        ""
    )
}

class GenerationCancelledException(val partialText: String, val diagnostics: String = "") : Exception("Generación detenida.")

class GenerationLimitException(val partialText: String, val diagnostics: String = "") : Exception("La respuesta alcanzó el límite de generación.")

class EngineGenerationException(message: String, val diagnostics: String) : Exception(message)

class PromptBudgetExceededException(
    val promptTokens: Int,
    val maximumPromptTokens: Int,
    val contextTokens: Int,
    val reservedOutputTokens: Int
) : Exception(
    "El prompt ocupa $promptTokens tokens; el máximo seguro es $maximumPromptTokens " +
        "para un contexto de $contextTokens, reservando $reservedOutputTokens tokens para la respuesta."
)

enum class EngineRole { ORCHESTRATOR, NARRATOR }

data class ModelConfig(
    val contextSize: Int = 2048,
    // A balanced default for sustained mobile inference. Thermal status may
    // lower these values before a new request if Android reports excess heat.
    val threadCount: Int = Runtime.getRuntime().availableProcessors().coerceIn(2, 3),
    val batchThreadCount: Int = Runtime.getRuntime().availableProcessors().coerceIn(3, 4),
    val gpuLayers: Int = 0,
    val maxTokens: Int = 576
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
    private val deviceCapabilities = DeviceCapabilitiesProvider.capture(appContext)
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val modelsDir = File(appContext.filesDir, "models").canonicalFile.apply { mkdirs() }
    @Volatile var lastMetrics: String = ""
        private set
    @Volatile var lastModelInfo: String = ""
        private set
    private val modelInfos = mutableMapOf<EngineRole, String>()
    private val handles = mutableMapOf<EngineRole, Long>()
    @Volatile private var loadedRoles: Set<EngineRole> = emptySet()
    // Epoch of the request currently owning the engine mutex; used by Stop/lifecycle.
    private val activeRequestEpoch = AtomicLong(-1L)

    fun modelInfo(role: EngineRole): String = modelInfos[role].orEmpty()
    fun isModelLoaded(role: EngineRole): Boolean = role in loadedRoles
    override fun contextWindow(role: EngineRole): Int {
        val configured = if (role == EngineRole.NARRATOR) {
            maxOf(config.contextSize, NARRATOR_CONTEXT_SIZE)
        } else {
            config.contextSize
        }
        return configured.coerceIn(512, 32768)
    }
    override fun maxGenerationTokens(role: EngineRole): Int =
        (if (role == EngineRole.ORCHESTRATOR) minOf(config.maxTokens, 320) else config.maxTokens)
            .coerceIn(1, 4096)

    private val mutex = Mutex()

    override suspend fun countPromptTokens(prompt: String, role: EngineRole): Int =
        withContext(Dispatchers.IO) {
            require(prompt.isNotBlank()) { "El prompt está vacío." }
            mutex.withLock {
                val thermalStatus = currentThermalStatus()
                if (role == EngineRole.ORCHESTRATOR && shouldDeferBackgroundWork(thermalStatus)) {
                    throw BackgroundWorkDeferredException(
                        preflightMetricsLabel(role.name, "conteo de tokens aplazado por política térmica", thermalStatus)
                    )
                }
                if (isCriticalThermalStatus(thermalStatus)) {
                    throw ThermalProtectionException(
                        diagnostics = preflightMetricsLabel(role.name, "conteo de tokens bloqueado por temperatura", thermalStatus)
                    )
                }
                val handle = handles[role] ?: error("No hay un modelo cargado para el rol $role.")
                val count = bridge.nativeCountPromptTokens(handle, prompt)
                if (count < 0) {
                    throw EngineGenerationException(
                        "No se pudo contar el prompt con el tokenizador GGUF. ${bridge.nativeLastError()}",
                        lastMetrics
                    )
                }
                count
            }
        }

    companion object {
        private const val NARRATOR_CONTEXT_SIZE = 4096
    }

    override val isReady: Boolean
        get() = EngineRole.ORCHESTRATOR in loadedRoles && EngineRole.NARRATOR in loadedRoles

    suspend fun loadModel(role: EngineRole, fileName: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            var uncommittedHandle = 0L
            try {
            require(fileName.matches(Regex("[A-Za-z0-9._-]+\\.gguf", RegexOption.IGNORE_CASE))) {
                "Nombre de modelo no válido. Usa un archivo .gguf local."
            }
            val file = File(modelsDir, fileName).canonicalFile
            require(file.parentFile == modelsDir && file.isFile && file.length() > 0) {
                "No se encuentra el GGUF en la carpeta privada de modelos: ${file.name}"
            }
            val thermalStatus = currentThermalStatus()
            if (isCriticalThermalStatus(thermalStatus)) {
                throw ThermalProtectionException(
                    diagnostics = preflightMetricsLabel(role.name, "carga bloqueada por temperatura crítica", thermalStatus)
                )
            }
            if (role == EngineRole.ORCHESTRATOR && shouldDeferOrchestratorModelLoad(thermalStatus)) {
                throw OrchestratorModelLoadDeferredException(
                    preflightMetricsLabel(role.name, "carga manual aplazada por temperatura severa", thermalStatus)
                )
            }
            val profile = resolveThermalThreadProfile(
                thermalStatus,
                config.threadCount,
                config.batchThreadCount
            )
            unloadModelInternal(role)
            // Diagnostic only: capture volatile free memory after releasing this
            // role's previous model and immediately before native allocation.
            val memoryBeforeLoad = DeviceMemorySnapshotProvider.capture(appContext)
            // The Narrator carries a larger literary instruction set and story
            // profile than the Orchestrator. Give it a 4K context window while
            // keeping the compact Orchestrator context to limit total RAM use.
            val roleContextSize = if (role == EngineRole.NARRATOR) {
                maxOf(config.contextSize, NARRATOR_CONTEXT_SIZE)
            } else {
                config.contextSize
            }
            val handle = bridge.nativeLoadModel(
                file.absolutePath,
                roleContextSize.coerceIn(512, 32768),
                config.threadCount.coerceIn(1, 16),
                config.gpuLayers.coerceIn(0, 999),
                appContext.applicationInfo.nativeLibraryDir
            )
            uncommittedHandle = handle
            check(handle != 0L) { bridge.nativeLastError().ifBlank { "No se pudo cargar el modelo nativo." } }
            bridge.nativeSetThreads(handle, profile.generationThreads, profile.batchThreads)
            val modelInfo = bridge.nativeModelInfo(handle).ifBlank { "Contexto activo no disponible" }
            // Warm the Narrator's CPU kernels and mapped model weights before the
            // first user turn. The one-token pass is cleared from KV immediately.
            val warmupInfo = if (role == EngineRole.NARRATOR) {
                bridge.nativeWarmup(handle)
            } else {
                ""
            }
            val roleModelInfo = listOf(
                modelInfo, warmupInfo, deviceCapabilities.diagnosticSummary(), memoryBeforeLoad.diagnosticSummary()
            ).filter { it.isNotBlank() }.joinToString(" · ")
            modelInfos[role] = roleModelInfo
            lastModelInfo = roleModelInfo
            handles[role] = handle
            uncommittedHandle = 0L
            loadedRoles = handles.keys.toSet()
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            if (uncommittedHandle != 0L) runCatching { bridge.nativeUnloadModel(uncommittedHandle) }
            throw cancelled
        } catch (error: Throwable) {
            if (uncommittedHandle != 0L) runCatching { bridge.nativeUnloadModel(uncommittedHandle) }
            Result.failure(error)
        }
        }
    }

    override suspend fun generate(
        prompt: String,
        role: EngineRole,
        onProgress: ((String, String) -> Unit)?,
        shouldContinue: (() -> Boolean)?
    ): String = generateWithMetrics(prompt, role, onProgress, shouldContinue).text

    override suspend fun generateWithMetrics(
        prompt: String,
        role: EngineRole,
        onProgress: ((String, String) -> Unit)?,
        shouldContinue: (() -> Boolean)?
    ): EngineGenerationResult = withContext(Dispatchers.IO) {
        require(prompt.isNotBlank()) { "El prompt está vacío." }
        mutex.withLock {
            // Reserve the cancellation epoch as soon as this request owns the engine slot,
            // before tokenization and other preflight work can delay JNI entry.
            val requestEpoch = bridge.nativeCaptureCancellationEpoch()
            activeRequestEpoch.set(requestEpoch)
            // Reset the shared diagnostic before any early exit. Otherwise an
            // Orchestrator deferral could display the Narrator's previous metrics.
            val thermalStatus = currentThermalStatus()
            lastMetrics = preflightMetricsLabel(role.name, "preparando inferencia", thermalStatus)
            // A queued background request must not start after a newer player turn
            // has taken priority while it was waiting for the native model slot.
            if (shouldContinue?.invoke() == false) {
                lastMetrics = preflightMetricsLabel(role.name, "cancelada antes de inferencia", thermalStatus)
                throw GenerationCancelledException("", lastMetrics)
            }
            val handle = handles[role] ?: error("No hay un modelo cargado para el rol $role.")
            if (role == EngineRole.ORCHESTRATOR && shouldDeferBackgroundWork(thermalStatus)) {
                lastMetrics = preflightMetricsLabel(role.name, "aplazada antes de inferencia", thermalStatus)
                throw BackgroundWorkDeferredException(lastMetrics)
            }
            if (isCriticalThermalStatus(thermalStatus)) {
                lastMetrics = preflightMetricsLabel(role.name, "bloqueada antes de inferencia", thermalStatus)
                throw ThermalProtectionException(diagnostics = lastMetrics)
            }
            val profile = resolveThermalThreadProfile(
                thermalStatus,
                config.threadCount,
                config.batchThreadCount
            )
            // The Orchestrator is deliberately lower priority: fewer CPU workers
            // reduce peak contention and thermal load on mobile devices.
            val generationThreads = if (role == EngineRole.ORCHESTRATOR) {
                minOf(profile.generationThreads, 2)
            } else profile.generationThreads
            val batchThreads = if (role == EngineRole.ORCHESTRATOR) {
                minOf(profile.batchThreads, 2)
            } else profile.batchThreads
            bridge.nativeSetThreads(handle, generationThreads, batchThreads)
            val temperature = if (role == EngineRole.ORCHESTRATOR) 0.2f else 0.85f
            val roleMaxTokens = maxGenerationTokens(role)
            // Defensive engine-level guard: callers must reserve the full output
            // budget before native inference, not merely leave 64 tokens unused.
            val promptTokens = bridge.nativeCountPromptTokens(handle, prompt)
            if (promptTokens < 0) {
                throw EngineGenerationException(
                    "No se pudo contar el prompt con el tokenizador GGUF. ${bridge.nativeLastError()}",
                    lastMetrics
                )
            }
            val maximumPromptTokens = (contextWindow(role) - roleMaxTokens - 64).coerceAtLeast(1)
            if (promptTokens > maximumPromptTokens) {
                throw PromptBudgetExceededException(
                    promptTokens = promptTokens,
                    maximumPromptTokens = maximumPromptTokens,
                    contextTokens = contextWindow(role),
                    reservedOutputTokens = roleMaxTokens
                )
            }
            if (shouldContinue?.invoke() == false) {
                lastMetrics = preflightMetricsLabel(role.name, "cancelada antes de inferencia", currentThermalStatus())
                throw GenerationCancelledException("", lastMetrics)
            }
            // The epoch was reserved on entry to the engine slot, before preflight.
            if (shouldContinue?.invoke() == false) {
                bridge.nativeCancelGeneration()
                lastMetrics = preflightMetricsLabel(role.name, "cancelada antes de inferencia", currentThermalStatus())
                throw GenerationCancelledException("", lastMetrics)
            }
            val callback = onProgress?.let { listener ->
                object : NativeGenerationCallback {
                    override fun onProgress(stage: String, text: String) = listener(stage, text)
                }
            }
            val thermalAbort = AtomicBoolean(false)
            val peakThermalStatus = AtomicInteger(thermalStatus)
            val thermalListener = if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && powerManager != null
            ) {
                PowerManager.OnThermalStatusChangedListener { status ->
                    peakThermalStatus.updateAndGet { previous -> maxOf(previous, status) }
                    val shouldAbort = if (role == EngineRole.ORCHESTRATOR) {
                        shouldDeferBackgroundWork(status)
                    } else {
                        isCriticalThermalStatus(status)
                    }
                    if (shouldAbort) {
                        thermalAbort.set(true)
                        bridge.nativeCancelGenerationForRequest(requestEpoch)
                    }
                }
            } else {
                null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
                powerManager?.addThermalStatusListener(appContext.mainExecutor, thermalListener)
            }
            val result = try {
                // Close the small race between the initial thermal check and
                // listener registration before entering native inference.
                val thermalStatusBeforeNative = currentThermalStatus()
                if (role == EngineRole.ORCHESTRATOR && shouldDeferBackgroundWork(thermalStatusBeforeNative)) {
                    lastMetrics = preflightMetricsLabel(role.name, "aplazada antes de inferencia", thermalStatusBeforeNative)
                    throw BackgroundWorkDeferredException(lastMetrics)
                }
                lastMetrics = preflightMetricsLabel(role.name, "inferencia iniciada", thermalStatusBeforeNative)
                bridge.nativeGenerate(
                    handle,
                    requestEpoch,
                    prompt,
                    roleMaxTokens.coerceIn(1, 4096),
                    temperature,
                    repetitionPenalty = if (role == EngineRole.NARRATOR) 1.08f else 1.0f,
                    repetitionWindow = if (role == EngineRole.NARRATOR) 256 else 0,
                    callback
                )
            } finally {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && thermalListener != null) {
                    powerManager?.removeThermalStatusListener(thermalListener)
                }
            }
            val thermalStatusAtEnd = currentThermalStatus()
            peakThermalStatus.updateAndGet { previous -> maxOf(previous, thermalStatusAtEnd) }
            val thermalMetrics = " · térmica inicio=${thermalStatusLabel(thermalStatus)} pico=${thermalStatusLabel(peakThermalStatus.get())} fin=${thermalStatusLabel(thermalStatusAtEnd)}"
            lastMetrics = "${profile.label} · ${bridge.nativeLastMetrics()}$thermalMetrics"
            if (thermalAbort.get() && result.startsWith("HYBRID_CANCELLED:")) {
                if (role == EngineRole.ORCHESTRATOR) throw BackgroundWorkDeferredException(lastMetrics)
                throw ThermalProtectionException(result.removePrefix("HYBRID_CANCELLED:"), lastMetrics)
            }
            if (result.startsWith("HYBRID_CANCELLED:")) {
                throw GenerationCancelledException(result.removePrefix("HYBRID_CANCELLED:"), lastMetrics)
            }
            if (result.startsWith("HYBRID_LIMIT_REACHED:")) {
                throw GenerationLimitException(result.removePrefix("HYBRID_LIMIT_REACHED:"), lastMetrics)
            }
            if (result.startsWith("HYBRID_NATIVE_ERROR:")) {
                val detail = result.removePrefix("HYBRID_NATIVE_ERROR:").trim()
                throw EngineGenerationException(
                    "Error del motor (${role.name}). ${modelInfo(role)}. Prompt recibido: ${prompt.length} caracteres. Detalle nativo: $detail",
                    lastMetrics
                )
            }
            EngineGenerationResult(result, lastMetrics)
        }
    }

    private fun currentThermalStatus(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: -1 }.getOrDefault(-1)
        } else {
            -1
        }

    fun cancelGeneration() {
        val requestEpoch = activeRequestEpoch.get()
        if (requestEpoch >= 0L) {
            bridge.nativeCancelGenerationForRequest(requestEpoch)
        }
    }

    suspend fun unloadModel(role: EngineRole) = withContext(Dispatchers.IO) { mutex.withLock { unloadModelInternal(role) } }

    private fun unloadModelInternal(role: EngineRole) {
        handles.remove(role)?.let(bridge::nativeUnloadModel)
        loadedRoles = handles.keys.toSet()
        modelInfos.remove(role)
    }

    override fun close() {
        // close() is called during owner teardown; all active operations must be cancelled first.
        handles.values.toList().forEach(bridge::nativeUnloadModel)
        handles.clear()
        loadedRoles = emptySet()
    }
}
