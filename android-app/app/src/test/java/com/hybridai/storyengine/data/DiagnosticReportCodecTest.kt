package com.hybridai.storyengine.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportCodecTest {
    @Test
    fun missingReportIsDistinctFromUnreadableReport() {
        val result = DiagnosticReportCodec.read(null) { error("decrypt must not run for a missing value") }

        assertEquals(DiagnosticReportRead.Missing, result)
        assertTrue(DiagnosticReportCodec.mayReplace(result))
    }

    @Test
    fun readableReportReturnsDecryptedText() {
        val result = DiagnosticReportCodec.read("ciphertext") { "diagnostic text" }

        assertEquals(DiagnosticReportRead.Available("diagnostic text"), result)
        assertTrue(DiagnosticReportCodec.mayReplace(result))
    }

    @Test
    fun decryptionFailureIsNotReportedAsMissing() {
        val result = DiagnosticReportCodec.read("corrupt") { throw IllegalStateException("bad tag") }

        assertEquals(DiagnosticReportRead.Unreadable, result)
        assertFalse(DiagnosticReportCodec.mayReplace(result))
    }

    @Test
    fun blankReadableReportIsStillAReadableStoredValue() {
        val result = DiagnosticReportCodec.read("ciphertext") { "" }

        assertEquals(DiagnosticReportRead.Available(""), result)
        assertTrue(DiagnosticReportCodec.mayReplace(result))
    }
}
