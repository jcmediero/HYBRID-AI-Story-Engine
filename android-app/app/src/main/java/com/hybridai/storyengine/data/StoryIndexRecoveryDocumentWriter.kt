package com.hybridai.storyengine.data

import android.content.Context
import android.net.Uri
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Writes a fully serialized recovery document only to the URI selected by the user.
 *
 * The writer never selects a destination, deletes partial documents, logs the URI, or
 * mutates VaultStore. A Failed result does not imply that a provider removed partial bytes.
 */
internal class StoryIndexRecoveryDocumentWriter(
    private val openOutputStream: (Uri) -> OutputStream?
) {
    sealed class Result {
        data object Written : Result()
        data object Failed : Result()
    }

    fun write(destination: Uri, payload: String): Result {
        return try {
            val stream = openOutputStream(destination) ?: return Result.Failed
            stream.use { output ->
                output.write(payload.toByteArray(StandardCharsets.UTF_8))
                output.flush()
            }
            Result.Written
        } catch (_: Exception) {
            Result.Failed
        }
    }

    companion object {
        fun forContext(context: Context): StoryIndexRecoveryDocumentWriter =
            StoryIndexRecoveryDocumentWriter { uri ->
                context.contentResolver.openOutputStream(uri, "wt")
            }
    }
}
