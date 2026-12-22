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
    val chunkFirstSequences: List<Long> = emptyList(),
    val chunkLastSequences: List<Long> = emptyList(),
    val schemaVersion: Int = CURRENT_SCHEMA
) {
    init {
        require(schemaVersion in 1..CURRENT_SCHEMA) { "Unsupported message archive schema." }
        require(archiveId.isNotBlank()) { "Archive ID cannot be blank." }
        require(chunkIds.none { it.isBlank() }) { "Chunk IDs cannot be blank." }
        require(chunkIds.distinct().size == chunkIds.size) { "Chunk IDs must be unique." }
        require(messageCount >= 0) { "Message count cannot be negative." }
        require(nextSequence >= 0L) { "Next sequence cannot be negative." }
        require((messageCount == 0) == chunkIds.isEmpty()) {
            "Empty archives must not reference chunks, and non-empty archives must reference chunks."
        }
        require(chunkFirstSequences.isEmpty() == chunkLastSequences.isEmpty()) {
            "Archive chunk range index must contain both first and last sequences."
        }
        require(chunkFirstSequences.isEmpty() || chunkFirstSequences.size == chunkIds.size) {
            "Archive chunk range index does not match its chunk list."
        }
        require(chunkLastSequences.isEmpty() || chunkLastSequences.size == chunkIds.size) {
            "Archive chunk range index does not match its chunk list."
        }
        require(chunkFirstSequences.zip(chunkLastSequences).all { (first, last) ->
            first > 0L && last >= first
        }) { "Archive chunk sequence ranges are invalid." }
        require(chunkLastSequences.zipWithNext().all { (a, b) -> a < b }) {
            "Archive chunk sequence ranges must be strictly increasing."
        }
        require(chunkLastSequences.zip(chunkFirstSequences.drop(1)).all { (previousLast, nextFirst) ->
            previousLast < nextFirst
        }) { "Archive chunk sequence ranges must not overlap." }
    }

    companion object {
        const val CURRENT_SCHEMA = 2

        fun decode(encoded: String): MessageArchiveManifest {
            val json = JSONObject(encoded)
            val chunks = json.optJSONArray("chunks")
                ?: throw IllegalArgumentException("Archive manifest has no chunk list.")
            val chunkIds = (0 until chunks.length()).map { index ->
                chunks.getString(index)
            }
            val first = json.optJSONArray("chunkFirstSequences")
            val last = json.optJSONArray("chunkLastSequences")
            return MessageArchiveManifest(
                schemaVersion = json.getInt("schema"),
                archiveId = json.getString("archiveId"),
                chunkIds = chunkIds,
                messageCount = json.getInt("messageCount"),
                nextSequence = json.getLong("nextSequence"),
                chunkFirstSequences = first?.let { values ->
                    (0 until values.length()).map(values::getLong)
                }.orEmpty(),
                chunkLastSequences = last?.let { values ->
                    (0 until values.length()).map(values::getLong)
                }.orEmpty()
            )
        }
    }

    fun encode(): String = JSONObject()
        .put("schema", schemaVersion)
        .put("archiveId", archiveId)
        .put("chunks", JSONArray().also { array -> chunkIds.forEach(array::put) })
        .put("messageCount", messageCount)
        .put("nextSequence", nextSequence)
        .put("chunkFirstSequences", JSONArray().also { array -> chunkFirstSequences.forEach(array::put) })
        .put("chunkLastSequences", JSONArray().also { array -> chunkLastSequences.forEach(array::put) })
        .toString()
}

internal data class MessageArchivePage(
    val messages: List<ChatMessage>,
    val hasOlder: Boolean,
    val oldestSequence: Long?,
    val totalCount: Int
)

/** Bounded chronological slice beginning immediately after a durable recovery cursor. */
internal data class MessageArchiveCursorPage(
    val messages: List<ChatMessage>,
    val hasMore: Boolean,
    val totalCount: Int,
    val newestSequence: Long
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
        if (manifest.chunkFirstSequences.isNotEmpty()) {
            require(manifest.chunkFirstSequences == chunks.map { it.first().sequence }) {
                "Archive chunk first-sequence index does not match stored messages."
            }
            require(manifest.chunkLastSequences == chunks.map { it.last().sequence }) {
                "Archive chunk last-sequence index does not match stored messages."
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
