package com.hybridai.storyengine.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalProtectionTest {
    @Test
    fun usesBalancedProfileWithoutThermalPressure() {
        val profile = resolveThermalThreadProfile(0, 3, 4)

        assertEquals(3, profile.generationThreads)
        assertEquals(4, profile.batchThreads)
    }

    @Test
    fun reducesThreadsAtModerateThermalStatus() {
        val profile = resolveThermalThreadProfile(2, 3, 4)

        assertEquals(2, profile.generationThreads)
        assertEquals(3, profile.batchThreads)
    }

    @Test
    fun usesLowPowerProfileAtSevereThermalStatus() {
        val profile = resolveThermalThreadProfile(3, 3, 4)

        assertEquals(1, profile.generationThreads)
        assertEquals(2, profile.batchThreads)
    }

    @Test
    fun blocksGenerationAtCriticalOrHigherThermalStatus() {
        assertTrue(isCriticalThermalStatus(4))
        assertTrue(isCriticalThermalStatus(5))
        assertTrue(isCriticalThermalStatus(6))
    }

    @Test
    fun doesNotBlockUnknownOrNormalThermalStatus() {
        assertFalse(isCriticalThermalStatus(-1))
        assertFalse(isCriticalThermalStatus(0))
        assertFalse(isCriticalThermalStatus(3))
    }
}
