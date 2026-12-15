package com.hybridai.storyengine.engine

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
    fun narratorCriticalProtectionThresholdRemainsUnchanged() {
        assertFalse(isCriticalThermalStatus(3))
        assertTrue(isCriticalThermalStatus(4))
        assertTrue(isCriticalThermalStatus(5))
    }
}
