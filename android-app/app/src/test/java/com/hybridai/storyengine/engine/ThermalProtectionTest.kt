package com.hybridai.storyengine.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalProtectionTest {
    @Test
    fun backgroundMaintenanceRunsWhenThermalStatusIsNormalOrLight() {
        assertFalse(shouldDeferBackgroundWork(0))
        assertFalse(shouldDeferBackgroundWork(1))
    }

    @Test
    fun backgroundMaintenanceYieldsAtModerateOrHigherThermalPressure() {
        assertTrue(shouldDeferBackgroundWork(2))
        assertTrue(shouldDeferBackgroundWork(3))
        assertTrue(shouldDeferBackgroundWork(4))
        assertTrue(shouldDeferBackgroundWork(5))
        assertTrue(shouldDeferBackgroundWork(6))
    }

    @Test
    fun unknownThermalStatusDoesNotDisableBackgroundMaintenanceOnOlderAndroid() {
        assertFalse(shouldDeferBackgroundWork(-1))
    }

    @Test
    fun thermalStatusLabelsCoverAndroidStatesAndUnknownValues() {
        assertTrue(thermalStatusLabel(-1) == "no disponible")
        assertTrue(thermalStatusLabel(0) == "normal")
        assertTrue(thermalStatusLabel(2) == "moderado")
        assertTrue(thermalStatusLabel(3) == "severo")
        assertTrue(thermalStatusLabel(4) == "crítico")
        assertTrue(thermalStatusLabel(6) == "apagado")
        assertTrue(thermalStatusLabel(9) == "desconocido(9)")
    }

    @Test
    fun narratorCriticalProtectionThresholdRemainsUnchanged() {
        assertFalse(isCriticalThermalStatus(3))
        assertTrue(isCriticalThermalStatus(4))
        assertTrue(isCriticalThermalStatus(5))
    }

    @Test
    fun preflightMetricsIdentifyTheCorrectEngineAndThermalReason() {
        assertTrue(
            preflightMetricsLabel("ORCHESTRATOR", "aplazada antes de inferencia", 2) ==
                "ORCHESTRATOR · aplazada antes de inferencia · térmica=moderado"
        )
        assertTrue(
            preflightMetricsLabel("NARRATOR", "bloqueada antes de inferencia", 4) ==
                "NARRATOR · bloqueada antes de inferencia · térmica=crítico"
        )
        assertTrue(
            preflightMetricsLabel("ORCHESTRATOR", "cancelada antes de inferencia", -1)
                .contains("térmica=no disponible")
        )
    }

    @Test
    fun deferredWorkExceptionKeepsItsOwnRequestMetricsSnapshot() {
        val snapshot = "ORCHESTRATOR · aplazada antes de inferencia · térmica=moderado"
        val error = BackgroundWorkDeferredException(snapshot)
        assertEquals(snapshot, error.diagnostics)
    }

    @Test
    fun thermalExceptionKeepsItsOwnRequestMetricsSnapshot() {
        val snapshot = "NARRATOR · bloqueada antes de inferencia · térmica=crítico"
        val error = ThermalProtectionException("texto parcial", snapshot)
        assertEquals(snapshot, error.diagnostics)
        assertEquals("texto parcial", error.partialText)
    }
    @Test
    fun cancellationExceptionKeepsItsOwnRequestMetricsSnapshot() {
        val snapshot = "ORCHESTRATOR · cancelada antes de inferencia · térmica=normal"
        val error = GenerationCancelledException("fragmento", snapshot)
        assertEquals(snapshot, error.diagnostics)
        assertEquals("fragmento", error.partialText)
    }
    @Test
    fun generationResultCarriesItsOwnMetricsSnapshot() {
        val snapshot = "NARRATOR · prefill=10.7 tok/s · térmica inicio=normal pico=normal fin=normal"
        val result = EngineGenerationResult("respuesta", snapshot)
        assertEquals("respuesta", result.text)
        assertEquals(snapshot, result.diagnostics)
    }
    @Test
    fun generationLimitExceptionKeepsItsOwnMetricsSnapshot() {
        val snapshot = "NARRATOR · límite alcanzado · térmica inicio=normal pico=normal fin=normal"
        val error = GenerationLimitException("texto parcial", snapshot)
        assertEquals(snapshot, error.diagnostics)
        assertEquals("texto parcial", error.partialText)
    }

    @Test
    fun nativeFailureKeepsItsOwnMetricsSnapshot() {
        val snapshot = "ORCHESTRATOR · inferencia iniciada · térmica=normal"
        val error = EngineGenerationException("fallo nativo", snapshot)
        assertEquals(snapshot, error.diagnostics)
        assertEquals("fallo nativo", error.message)
    }

    @Test
    fun manualOrchestratorLoadIsAllowedAtModerateThermalPressure() {
        assertFalse(shouldDeferOrchestratorModelLoad(0))
        assertFalse(shouldDeferOrchestratorModelLoad(1))
        assertFalse(shouldDeferOrchestratorModelLoad(2))
    }

    @Test
    fun manualOrchestratorLoadIsDeferredAtSevereOrHigherThermalPressure() {
        assertTrue(shouldDeferOrchestratorModelLoad(3))
        assertTrue(shouldDeferOrchestratorModelLoad(4))
        assertTrue(shouldDeferOrchestratorModelLoad(5))
        assertTrue(shouldDeferOrchestratorModelLoad(6))
    }

    @Test
    fun unknownThermalStatusDoesNotPreventManualOrchestratorLoad() {
        assertFalse(shouldDeferOrchestratorModelLoad(-1))
    }

    @Test
    fun severeLoadDeferralHasAnExplicitUserFacingReason() {
        val error = OrchestratorModelLoadDeferredException(
            "ORCHESTRATOR · carga manual aplazada por temperatura severa · térmica=severo"
        )
        assertTrue(error.message.orEmpty().contains("temperatura del dispositivo es severa"))
        assertTrue(error.diagnostics.contains("térmica=severo"))
    }


    @Test
    fun deferredBackgroundWorkResumesWhenThermalPressureFallsBelowModerate() {
        assertTrue(shouldResumeDeferredBackgroundWork(2, 1))
        assertTrue(shouldResumeDeferredBackgroundWork(3, 0))
        assertFalse(shouldResumeDeferredBackgroundWork(2, 2))
        assertFalse(shouldResumeDeferredBackgroundWork(2, 3))
    }

    @Test
    fun noResumeSignalIsCreatedWhenPreviousThermalStateWasNotDeferred() {
        assertFalse(shouldResumeDeferredBackgroundWork(0, 1))
        assertFalse(shouldResumeDeferredBackgroundWork(1, 0))
        assertFalse(shouldResumeDeferredBackgroundWork(-1, 0))
    }

}
