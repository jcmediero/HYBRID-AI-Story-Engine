package com.hybridai.storyengine.data

/** Result of reading the optional per-story diagnostic report. */
internal sealed interface DiagnosticReportRead {
    data object Missing : DiagnosticReportRead
    data class Available(val report: String) : DiagnosticReportRead
    data object Unreadable : DiagnosticReportRead
}

/** Pure read-state policy, kept separate so corruption behavior is covered by JVM tests. */
internal object DiagnosticReportCodec {
    fun read(encoded: String?, decrypt: (String) -> String): DiagnosticReportRead {
        if (encoded == null) return DiagnosticReportRead.Missing
        return try {
            DiagnosticReportRead.Available(decrypt(encoded))
        } catch (_: Exception) {
            DiagnosticReportRead.Unreadable
        }
    }

    fun mayReplace(read: DiagnosticReportRead): Boolean =
        read !is DiagnosticReportRead.Unreadable
}
