package com.hybridai.storyengine.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMemorySnapshotTest {
    private val mib = 1024L * 1024L

    @Test
    fun reportsAvailableAndTotalMemorySeparately() {
        val summary = DeviceMemorySnapshot(3072L * mib, 11264L * mib, 512L * mib, false).diagnosticSummary()
        assertTrue(summary.contains("disponible=3072 MiB"))
        assertTrue(summary.contains("total=11264 MiB"))
        assertTrue(summary.contains("umbral=512 MiB"))
        assertTrue(summary.contains("lowMemory=false"))
    }

    @Test
    fun clampsNegativeValuesAndPreservesLowMemoryFlag() {
        val summary = DeviceMemorySnapshot(-1L, -1L, -1L, true).diagnosticSummary()
        assertTrue(summary.contains("disponible=0 MiB"))
        assertTrue(summary.contains("total=0 MiB"))
        assertTrue(summary.contains("umbral=0 MiB"))
        assertTrue(summary.contains("lowMemory=true"))
    }

    @Test
    fun doesNotConfuseAvailableMemoryWithTotalMemory() {
        val snapshot = DeviceMemorySnapshot(2L * mib, 12L * 1024L * mib, 1L * mib, false)
        assertFalse(snapshot.availableBytes == snapshot.totalBytes)
        assertTrue(snapshot.diagnosticSummary().contains("disponible=2 MiB"))
        assertTrue(snapshot.diagnosticSummary().contains("total=12288 MiB"))
    }
}
