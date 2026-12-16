package com.hybridai.storyengine.data

data class ActivityLogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val event: String,
    val details: String = ""
)

/** Immutable, deterministic retention policy for the encrypted per-story activity log. */
object ActivityLogLedger {
    const val MAX_ENTRIES = 120

    fun append(existing: List<ActivityLogEntry>, entry: ActivityLogEntry): List<ActivityLogEntry> =
        (existing + entry)
            .sortedBy { it.timestamp }
            .takeLast(MAX_ENTRIES)
}
