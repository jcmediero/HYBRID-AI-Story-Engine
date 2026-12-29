package com.hybridai.storyengine.data

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.math.BigDecimal
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Read-only compatibility reader for the historical schema-2 hybrid archive.
 *
 * It deliberately does not use FileMessageArchiveStorage: that implementation
 * replays transaction.json from ordinary reads. A pending journal therefore
 * blocks inspection instead of being replayed or partially interpreted.
 */
internal class ReadOnlySchema2MessageArchiveReader(
    private val directory: File,
    private val readPreferenceValue: (String) -> String?,
    private val decrypt: (String) -> String,
    private val pageSize: Int = MessageArchiveLayout.DEFAULT_PAGE_SIZE
) {
    internal sealed class ReadResult {
        data class Available(
            val messages: List<ChatMessage>,
            val chunkSources: List<ChunkSource>
        ) : ReadResult()

        data class Unavailable(val reason: Reason) : ReadResult()
    }

    internal enum class ChunkSource { PRIVATE_FILE, SHARED_PREFERENCES, BOTH_IDENTICAL }

    internal enum class Reason {
        UNSUPPORTED_SCHEMA,
        INVALID_MANIFEST,
        PENDING_FILE_TRANSACTION,
        FILE_DIRECTORY_UNREADABLE,
        INVALID_FILE_ENTRY,
        CONFLICTING_DUPLICATE_CHUNK,
        MISSING_CHUNK,
        PREFERENCE_VALUE_UNREADABLE,
        CHUNK_DECRYPTION_FAILED,
        INVALID_CHUNK_JSON,
        INVALID_MESSAGE,
        ARCHIVE_INTEGRITY_FAILURE,
        MANIFEST_MISSING,
        MANIFEST_VALUE_UNREADABLE,
        KEY_UNAVAILABLE,
        STORY_DELETED,
        STORY_STATE_UNREADABLE
    }

    init {
        require(pageSize > 0)
    }

    fun read(storyId: String, encryptedManifest: String): ReadResult {
        val manifestPlaintext = try {
            decrypt(encryptedManifest)
        } catch (_: Exception) {
            return ReadResult.Unavailable(Reason.INVALID_MANIFEST)
        }
        val manifest = try {
            decodeManifest(manifestPlaintext)
        } catch (unsupported: UnsupportedSchemaException) {
            return ReadResult.Unavailable(Reason.UNSUPPORTED_SCHEMA)
        } catch (_: Exception) {
            return ReadResult.Unavailable(Reason.INVALID_MANIFEST)
        }

        val chunks = mutableListOf<List<ChatMessage>>()
        val sources = mutableListOf<ChunkSource>()
        manifest.chunkIds.forEach { chunkId ->
            val key = "messages_chunk_${storyId}_${chunkId}"
            val stored = when (val value = readHybridValue(key)) {
                is HybridValue.Found -> {
                    sources += value.source
                    value.value
                }
                HybridValue.Missing -> return ReadResult.Unavailable(Reason.MISSING_CHUNK)
                is HybridValue.Failure -> return ReadResult.Unavailable(value.reason)
            }
            val plaintext = try {
                decrypt(stored)
            } catch (_: Exception) {
                return ReadResult.Unavailable(Reason.CHUNK_DECRYPTION_FAILED)
            }
            val chunk = try {
                decodeMessages(plaintext)
            } catch (_: InvalidMessageException) {
                return ReadResult.Unavailable(Reason.INVALID_MESSAGE)
            } catch (_: Exception) {
                return ReadResult.Unavailable(Reason.INVALID_CHUNK_JSON)
            }
            chunks += chunk
        }

        return try {
            validateArchive(manifest, chunks)
            ReadResult.Available(chunks.flatten(), sources.toList())
        } catch (_: Exception) {
            ReadResult.Unavailable(Reason.ARCHIVE_INTEGRITY_FAILURE)
        }
    }

    private sealed class HybridValue {
        data class Found(val value: String, val source: ChunkSource) : HybridValue()
        object Missing : HybridValue()
        data class Failure(val reason: Reason) : HybridValue()
    }

    /**
     * Historical HybridMessageArchiveStorage preferred the file copy and fell
     * back to SharedPreferences. If both copies exist but differ, we stop rather
     * than silently selecting one potentially stale ciphertext.
     */
    private fun readHybridValue(key: String): HybridValue {
        val journal = File(directory, "transaction.json")
        if (journal.isFile) return HybridValue.Failure(Reason.PENDING_FILE_TRANSACTION)
        if (directory.exists() && (!directory.isDirectory || !directory.canRead())) {
            return HybridValue.Failure(Reason.FILE_DIRECTORY_UNREADABLE)
        }

        val file = File(directory, entryFileName(key))
        var fileValue: String? = null
        if (file.exists()) {
            if (!file.isFile || !file.canRead()) {
                return HybridValue.Failure(Reason.INVALID_FILE_ENTRY)
            }
            fileValue = try {
                val record = parseObject(file.readText(StandardCharsets.UTF_8))
                if (record.opt("key") != key ||
                    record.opt("type") != "string" ||
                    record.opt("value") !is String
                ) return HybridValue.Failure(Reason.INVALID_FILE_ENTRY)
                record.getString("value")
            } catch (_: Exception) {
                return HybridValue.Failure(Reason.INVALID_FILE_ENTRY)
            }
        }

        val preferenceValue = try {
            readPreferenceValue(key)
        } catch (_: Exception) {
            return HybridValue.Failure(Reason.PREFERENCE_VALUE_UNREADABLE)
        }

        if (fileValue != null && preferenceValue != null) {
            if (fileValue != preferenceValue) {
                return HybridValue.Failure(Reason.CONFLICTING_DUPLICATE_CHUNK)
            }
            return HybridValue.Found(fileValue, ChunkSource.BOTH_IDENTICAL)
        }
        if (fileValue != null) return HybridValue.Found(fileValue, ChunkSource.PRIVATE_FILE)
        if (preferenceValue != null) return HybridValue.Found(preferenceValue, ChunkSource.SHARED_PREFERENCES)
        return HybridValue.Missing
    }

    private data class Manifest(
        val chunkIds: List<String>,
        val messageCount: Int,
        val nextSequence: Long,
        val firstSequences: List<Long>,
        val lastSequences: List<Long>
    )

    private class UnsupportedSchemaException : Exception()
    private class InvalidMessageException : Exception()

    private fun decodeManifest(encoded: String): Manifest {
        val json = parseObject(encoded)
        val schema = requiredInt(json, "schema")
        if (schema != 2) throw UnsupportedSchemaException()

        val archiveId = requiredString(json, "archiveId")
        require(archiveId.isNotBlank())
        val chunkArray = json.optJSONArray("chunks") ?: error("Missing chunk list.")
        val chunkIds = (0 until chunkArray.length()).map { index ->
            val value = chunkArray.opt(index)
            require(value is String && value.isNotBlank())
            value
        }
        require(chunkIds.distinct().size == chunkIds.size)

        val messageCount = requiredInt(json, "messageCount")
        val nextSequence = requiredLong(json, "nextSequence")
        require(messageCount >= 0 && nextSequence >= 0L)
        require((messageCount == 0) == chunkIds.isEmpty())

        val first = optionalLongArray(json, "chunkFirstSequences")
        val last = optionalLongArray(json, "chunkLastSequences")
        require(first.isEmpty() == last.isEmpty())
        require(first.isEmpty() || first.size == chunkIds.size)
        require(last.isEmpty() || last.size == chunkIds.size)
        require(first.zip(last).all { (start, end) -> start > 0L && end >= start })
        require(last.zipWithNext().all { (a, b) -> a < b })
        require(last.zip(first.drop(1)).all { (previous, next) -> previous < next })

        return Manifest(chunkIds, messageCount, nextSequence, first, last)
    }

    private fun decodeMessages(encoded: String): List<ChatMessage> {
        val array = parseArray(encoded)
        return (0 until array.length()).map { index ->
            try {
                val item = array.getJSONObject(index)
                val id = requiredString(item, "id")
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
                val sequence = requiredLong(item, "sequence")
                require(id.isNotBlank() && role.isNotBlank() && sequence > 0L)

                val privateReaders = when {
                    !item.has("privateReaders") || item.isNull("privateReaders") -> null
                    else -> {
                        val readers = item.optJSONArray("privateReaders")
                            ?: throw InvalidMessageException()
                        (0 until readers.length()).map { readerIndex ->
                            val reader = readers.opt(readerIndex)
                            if (reader !is String || reader.isBlank()) throw InvalidMessageException()
                            reader.trim()
                        }.distinct()
                    }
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
            } catch (failure: InvalidMessageException) {
                throw failure
            } catch (_: Exception) {
                throw InvalidMessageException()
            }
        }
    }

    private fun validateArchive(manifest: Manifest, chunks: List<List<ChatMessage>>) {
        require(chunks.size == manifest.chunkIds.size)
        require(chunks.all { it.isNotEmpty() && it.size <= pageSize })
        require(chunks.dropLast(1).all { it.size == pageSize })
        val messages = chunks.flatten()
        require(messages.size == manifest.messageCount)

        var previous = 0L
        messages.forEach { message ->
            require(message.sequence > previous)
            previous = message.sequence
        }
        require((messages.lastOrNull()?.sequence ?: 0L) <= manifest.nextSequence)

        if (manifest.firstSequences.isNotEmpty()) {
            require(manifest.firstSequences == chunks.map { it.first().sequence })
            require(manifest.lastSequences == chunks.map { it.last().sequence })
        }
    }

    private fun parseObject(encoded: String): JSONObject {
        val tokener = JSONTokener(encoded)
        val value = tokener.nextValue()
        require(value is JSONObject && tokener.nextClean() == '\u0000')
        return value
    }

    private fun parseArray(encoded: String): JSONArray {
        val tokener = JSONTokener(encoded)
        val value = tokener.nextValue()
        require(value is JSONArray && tokener.nextClean() == '\u0000')
        return value
    }

    private fun requiredString(json: JSONObject, key: String): String {
        val value = json.opt(key)
        require(value is String)
        return value
    }

    private fun optionalString(json: JSONObject, key: String, default: String): String {
        if (!json.has(key)) return default
        val value = json.opt(key)
        require(value is String)
        return value
    }

    private fun requiredInt(json: JSONObject, key: String): Int {
        val value = requiredLong(json, key)
        require(value in Int.MIN_VALUE..Int.MAX_VALUE)
        return value.toInt()
    }

    private fun requiredLong(json: JSONObject, key: String): Long {
        val value = json.opt(key)
        require(value is Number)
        return try {
            BigDecimal(value.toString()).longValueExact()
        } catch (_: Exception) {
            throw IllegalArgumentException("Expected an exact integer.")
        }
    }

    private fun optionalLong(json: JSONObject, key: String, default: Long): Long =
        if (!json.has(key)) default else requiredLong(json, key)

    private fun optionalBoolean(json: JSONObject, key: String, default: Boolean): Boolean {
        if (!json.has(key)) return default
        val value = json.opt(key)
        require(value is Boolean)
        return value
    }

    private fun optionalLongArray(json: JSONObject, key: String): List<Long> {
        if (!json.has(key) || json.isNull(key)) return emptyList()
        val array = json.optJSONArray(key) ?: error("Invalid sequence range index.")
        return (0 until array.length()).map { index ->
            val value = array.opt(index)
            require(value is Number)
            try {
                BigDecimal(value.toString()).longValueExact()
            } catch (_: Exception) {
                throw IllegalArgumentException("Expected an exact integer.")
            }
        }
    }

    private fun entryFileName(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$digest.entry"
    }
}
