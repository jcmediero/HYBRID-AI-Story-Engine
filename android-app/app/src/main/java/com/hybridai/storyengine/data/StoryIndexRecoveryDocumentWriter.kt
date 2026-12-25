package com.hybridai.storyengine.data

import android.content.Context
import android.net.Uri
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Writes a fully serialized recovery document only to the URI selected by the user.
 *
 * The writer never selects a destination, deletes partial documents, logs the URI, or
 * mutates VaultStore. If a provider cannot reopen the document, success means only that
 * it accepted the write; it is not proof of durable or portable backup.
 */
internal class StoryIndexRecoveryDocumentWriter(
    private val openOutputStream: (Uri) -> OutputStream?,
    private val openInputStream: ((Uri) -> InputStream?)? = null
) {
    sealed class Result {
        data object Verified : Result()
        data object AcceptedUnverified : Result()
        data object Failed : Result()
    }

    fun write(destination: Uri, payload: String): Result {
        val expected = payload.toByteArray(StandardCharsets.UTF_8)
        try {
            val stream = openOutputStream(destination) ?: return Result.Failed
            stream.use { output ->
                output.write(expected)
                output.flush()
            }
        } catch (_: Exception) {
            return Result.Failed
        }

        val inputProvider = openInputStream ?: return Result.AcceptedUnverified
        return try {
            val input = inputProvider(destination) ?: return Result.AcceptedUnverified
            val matches = input.use { verifyExactBytes(it, expected) }
            if (matches) Result.Verified else Result.Failed
        } catch (_: Exception) {
            // Some document providers permit writes but not read-back. Do not turn an
            // accepted write into a false failure, and do not claim it was verified.
            Result.AcceptedUnverified
        }
    }

    private fun verifyExactBytes(input: InputStream, expected: ByteArray): Boolean {
        val buffer = ByteArray(8192)
        var offset = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) {
                val single = input.read()
                if (single < 0) break
                if (offset >= expected.size || single.toByte() != expected[offset]) return false
                offset += 1
                continue
            }
            if (count > expected.size - offset) return false
            for (index in 0 until count) {
                if (buffer[index] != expected[offset + index]) return false
            }
            offset += count
        }
        return offset == expected.size
    }

    companion object {
        fun forContext(context: Context): StoryIndexRecoveryDocumentWriter =
            StoryIndexRecoveryDocumentWriter(
                openOutputStream = { uri -> context.contentResolver.openOutputStream(uri, "wt") },
                openInputStream = { uri -> context.contentResolver.openInputStream(uri) }
            )
    }
}
