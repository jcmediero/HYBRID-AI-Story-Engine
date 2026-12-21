package com.hybridai.storyengine.engine

/**
 * Pure policy for CPU scheduling under Android thermal pressure.
 * Android thermal status values follow PowerManager.THERMAL_STATUS_*:
 * NONE=0, LIGHT=1, MODERATE=2, SEVERE=3, CRITICAL=4, EMERGENCY=5, SHUTDOWN=6.
 */
internal data class ThermalThreadProfile(
    val generationThreads: Int,
    val batchThreads: Int,
    val label: String
)

internal fun isCriticalThermalStatus(status: Int): Boolean = status >= 4

internal fun thermalStatusLabel(status: Int): String = when (status) {
    -1 -> "no disponible"
    0 -> "normal"
    1 -> "ligero"
    2 -> "moderado"
    3 -> "severo"
    4 -> "crítico"
    5 -> "emergencia"
    6 -> "apagado"
    else -> "desconocido($status)"
}

/** Describes a pre-inference outcome without reusing metrics from another engine role. */
internal fun preflightMetricsLabel(role: String, reason: String, thermalStatus: Int): String =
    role + " · " + reason + " · térmica=" + thermalStatusLabel(thermalStatus)

/** Background maintenance yields as soon as Android reports moderate thermal pressure. */
internal fun shouldDeferBackgroundWork(status: Int): Boolean = status >= 2

/** Manual model activation is allowed at moderate pressure; severe pressure still blocks allocation. */
internal fun shouldDeferOrchestratorModelLoad(status: Int): Boolean = status >= 3

/** Resume a deferred batch only when thermal pressure falls below the background-work threshold. */
internal fun shouldResumeDeferredBackgroundWork(previousStatus: Int, currentStatus: Int): Boolean =
    shouldDeferBackgroundWork(previousStatus) && !shouldDeferBackgroundWork(currentStatus)

internal fun resolveThermalThreadProfile(
    status: Int,
    defaultGenerationThreads: Int,
    defaultBatchThreads: Int
): ThermalThreadProfile = when (status) {
    2 -> ThermalThreadProfile(2, 3, "Perfil térmico moderado · 2/3 hilos")
    3 -> ThermalThreadProfile(1, 2, "Perfil térmico alto · 1/2 hilos")
    else -> ThermalThreadProfile(
        defaultGenerationThreads.coerceIn(1, 16),
        defaultBatchThreads.coerceIn(1, 16),
        "Perfil equilibrado · ${defaultGenerationThreads}/${defaultBatchThreads} hilos"
    )
}

/** Raised when inference is blocked or interrupted to protect an overheated device. */
class ThermalProtectionException(val partialText: String = "", val diagnostics: String = "") :
    Exception("El móvil ha alcanzado una temperatura elevada. La generación se ha detenido para proteger el dispositivo. Espera a que se enfríe antes de continuar.")

/** Background maintenance is postponed without treating the player's scene as failed. */
class BackgroundWorkDeferredException(val diagnostics: String = "") :
    Exception("El Orquestador ha aplazado la actualización para reducir la carga térmica del dispositivo.")

/** Manual Orchestrator activation is postponed only at severe thermal pressure. */
class OrchestratorModelLoadDeferredException(val diagnostics: String = "") :
    Exception("La temperatura del dispositivo es severa. La carga manual del Orquestador se ha aplazado hasta que se enfríe.")
