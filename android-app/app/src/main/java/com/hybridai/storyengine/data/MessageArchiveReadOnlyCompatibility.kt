package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Decode the persisted privacy-reader list without turning a malformed,
 * non-empty private scope into the empty list (which represents public scope).
 */
internal fun decodePrivateReaders(readers: JSONArray): List<String> {
    val decoded = (0 until readers.length()).map { index ->
        readers.opt(index) as? String
            ?: throw IllegalArgumentException("Message privacy reader is not a string.")
    }
    val normalized = decoded.filter { it.isNotBlank() }.distinct()
    require(decoded.isEmpty() || normalized.isNotEmpty()) {
        "Message privacy scope contains no valid readers."
    }
    return normalized
}

/**
 * Strict, side-effect-free view of the historical schema 1/2 manifest.
 *
 * Kept separate from MessageArchiveManifest so the ordinary writer cannot
 * accidentally publish a schema upgrade while a recovery read is in progress.
 */
internal data class ReadOnlyMessageArchiveManifest(
    val schemaVersion: Int,
    val archiveId: String,
    val chunkIds: List<String>,
    val messageCount: Int,
    val nextSequence: Long,
    val chunkFirstSequences: List<Long>?,
    val chunkLastSequences: List<Long>?
) {
    companion object {
        fun decode(encoded: String): ReadOnlyMessageArchiveManifest {
            val tokener = JSONTokener(encoded)
            val value = tokener.nextValue()
            require(value is JSONObject) { "Archive manifest must be a JSON object." }
            require(tokener.nextClean() == '\u0000') { "Archive manifest has trailing content." }
            val json = value

            val schema = exactLong(json.opt("schema"), "schema").toIntExact("schema")
            require(schema == 1 || schema == 2) { "Unsupported message archive schema." }

            val archiveId = json.opt("archiveId") as? String
                ?: throw IllegalArgumentException("Archive ID is missing or invalid.")
            require(archiveId.isNotBlank()) { "Archive ID cannot be blank." }

            val chunks = json.opt("chunks") as? JSONArray
                ?: throw IllegalArgumentException("Archive chunk list is missing or invalid.")
            val chunkIds = (0 until chunks.length()).map { index ->
                chunks.opt(index) as? String
                    ?: throw IllegalArgumentException("Archive chunk reference is not a string.")
            }
            require(chunkIds.none { it.isBlank() }) { "Archive chunk IDs cannot be blank." }
            require(chunkIds.distinct().size == chunkIds.size) { "Archive chunk IDs must be unique." }

            val messageCount = exactLong(json.opt("messageCount"), "messageCount")
                .toIntExact("messageCount")
            val nextSequence = exactLong(json.opt("nextSequence"), "nextSequence")
            require(messageCount >= 0) { "Message count cannot be negative." }
            require(nextSequence >= 0L) { "Next sequence cannot be negative." }
            require((messageCount == 0) == chunkIds.isEmpty()) {
                "Manifest message count and chunk references disagree."
            }

            val firstPresent = json.has("chunkFirstSequences") && !json.isNull("chunkFirstSequences")
            val lastPresent = json.has("chunkLastSequences") && !json.isNull("chunkLastSequences")
            if (schema == 1) {
                // The historical schema-1 encoder serialized both optional arrays
                // as empty arrays. Accept that exact legacy representation, but
                // reject non-empty or one-sided range metadata.
                if (firstPresent || lastPresent) {
                    require(firstPresent && lastPresent) {
                        "Schema 1 manifest contains an incomplete sequence-range index."
                    }
                    val firstArray = json.optJSONArray("chunkFirstSequences")
                    val lastArray = json.optJSONArray("chunkLastSequences")
                    require(firstArray != null && lastArray != null &&
                        firstArray.length() == 0 && lastArray.length() == 0
                    ) {
                        "Schema 1 manifest unexpectedly contains a non-empty sequence-range index."
                    }
                }
                return ReadOnlyMessageArchiveManifest(
                    schema, archiveId, chunkIds, messageCount, nextSequence, null, null
                )
            }

            require(firstPresent == lastPresent) {
                "Schema 2 range index must contain both first and last sequence arrays."
            }
            if (!firstPresent) {
                return ReadOnlyMessageArchiveManifest(
                    schema, archiveId, chunkIds, messageCount, nextSequence, null, null
                )
            }

            val firstArray = json.opt("chunkFirstSequences") as? JSONArray
                ?: throw IllegalArgumentException("First-sequence index is not an array.")
            val lastArray = json.opt("chunkLastSequences") as? JSONArray
                ?: throw IllegalArgumentException("Last-sequence index is not an array.")
            require(firstArray.length() == chunkIds.size && lastArray.length() == chunkIds.size) {
                "Sequence-range index length does not match the chunk list."
            }
            val first = (0 until firstArray.length()).map { exactLong(firstArray.opt(it), "chunkFirstSequences[$it]") }
            val last = (0 until lastArray.length()).map { exactLong(lastArray.opt(it), "chunkLastSequences[$it]") }
            require(first.zip(last).all { (start, end) -> start > 0L && end >= start }) {
                "Sequence ranges are invalid."
            }
            require(last.zipWithNext().all { (a, b) -> a < b }) {
                "Last-sequence ranges are not strictly increasing."
            }
            require(last.zip(first.drop(1)).all { (previousEnd, nextStart) -> previousEnd < nextStart }) {
                "Sequence ranges overlap or are out of order."
            }
            return ReadOnlyMessageArchiveManifest(
                schema, archiveId, chunkIds, messageCount, nextSequence, first, last
            )
        }

        private fun exactLong(value: Any?, field: String): Long {
            require(value is Number) { "Manifest field '$field' must be numeric." }
            val text = value.toString()
            return text.toLongOrNull()
                ?: throw IllegalArgumentException("Manifest field '$field' must be an exact integer.")
        }

        private fun Long.toIntExact(field: String): Int {
            require(this in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
                "Manifest field '$field' is outside the supported integer range."
            }
            return toInt()
        }
    }
}

internal object ReadOnlyMessageArchivePayload {
    fun decodeChunk(encodedJson: String): List<ChatMessage> {
        val tokener = JSONTokener(encodedJson)
        val root = tokener.nextValue()
        require(root is JSONArray) { "Archive chunk must be a JSON array." }
        require(tokener.nextClean() == '\u0000') { "Archive chunk has trailing content." }

        return (0 until root.length()).map { index ->
            val item = root.optJSONObject(index)
                ?: throw IllegalArgumentException("Archive message $index is not an object.")
            val id = item.opt("id") as? String
                ?: throw IllegalArgumentException("Archive message $index has no valid ID.")
            require(id.isNotBlank()) { "Archive message ID cannot be blank." }
            val role = optionalString(item, "role", "assistant")
            val text = optionalString(item, "text", "")
            val timestamp = optionalLong(item, "timestamp", 0L)
            val incomplete = optionalBoolean(item, "isIncomplete", false)
            val segmentKind = optionalString(
                item,
                "segmentKind",
                if (role == "user") ChatSegmentKind.PLAYER.key else ChatSegmentKind.NARRATION.key
            )
            val speakerName = optionalString(item, "speakerName", "")
            val speakerId = optionalString(item, "speakerId", "")
            val sequence = exactLong(item.opt("sequence"), "message[$index].sequence")
            val privateReaders = if (!item.has("privateReaders") || item.isNull("privateReaders")) {
                null
            } else {
                val readers = item.opt("privateReaders") as? JSONArray
                    ?: throw IllegalArgumentException("Message privacy scope is not an array.")
                decodePrivateReaders(readers)
            }
            ChatMessage(
                id = id,
                role = role,
                text = text,
                timestamp = timestamp,
                isIncomplete = incomplete,
                segmentKind = segmentKind,
                speakerName = speakerName,
                speakerId = speakerId,
                sequence = sequence,
                privateReaders = privateReaders
            )
        }
    }

    fun validateArchive(
        manifest: ReadOnlyMessageArchiveManifest,
        chunks: List<List<ChatMessage>>,
        chunkSize: Int = MessageArchiveLayout.DEFAULT_PAGE_SIZE
    ): List<ChatMessage> {
        require(chunkSize > 0) { "Chunk size must be positive." }
        require(chunks.size == manifest.chunkIds.size) {
            "Archive chunk count does not match its manifest."
        }
        if (manifest.messageCount == 0) {
            require(chunks.isEmpty()) { "Empty archive unexpectedly contains chunks." }
            require(manifest.nextSequence >= 0L) { "Archive sequence counter is invalid." }
            return emptyList()
        }
        require(chunks.all { it.isNotEmpty() && it.size <= chunkSize }) {
            "Archive contains an empty or oversized chunk."
        }
        require(chunks.dropLast(1).all { it.size == chunkSize }) {
            "Only the final archive chunk may be partial."
        }
        val messages = chunks.flatten()
        require(messages.size == manifest.messageCount) {
            "Archive message count does not match its manifest."
        }
        var previous = 0L
        messages.forEach { message ->
            require(message.sequence > previous) {
                "Archive messages are duplicated or out of sequence."
            }
            previous = message.sequence
        }
        require(previous <= manifest.nextSequence) {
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
        return messages
    }

    private fun optionalString(json: JSONObject, field: String, default: String): String {
        if (!json.has(field) || json.isNull(field)) return default
        return json.opt(field) as? String
            ?: throw IllegalArgumentException("Archive field '$field' must be a string.")
    }

    private fun optionalLong(json: JSONObject, field: String, default: Long): Long {
        if (!json.has(field) || json.isNull(field)) return default
        return exactLong(json.opt(field), field)
    }

    private fun optionalBoolean(json: JSONObject, field: String, default: Boolean): Boolean {
        if (!json.has(field) || json.isNull(field)) return default
        return json.opt(field) as? Boolean
            ?: throw IllegalArgumentException("Archive field '$field' must be boolean.")
    }

    private fun exactLong(value: Any?, field: String): Long {
        require(value is Number) { "Archive field '$field' must be numeric." }
        return value.toString().toLongOrNull()
            ?: throw IllegalArgumentException("Archive field '$field' must be an exact integer.")
    }
}

internal enum class ReadOnlyArchiveRecoveryStatus {
    VALIDATED,
    MANIFEST_MISSING,
    KEY_UNAVAILABLE,
    UNSUPPORTED_SCHEMA,
    INVALID_MANIFEST,
    JOURNAL_PENDING,
    CHUNK_MISSING,
    CHUNK_CONFLICT,
    INVALID_FILE_ENTRY,
    STORAGE_UNAVAILABLE,
    DECRYPTION_FAILED,
    INVALID_CHUNK_PAYLOAD,
    INVALID_ARCHIVE
}

internal data class ReadOnlyArchiveRecoveryInspection(
    val status: ReadOnlyArchiveRecoveryStatus,
    val schemaVersion: Int? = null,
    val declaredMessageCount: Int? = null,
    val verifiedMessageCount: Int = 0,
    val chunkCount: Int = 0,
    val messages: List<ChatMessage>? = null
)

internal sealed class ReadOnlyFileChunkResult {
    data class Found(val ciphertext: String) : ReadOnlyFileChunkResult()
    object Missing : ReadOnlyFileChunkResult()
    object JournalPending : ReadOnlyFileChunkResult()
    object InvalidEntry : ReadOnlyFileChunkResult()
    object Unavailable : ReadOnlyFileChunkResult()
}

/**
 * Reads one historical file-backed value without constructing FileMessageArchiveStorage.
 * In particular, it never replays or removes transaction.json.
 */
internal class ReadOnlyFileMessageArchiveReader(private val directory: File) {
    fun readString(key: String): ReadOnlyFileChunkResult {
        if (!directory.exists()) return ReadOnlyFileChunkResult.Missing
        if (!directory.isDirectory || !directory.canRead()) return ReadOnlyFileChunkResult.Unavailable
        if (File(directory, "transaction.json").exists()) return ReadOnlyFileChunkResult.JournalPending

        val entry = File(directory, entryFileName(key))
        if (!entry.exists()) return ReadOnlyFileChunkResult.Missing
        if (!entry.isFile || !entry.canRead()) return ReadOnlyFileChunkResult.Unavailable

        return try {
            val record = JSONObject(entry.readText(StandardCharsets.UTF_8))
            val storedKey = record.opt("key") as? String
            val storedType = record.opt("type") as? String
            val ciphertext = record.opt("value") as? String
            if (storedKey != key || storedType != "string" || ciphertext == null) {
                ReadOnlyFileChunkResult.InvalidEntry
            } else {
                ReadOnlyFileChunkResult.Found(ciphertext)
            }
        } catch (_: Exception) {
            ReadOnlyFileChunkResult.InvalidEntry
        }
    }

    private fun entryFileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$digest.entry"
    }
}

internal sealed class ReadOnlyChunkResolution {
    enum class Source { SHARED_PREFERENCES, PRIVATE_FILE, BOTH_IDENTICAL }

    data class Found(val ciphertext: String, val source: Source) : ReadOnlyChunkResolution()
    object Missing : ReadOnlyChunkResolution()
    object Conflict : ReadOnlyChunkResolution()
    object JournalPending : ReadOnlyChunkResolution()
    object InvalidFileEntry : ReadOnlyChunkResolution()
    object StorageUnavailable : ReadOnlyChunkResolution()
}

/** Resolve one exact manifest key across both historical stores without preferring divergent copies. */
internal object ReadOnlyMessageArchiveChunkResolver {
    fun resolve(
        preferenceCiphertext: String?,
        fileResult: ReadOnlyFileChunkResult
    ): ReadOnlyChunkResolution = when (fileResult) {
        ReadOnlyFileChunkResult.JournalPending -> ReadOnlyChunkResolution.JournalPending
        ReadOnlyFileChunkResult.InvalidEntry -> ReadOnlyChunkResolution.InvalidFileEntry
        ReadOnlyFileChunkResult.Unavailable -> ReadOnlyChunkResolution.StorageUnavailable
        ReadOnlyFileChunkResult.Missing -> preferenceCiphertext?.let {
            ReadOnlyChunkResolution.Found(it, ReadOnlyChunkResolution.Source.SHARED_PREFERENCES)
        } ?: ReadOnlyChunkResolution.Missing
        is ReadOnlyFileChunkResult.Found -> when {
            preferenceCiphertext == null ->
                ReadOnlyChunkResolution.Found(fileResult.ciphertext, ReadOnlyChunkResolution.Source.PRIVATE_FILE)
            preferenceCiphertext == fileResult.ciphertext ->
                ReadOnlyChunkResolution.Found(fileResult.ciphertext, ReadOnlyChunkResolution.Source.BOTH_IDENTICAL)
            else -> ReadOnlyChunkResolution.Conflict
        }
    }
}
