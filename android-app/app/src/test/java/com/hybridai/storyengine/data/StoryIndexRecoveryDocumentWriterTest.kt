package com.hybridai.storyengine.data

import android.net.Uri
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoryIndexRecoveryDocumentWriterTest {
    private val destination = Uri.parse("content://test-provider/recovery.json")

    @Test
    fun writesExactUtf8PayloadFlushesAndClosesStream() {
        val output = TrackingOutputStream()
        val writer = StoryIndexRecoveryDocumentWriter { uri ->
            assertEquals(destination, uri)
            output
        }
        val payload = """{"title":"Historia","text":"áéí 🐈"}"""

        val result = writer.write(destination, payload)

        assertEquals(StoryIndexRecoveryDocumentWriter.Result.Written, result)
        assertArrayEquals(payload.toByteArray(StandardCharsets.UTF_8), output.bytes())
        assertTrue(output.flushed)
        assertTrue(output.closed)
    }

    @Test
    fun nullProviderStreamFailsWithoutClaimingSuccess() {
        val writer = StoryIndexRecoveryDocumentWriter { null }

        assertEquals(
            StoryIndexRecoveryDocumentWriter.Result.Failed,
            writer.write(destination, "{}")
        )
    }

    @Test
    fun writeFailureReturnsFailedAndClosesStream() {
        val output = object : TrackingOutputStream() {
            override fun write(b: Int) {
                throw IOException("sensitive provider detail")
            }
        }
        val writer = StoryIndexRecoveryDocumentWriter { output }

        assertEquals(
            StoryIndexRecoveryDocumentWriter.Result.Failed,
            writer.write(destination, "{}")
        )
        assertTrue(output.closed)
    }

    @Test
    fun flushFailureReturnsFailedAndClosesStream() {
        val output = object : TrackingOutputStream() {
            override fun flush() {
                throw IOException("provider flush detail")
            }
        }
        val writer = StoryIndexRecoveryDocumentWriter { output }

        assertEquals(
            StoryIndexRecoveryDocumentWriter.Result.Failed,
            writer.write(destination, "{}")
        )
        assertTrue(output.closed)
    }

    @Test
    fun closeFailureReturnsFailedRatherThanReportingSuccess() {
        val output = object : TrackingOutputStream() {
            override fun close() {
                closed = true
                throw IOException("provider close detail")
            }
        }
        val writer = StoryIndexRecoveryDocumentWriter { output }

        assertEquals(
            StoryIndexRecoveryDocumentWriter.Result.Failed,
            writer.write(destination, "{}")
        )
        assertTrue(output.closed)
    }

    private open class TrackingOutputStream : OutputStream() {
        private val buffer = ByteArrayOutputStream()
        var flushed = false
        var closed = false

        override fun write(b: Int) {
            buffer.write(b)
        }

        override fun flush() {
            flushed = true
        }

        override fun close() {
            closed = true
        }

        fun bytes(): ByteArray = buffer.toByteArray()
    }
}
