package com.hybridai.storyengine.engine

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.util.Locale

enum class CpuArchitecture { ARM64, ARM32, X86_64, X86, UNKNOWN }
enum class MemoryTier { LOW, STANDARD, HIGH }
enum class CoreTier { LOW, STANDARD, HIGH }

/** Privacy-safe hardware snapshot. No serial numbers or user data are collected. */
data class DeviceHardwareSnapshot(
    val manufacturer: String,
    val model: String,
    val socModel: String,
    val hardware: String,
    val supportedAbis: List<String>,
    val availableProcessors: Int,
    val totalMemoryBytes: Long,
    val isLowRamDevice: Boolean,
    val apiLevel: Int
)

data class DeviceCapabilities(
    val architecture: CpuArchitecture,
    val memoryTier: MemoryTier,
    val coreTier: CoreTier,
    val processorCount: Int,
    val totalMemoryBytes: Long,
    val lowRamDevice: Boolean,
    val supportsArm64: Boolean,
    val socModel: String,
    val hardware: String,
    val deviceLabel: String,
    val apiLevel: Int
) {
    fun diagnosticSummary(): String {
        val memoryGiB = totalMemoryBytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0 * 1024.0)
        val memoryLabel = String.format(Locale.ROOT, "%.1f GiB", memoryGiB)
        return "dispositivo=" + deviceLabel + " · SoC=" + socModel.ifBlank { "no declarado" } +
            " · hw=" + hardware.ifBlank { "no declarado" } + " · CPU=" + architecture + "/" + processorCount + " núcleos · RAM=" +
            memoryLabel + " (" + memoryTier + ") · low-RAM=" + lowRamDevice + " · API=" + apiLevel
    }
}


/** Volatile memory state captured immediately before a model load, never per chat turn. */
data class DeviceMemorySnapshot(
    val availableBytes: Long,
    val totalBytes: Long,
    val thresholdBytes: Long,
    val lowMemory: Boolean
) {
    fun diagnosticSummary(): String {
        fun formatMiB(bytes: Long): String =
            String.format(Locale.ROOT, "%.0f MiB", bytes.coerceAtLeast(0L) / (1024.0 * 1024.0))
        return "memoria antes de carga: disponible=" + formatMiB(availableBytes) +
            " · total=" + formatMiB(totalBytes) +
            " · umbral=" + formatMiB(thresholdBytes) +
            " · lowMemory=" + lowMemory
    }
}

object DeviceMemorySnapshotProvider {
    fun capture(context: Context): DeviceMemorySnapshot {
        val appContext = context.applicationContext
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        if (activityManager != null) activityManager.getMemoryInfo(info)
        return DeviceMemorySnapshot(info.availMem, info.totalMem, info.threshold, info.lowMemory)
    }
}

object DeviceCapabilitiesResolver {
    private const val GIB = 1024L * 1024L * 1024L

    fun resolve(snapshot: DeviceHardwareSnapshot): DeviceCapabilities {
        val abis = snapshot.supportedAbis.map { it.lowercase(Locale.ROOT) }
        val architecture = when {
            abis.any { it == "arm64-v8a" } -> CpuArchitecture.ARM64
            abis.any { it == "armeabi-v7a" || it == "armeabi" } -> CpuArchitecture.ARM32
            abis.any { it == "x86_64" } -> CpuArchitecture.X86_64
            abis.any { it == "x86" } -> CpuArchitecture.X86
            else -> CpuArchitecture.UNKNOWN
        }
        val memory = snapshot.totalMemoryBytes.coerceAtLeast(0L)
        val memoryTier = when {
            snapshot.isLowRamDevice || memory < 6L * GIB -> MemoryTier.LOW
            memory >= 10L * GIB -> MemoryTier.HIGH
            else -> MemoryTier.STANDARD
        }
        val cores = snapshot.availableProcessors.coerceAtLeast(1)
        val coreTier = when {
            cores <= 4 -> CoreTier.LOW
            cores >= 8 -> CoreTier.HIGH
            else -> CoreTier.STANDARD
        }
        val label = listOf(snapshot.manufacturer, snapshot.model)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")
            .ifBlank { "Android desconocido" }

        return DeviceCapabilities(
            architecture = architecture,
            memoryTier = memoryTier,
            coreTier = coreTier,
            processorCount = cores,
            totalMemoryBytes = memory,
            lowRamDevice = snapshot.isLowRamDevice,
            supportsArm64 = architecture == CpuArchitecture.ARM64,
            socModel = snapshot.socModel.trim(),
            hardware = snapshot.hardware.trim(),
            deviceLabel = label,
            apiLevel = snapshot.apiLevel
        )
    }
}

object DeviceCapabilitiesProvider {
    fun capture(context: Context): DeviceCapabilities {
        val appContext = context.applicationContext
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.orEmpty() else ""
        return DeviceCapabilitiesResolver.resolve(
            DeviceHardwareSnapshot(
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                socModel = soc,
                hardware = Build.HARDWARE.orEmpty(),
                supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
                availableProcessors = Runtime.getRuntime().availableProcessors(),
                totalMemoryBytes = memoryInfo.totalMem,
                isLowRamDevice = activityManager?.isLowRamDevice ?: false,
                apiLevel = Build.VERSION.SDK_INT
            )
        )
    }
}
