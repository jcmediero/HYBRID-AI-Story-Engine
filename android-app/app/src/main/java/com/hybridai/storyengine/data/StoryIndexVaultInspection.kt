package com.hybridai.storyengine.data

/**
 * Read-only outcome of inspecting the encrypted story index.
 *
 * The result deliberately does not expose plaintext JSON or ciphertext. A successful scan
 * exposes only individually classified records. An unreadable source is never represented
 * as an empty story list.
 */
internal sealed class StoryIndexVaultInspection {
    data object Missing : StoryIndexVaultInspection()

    data class Scanned(
        val report: StoryIndexRecoveryReport
    ) : StoryIndexVaultInspection()

    data class Unreadable(
        val reason: UnreadableReason
    ) : StoryIndexVaultInspection()

    enum class UnreadableReason {
        STORED_VALUE_TYPE,
        ENCRYPTED_BLOB,
        JSON_DOCUMENT,
        RECORD_SCAN
    }
}
