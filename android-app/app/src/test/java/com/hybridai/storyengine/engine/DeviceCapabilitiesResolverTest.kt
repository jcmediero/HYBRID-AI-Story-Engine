package com.hybridai.storyengine.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCapabilitiesResolverTest {
    private val gib = 1024L * 1024L * 1024L

    @Test
    fun identifiesArm64HighMemoryDevice() {
        val result = DeviceCapabilitiesResolver.resolve(
            DeviceHardwareSnapshot("Samsung", "SM-S928B", "reference-soc", "qcom",
                listOf("arm64-v8a", "armeabi-v7a"), 8, 12L * gib, false, 35)
        )
        assertEquals(CpuArchitecture.ARM64, result.architecture)
        assertEquals(MemoryTier.HIGH, result.memoryTier)
        assertEquals(CoreTier.HIGH, result.coreTier)
        assertTrue(result.supportsArm64)
        assertEquals("Samsung SM-S928B", result.deviceLabel)
    }

    @Test
    fun lowRamFlagOverridesLargeReportedMemory() {
        val result = DeviceCapabilitiesResolver.resolve(
            DeviceHardwareSnapshot("Example", "Budget", "", "", listOf("arm64-v8a"),
                8, 12L * gib, true, 29)
        )
        assertEquals(MemoryTier.LOW, result.memoryTier)
        assertTrue(result.lowRamDevice)
    }

    @Test
    fun classifiesLegacyArm32AndSmallMemory() {
        val result = DeviceCapabilitiesResolver.resolve(
            DeviceHardwareSnapshot("Example", "Legacy", "", "", listOf("armeabi-v7a"),
                4, 4L * gib, false, 28)
        )
        assertEquals(CpuArchitecture.ARM32, result.architecture)
        assertEquals(MemoryTier.LOW, result.memoryTier)
        assertEquals(CoreTier.LOW, result.coreTier)
        assertFalse(result.supportsArm64)
    }

    @Test
    fun unknownAbiAndProcessorCountAreHandledSafely() {
        val result = DeviceCapabilitiesResolver.resolve(
            DeviceHardwareSnapshot("", "", "", "", emptyList(), 0, 0L, false, 35)
        )
        assertEquals(CpuArchitecture.UNKNOWN, result.architecture)
        assertEquals(CoreTier.LOW, result.coreTier)
        assertEquals("Android desconocido", result.deviceLabel)
        assertTrue(result.diagnosticSummary().contains("RAM=0.0 GiB"))
    }
}
