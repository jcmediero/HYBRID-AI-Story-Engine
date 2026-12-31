package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Versioned pointer to an immutable set of encrypted message chunks.
 *
 * The manifest is the archive's commit point: chunks are written and verified
 * before a new manifest is published. A reader must never infer completeness
 * from the presence of chunk keys alone.
 */
internal data class MessageArchiveManifest(
    val archiveId: String,
    val chunkIds: List<String>,
    val messageCount: Int,
    val nextSequence: Long,
    val schemaVersion: Int = CURRENT_SCHEMA,
    val chunkFirstSequences: List<Long>? = null,
    val chunkLastSequences: List<Long>? = null
) {
    init {
        require(schemaVersion == 1 || schemaVersion == CURRENT_SCHEMA) { "Unsupported message archive schema." }
        require((chunkFirstSequences == null) == (chunkLastSequences == null)) {
            "Sequence-range metadata must be present as a pair."
        }
        if (schemaVersion == CURRENT_SCHEMA && chunkFirstSequences != null) {
            require(chunkFirstSequences.size == chunkIds.size && chunkLastSequences!!.size == chunkIds.size) {
                "Sequence-range metadata must match the chunk list."
            }
        }
        require(archiveId.isNotBlank()) { "Archive ID cannot be blank." }
        require(chunkIds.none { it.isBlank() }) { "Chunk IDs cannot be blank." }
        require(chunkIds.distinct().size == chunkIds.size) { "Chunk IDs must be unique." }
        require(messageCount >= 0) { "Message count cannot be negative." }
        require(nextSequence >= 0L) { "Next sequence cannot be negative." }
        require((messageCount == 0) == chunkIds.isEmpty()) {
            "Empty archives must not reference chunks, and non-empty archives must reference chunks."
        }
    }

    companion object {
        const val CURRENT_SCHEMA = 2

        fun decode(encoded: String): MessageArchiveManifest {
            val decoded = ReadOnlyMessageArchiveManifest.decode(encoded)
            return MessageArchiveManifest(
                schemaVersion = decoded.schemaVersion,
                archiveId = decoded.archiveId,
                chunkIds = decoded.chunkIds,
                messageCount = decoded.messageCount,
                nextSequence = decoded.nextSequence,
                chunkFirstSequences = decoded.chunkFirstSequences,
                chunkLastSequences = decoded.chunkLastSequences
            )
        }
    }

    fun encode(): String = JSONObject()
        .put("schema", schemaVersion)
        .put("archiveId", archiveId)
        .put("chunks", JSONArray().also { array -> chunkIds.forEach(array::put) })
        .put("messageCount", messageCount)
        .put("nextSequence", nextSequence)
        .also { json ->
            if (schemaVersion >= 2 && chunkFirstSequences != null && chunkLastSequences != null) {
                json.put("chunkFirstSequences", JSONArray().also { values ->
                    chunkFirstSequences.forEach(values::put)
                })
                json.put("chunkLastSequences", JSONArray().also { values ->
                    chunkLastSequences.forEach(values::put)
                })
            }
        }
        .toString()
}

internal data class MessageArchivePage(
    val messages: List<ChatMessage>,
    val hasOlder: Boolean,
    val oldestSequence: Long?,
    val totalCount: Int
)

/**
 * Pure archive layout rules shared by the encrypted VaultStore and JVM tests.
 * Storage and cryptography stay outside this class so page logic is deterministic.
 */
internal object MessageArchiveLayout {
    const val DEFAULT_PAGE_SIZE = 30

    fun partition(
        messages: List<ChatMessage>,
        chunkSize: Int = DEFAULT_PAGE_SIZE
    ): List<List<ChatMessage>> {
        require(chunkSize > 0) { "Chunk size must be positive." }
        requireChronological(messages)
        return messages.chunked(chunkSize)
    }

    fun latestPage(
        messages: List<ChatMessage>,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): MessageArchivePage {
        require(pageSize > 0) { "Page size must be positive." }
        requireChronological(messages)
        val page = messages.takeLast(pageSize)
        return MessageArchivePage(
            messages = page,
            hasOlder = messages.size > page.size,
            oldestSequence = page.firstOrNull()?.sequence,
            totalCount = messages.size
        )
    }

    /** Returns the immediately preceding page, in original chronological order. */
    fun pageBefore(
        messages: List<ChatMessage>,
        beforeSequence: Long,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): MessageArchivePage {
        require(pageSize > 0) { "Page size must be positive." }
        requireChronological(messages)
        val eligible = messages.filter { it.sequence < beforeSequence }
        val page = eligible.takeLast(pageSize)
        return MessageArchivePage(
            messages = page,
            hasOlder = eligible.size > page.size,
            oldestSequence = page.firstOrNull()?.sequence,
            totalCount = messages.size
        )
    }

    /**
     * Validates that a manifest describes exactly the supplied chunks.
     * It intentionally rejects partial, duplicated, reordered or oversized chunks.
     */
    fun validateChunks(
        manifest: MessageArchiveManifest,
        chunks: List<List<ChatMessage>>,
        chunkSize: Int = DEFAULT_PAGE_SIZE
    ): List<ChatMessage> {
        require(chunkSize > 0) { "Chunk size must be positive." }
        require(chunks.size == manifest.chunkIds.size) { "Archive chunk count does not match its manifest." }
        require(chunks.all { it.isNotEmpty() && it.size <= chunkSize }) {
            "Archive contains an empty or oversized chunk."
        }
        require(chunks.dropLast(1).all { it.size == chunkSize }) {
            "Only the final archive chunk may be partial."
        }
        val flattened = chunks.flatten()
        require(flattened.size == manifest.messageCount) { "Archive message count does not match its manifest." }
        requireChronological(flattened)
        require((flattened.lastOrNull()?.sequence ?: 0L) <= manifest.nextSequence) {
            "Archive sequence counter is behind its newest message."
        }
        manifest.chunkFirstSequences?.let { first ->
            require(first == chunks.map { it.first().sequence }) {
                "Archive first-sequence index does not match stored messages."
            }
        }
        manifest.chunkLastSequences?.let { last ->
            require(last == chunks.map { it.last().sequence }) {
                "Archive last-sequence index does not match stored messages."
            }
        }
        return flattened
    }

    private fun requireChronological(messages: List<ChatMessage>) {
        var previous = 0L
        messages.forEach { message ->
            require(message.sequence > previous) {
                "Message archive must have strictly increasing sequence values."
            }
            previous = message.sequence
        }
    }
}
