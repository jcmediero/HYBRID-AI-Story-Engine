package com.hybridai.storyengine.data

/**
 * Read-only outcome of inspecting the encrypted story index.
 *
 * The result never exposes the encrypted ciphertext or the complete plaintext document.
 * Its scanned report may contain normalized JSON for quarantined records, which can include
 * private story content and must not be logged or sent to diagnostics. An unreadable source
 * is never represented as an empty story list.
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
        KEY_UNAVAILABLE,
        ENCRYPTED_BLOB,
        JSON_DOCUMENT,
        RECORD_SCAN
    }
}
